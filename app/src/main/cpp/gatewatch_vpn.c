/*
 * GateWatch local VpnService JNI bridge powered by zdtun (LGPL-3.0).
 *
 * Responsibilities:
 * - Reads raw IPv4/IPv6 packets from Android's TUN file descriptor.
 * - Forwards them through zdtun and protects every upstream socket via VpnService.protect().
 * - Tracks per-flow TX/RX byte and packet counters in C and flushes periodically to Kotlin.
 * - Forwards DNS payloads (port 53) and initial outbound L7 payloads to Kotlin parsers
 *   for DNS/TLS-SNI/HTTP-Host metadata extraction (NO decryption or MITM).
 */

#include <android/log.h>
#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <jni.h>
#include <netinet/in.h>
#include <pthread.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/select.h>
#include <sys/time.h>
#include <time.h>
#include <unistd.h>

#include "zdtun.h"

#define LOG_TAG "GateWatchVpn"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define TUN_BUF_SIZE 32768
#define MAX_PROBE_PACKETS 3
#define MAX_PROBE_BYTES 2048
#define STATS_FLUSH_INTERVAL_MS 750
#define PURGE_INTERVAL_MS 15000

typedef struct gw_flow {
    int64_t flow_id;
    uint16_t src_port; // host byte order
    uint16_t dst_port; // host byte order
    uint8_t ipproto;
    uint8_t probe_done;
    uint8_t probe_count;
    uint8_t dirty;
    int64_t tx_bytes;
    int64_t rx_bytes;
    int64_t tx_packets;
    int64_t rx_packets;
    int64_t last_seen_ms;
} gw_flow_t;

typedef struct gw_ctx {
    JNIEnv *env;
    jobject callbacks;

    jmethodID mid_protect_socket;
    jmethodID mid_on_connection_open;
    jmethodID mid_on_connection_update;
    jmethodID mid_on_connection_close;
    jmethodID mid_on_payload;

    int tun_fd;
    int stop_pipe_rd;
    int mitm_port; // >0 when local proxy mode is active (inspection proxy OR upstream SOCKS5)
    int upstream_proxy_active; // >0 when routing all non-blocked TCP/UDP to an upstream SOCKS5
    zdtun_t *tun;
    zdtun_conn_t *pending_close_conn; // deferred safe close after zdtun_easy_forward returns
    int64_t next_flow_id;
    int socks5_err_logs;
} gw_ctx_t;

static pthread_mutex_t g_stop_lock = PTHREAD_MUTEX_INITIALIZER;
static int g_stop_pipe_wr = -1;
static volatile int g_running = 0;

static int64_t now_epoch_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_REALTIME, &ts);
    return (int64_t)ts.tv_sec * 1000LL + (int64_t)(ts.tv_nsec / 1000000LL);
}

static int64_t now_mono_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000LL + (int64_t)(ts.tv_nsec / 1000000LL);
}

static void format_ip(uint8_t ipver, const zdtun_ip_t *ip, char *out, size_t out_len) {
    out[0] = '\0';
    if (ipver == 4) {
        struct in_addr a4;
        a4.s_addr = ip->ip4;
        inet_ntop(AF_INET, &a4, out, (socklen_t)out_len);
    } else if (ipver == 6) {
        inet_ntop(AF_INET6, &ip->ip6, out, (socklen_t)out_len);
    }
}

static int write_all_tun(int tun_fd, const char *buf, int len) {
    int written = 0;
    int attempts = 0;
    while (written < len) {
        ssize_t n = write(tun_fd, buf + written, (size_t)(len - written));
        if (n > 0) {
            written += (int)n;
            attempts = 0;
            continue;
        }
        if (n < 0 && errno == EINTR) {
            continue;
        }
        if (n < 0 && (errno == EAGAIN || errno == EWOULDBLOCK) && attempts < 10) {
            attempts++;
            usleep(1000);
            continue;
        }
        return -1;
    }
    return 0;
}

static void check_and_clear_exc(JNIEnv *env, const char *where) {
    if ((*env)->ExceptionCheck(env)) {
        LOGE("JNI exception in %s", where);
        (*env)->ExceptionDescribe(env);
        (*env)->ExceptionClear(env);
    }
}

static int cb_send_client(zdtun_t *tun, zdtun_pkt_t *pkt, const zdtun_conn_t *conn_info) {
    gw_ctx_t *ctx = (gw_ctx_t *)zdtun_userdata(tun);
    if (!ctx || ctx->tun_fd < 0 || !pkt || !pkt->buf || pkt->len <= 0) {
        return -1;
    }
    return write_all_tun(ctx->tun_fd, pkt->buf, pkt->len);
}

static void cb_on_socket_open(zdtun_t *tun, socket_t sock) {
    gw_ctx_t *ctx = (gw_ctx_t *)zdtun_userdata(tun);
    if (!ctx || !ctx->env || !ctx->callbacks || !ctx->mid_protect_socket) {
        return;
    }
    jboolean ok = (*ctx->env)->CallBooleanMethod(
        ctx->env, ctx->callbacks, ctx->mid_protect_socket, (jint)sock
    );
    check_and_clear_exc(ctx->env, "protectSocket");
    if (!ok) {
        LOGE("protectSocket(%d) returned false", sock);
    }
}

static int cb_on_connection_open(zdtun_t *tun, zdtun_conn_t *conn_info) {
    gw_ctx_t *ctx = (gw_ctx_t *)zdtun_userdata(tun);
    if (!ctx || !ctx->env || !ctx->callbacks) {
        return 0;
    }

    const zdtun_5tuple_t *tuple = zdtun_conn_get_5tuple(conn_info);
    if (!tuple) {
        return 0;
    }

    uint16_t dst_port_host = ntohs(tuple->dst_port);
    gw_flow_t *flow = (gw_flow_t *)calloc(1, sizeof(gw_flow_t));
    if (!flow) {
        return 1; // drop connection if out of memory
    }

    int64_t now_ms = now_epoch_ms();
    flow->flow_id = ++ctx->next_flow_id;
    flow->src_port = ntohs(tuple->src_port);
    flow->dst_port = dst_port_host;
    flow->ipproto = tuple->ipproto;
    flow->last_seen_ms = now_ms;
    flow->dirty = 1;

    zdtun_conn_set_userdata(conn_info, flow);

    char src_ip[INET6_ADDRSTRLEN];
    char dst_ip[INET6_ADDRSTRLEN];
    zdtun_ip_t src_copy = tuple->src_ip;
    zdtun_ip_t dst_copy = tuple->dst_ip;
    format_ip(tuple->ipver, &src_copy, src_ip, sizeof(src_ip));
    format_ip(tuple->ipver, &dst_copy, dst_ip, sizeof(dst_ip));

    jint action = 0; // 0=normal, 1=inspect via SOCKS5 proxy, 2=drop (e.g. QUIC fallback)
    JNIEnv *env = ctx->env;
    jstring j_src = (*env)->NewStringUTF(env, src_ip);
    jstring j_dst = (*env)->NewStringUTF(env, dst_ip);
    if (j_src && j_dst) {
        action = (*env)->CallIntMethod(
            env,
            ctx->callbacks,
            ctx->mid_on_connection_open,
            (jlong)flow->flow_id,
            (jint)tuple->ipver,
            (jint)tuple->ipproto,
            j_src,
            (jint)flow->src_port,
            j_dst,
            (jint)flow->dst_port,
            (jlong)now_ms
        );
        check_and_clear_exc(env, "onConnectionOpen");
    }
    if (j_src) (*env)->DeleteLocalRef(env, j_src);
    if (j_dst) (*env)->DeleteLocalRef(env, j_dst);

    if (action == 2) {
        zdtun_conn_set_userdata(conn_info, NULL);
        free(flow);
        return 1; // drop connection immediately (firewall block or QUIC fallback)
    }
    if (action == 1 && ctx->mitm_port > 0) {
        if (ctx->upstream_proxy_active && tuple->ipproto == IPPROTO_UDP && dst_port_host == 53) {
            zdtun_conn_proxy_dns_over_tcp(conn_info);
        } else {
            zdtun_conn_proxy(conn_info);
        }
    }

    return 0;
}

static void cb_account_packet(
    zdtun_t *tun,
    const struct zdtun_pkt *pkt,
    uint8_t to_zdtun,
    const zdtun_conn_t *conn_info
) {
    gw_ctx_t *ctx = (gw_ctx_t *)zdtun_userdata(tun);
    if (!ctx || !pkt || !conn_info) {
        return;
    }

    gw_flow_t *flow = (gw_flow_t *)zdtun_conn_get_userdata(conn_info);
    if (!flow) {
        return;
    }

    int64_t now_ms = now_epoch_ms();
    if (to_zdtun) {
        flow->tx_bytes += pkt->len;
        flow->tx_packets += 1;
    } else {
        flow->rx_bytes += pkt->len;
        flow->rx_packets += 1;
    }
    flow->last_seen_ms = now_ms;
    flow->dirty = 1;

    if (!pkt->l7 || pkt->l7_len == 0) {
        return;
    }

    int is_dns = (flow->dst_port == 53 || flow->src_port == 53);
    int should_probe = 0;

    if (is_dns) {
        should_probe = 1;
    } else if (to_zdtun && !flow->probe_done && flow->probe_count < MAX_PROBE_PACKETS) {
        if (flow->ipproto == IPPROTO_TCP || flow->ipproto == IPPROTO_UDP) {
            should_probe = 1;
            flow->probe_count++;
        }
    }

    if (!should_probe) {
        return;
    }

    uint16_t copy_len = pkt->l7_len;
    if (copy_len > MAX_PROBE_BYTES) {
        copy_len = MAX_PROBE_BYTES;
    }

    JNIEnv *env = ctx->env;
    jbyteArray arr = (*env)->NewByteArray(env, (jsize)copy_len);
    if (!arr) {
        check_and_clear_exc(env, "NewByteArray");
        return;
    }
    (*env)->SetByteArrayRegion(env, arr, 0, (jsize)copy_len, (const jbyte *)pkt->l7);

    jint payload_action = (*env)->CallIntMethod(
        env,
        ctx->callbacks,
        ctx->mid_on_payload,
        (jlong)flow->flow_id,
        (jint)flow->ipproto,
        (jint)flow->dst_port,
        (jboolean)(to_zdtun ? JNI_TRUE : JNI_FALSE),
        (jboolean)(is_dns ? JNI_TRUE : JNI_FALSE),
        arr,
        (jlong)now_ms
    );
    check_and_clear_exc(env, "onPayload");
    (*env)->DeleteLocalRef(env, arr);

    if (payload_action == 2) {
        // Defer zdtun_conn_close() until zdtun_easy_forward() returns to avoid use-after-free
        flow->probe_done = 1;
        ctx->pending_close_conn = (zdtun_conn_t *)conn_info;
    } else if (!is_dns && payload_action == 1) {
        flow->probe_done = 1;
    }
}

static void cb_on_connection_close(zdtun_t *tun, const zdtun_conn_t *conn_info) {
    gw_ctx_t *ctx = (gw_ctx_t *)zdtun_userdata(tun);
    if (!ctx || !conn_info) {
        return;
    }

    gw_flow_t *flow = (gw_flow_t *)zdtun_conn_get_userdata(conn_info);
    if (!flow) {
        return;
    }

    if (ctx->env && ctx->callbacks && ctx->mid_on_connection_close) {
        zdtun_conn_status_t status = zdtun_conn_get_status(conn_info);
        int err = zdtun_conn_get_error(conn_info);
        if (ctx->upstream_proxy_active &&
            (status == CONN_STATUS_SOCKS5_ERROR || err != 0) &&
            ctx->socks5_err_logs < 30) {
            ctx->socks5_err_logs++;
            LOGE("SOCKS5 flow closed: dst_port=%u proto=%u status=%d err=%d socks5_err=%d",
                 (unsigned)flow->dst_port, (unsigned)flow->ipproto,
                 (int)status, err, (int)zdtun_conn_get_socks5_error(conn_info));
        }
        (*ctx->env)->CallVoidMethod(
            ctx->env,
            ctx->callbacks,
            ctx->mid_on_connection_close,
            (jlong)flow->flow_id,
            (jint)status,
            (jint)err,
            (jlong)flow->tx_bytes,
            (jlong)flow->rx_bytes,
            (jlong)flow->tx_packets,
            (jlong)flow->rx_packets,
            (jlong)flow->last_seen_ms
        );
        check_and_clear_exc(ctx->env, "onConnectionClose");
    }

    zdtun_conn_set_userdata((zdtun_conn_t *)conn_info, NULL);
    free(flow);
}

static int flush_flow_iterator(zdtun_t *tun, const zdtun_conn_t *conn_info, void *userdata) {
    gw_ctx_t *ctx = (gw_ctx_t *)userdata;
    gw_flow_t *flow = (gw_flow_t *)zdtun_conn_get_userdata(conn_info);
    if (!flow || !flow->dirty) {
        return 0;
    }

    flow->dirty = 0;
    (*ctx->env)->CallVoidMethod(
        ctx->env,
        ctx->callbacks,
        ctx->mid_on_connection_update,
        (jlong)flow->flow_id,
        (jint)zdtun_conn_get_status(conn_info),
        (jlong)flow->tx_bytes,
        (jlong)flow->rx_bytes,
        (jlong)flow->tx_packets,
        (jlong)flow->rx_packets,
        (jlong)flow->last_seen_ms
    );
    check_and_clear_exc(ctx->env, "onConnectionUpdate");
    return 0;
}

static int init_method_ids(JNIEnv *env, gw_ctx_t *ctx) {
    jclass cls = (*env)->GetObjectClass(env, ctx->callbacks);
    if (!cls) return -1;

    ctx->mid_protect_socket = (*env)->GetMethodID(env, cls, "protectSocket", "(I)Z");
    ctx->mid_on_connection_open = (*env)->GetMethodID(
        env, cls, "onConnectionOpen", "(JIILjava/lang/String;ILjava/lang/String;IJ)I"
    );
    ctx->mid_on_connection_update = (*env)->GetMethodID(
        env, cls, "onConnectionUpdate", "(JIJJJJJ)V"
    );
    ctx->mid_on_connection_close = (*env)->GetMethodID(
        env, cls, "onConnectionClose", "(JIIJJJJJ)V"
    );
    ctx->mid_on_payload = (*env)->GetMethodID(
        env, cls, "onPayload", "(JIIZZ[BJ)I"
    );
    (*env)->DeleteLocalRef(env, cls);

    if (!ctx->mid_protect_socket ||
        !ctx->mid_on_connection_open ||
        !ctx->mid_on_connection_update ||
        !ctx->mid_on_connection_close ||
        !ctx->mid_on_payload) {
        check_and_clear_exc(env, "init_method_ids");
        return -1;
    }
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_mskashef_gatewatch_vpn_ZdtunEngine_nativeRun(
    JNIEnv *env,
    jobject thiz,
    jint tun_fd,
    jint mtu,
    jstring proxy_host,
    jint proxy_port,
    jboolean is_upstream_proxy,
    jstring proxy_user,
    jstring proxy_pass,
    jobject callbacks
) {
    if (tun_fd < 0 || tun_fd >= FD_SETSIZE || !callbacks) {
        LOGE("Invalid nativeRun arguments (tun_fd=%d, FD_SETSIZE=%d)", tun_fd, FD_SETSIZE);
        return -1;
    }

    int pipe_fds[2] = {-1, -1};
    if (pipe(pipe_fds) != 0) {
        LOGE("pipe failed: %s", strerror(errno));
        return -2;
    }
    for (int i = 0; i < 2; i++) {
        int fl = fcntl(pipe_fds[i], F_GETFL, 0);
        if (fl >= 0) fcntl(pipe_fds[i], F_SETFL, fl | O_NONBLOCK);
        int fd_fl = fcntl(pipe_fds[i], F_GETFD, 0);
        if (fd_fl >= 0) fcntl(pipe_fds[i], F_SETFD, fd_fl | FD_CLOEXEC);
    }
    if (pipe_fds[0] >= FD_SETSIZE) {
        close(pipe_fds[0]);
        close(pipe_fds[1]);
        LOGE("stop pipe fd exceeds FD_SETSIZE");
        return -2;
    }

    gw_ctx_t ctx;
    memset(&ctx, 0, sizeof(ctx));
    ctx.env = env;
    ctx.callbacks = (*env)->NewGlobalRef(env, callbacks);
    ctx.tun_fd = tun_fd;
    ctx.stop_pipe_rd = pipe_fds[0];
    ctx.mitm_port = proxy_port > 0 ? proxy_port : 0;
    ctx.upstream_proxy_active = (proxy_port > 0 && is_upstream_proxy == JNI_TRUE) ? 1 : 0;

    if (!ctx.callbacks || init_method_ids(env, &ctx) != 0) {
        if (ctx.callbacks) (*env)->DeleteGlobalRef(env, ctx.callbacks);
        close(pipe_fds[0]);
        close(pipe_fds[1]);
        return -3;
    }

    // Set tun_fd non-blocking for responsive select() loop
    int tun_flags = fcntl(tun_fd, F_GETFL, 0);
    if (tun_flags >= 0) {
        fcntl(tun_fd, F_SETFL, tun_flags | O_NONBLOCK);
    }

    zdtun_callbacks_t zcb;
    memset(&zcb, 0, sizeof(zcb));
    zcb.send_client = cb_send_client;
    zcb.account_packet = cb_account_packet;
    zcb.on_socket_open = cb_on_socket_open;
    zcb.on_connection_open = cb_on_connection_open;
    zcb.on_connection_close = cb_on_connection_close;

    ctx.tun = zdtun_init(&zcb, &ctx);
    if (!ctx.tun) {
        LOGE("zdtun_init failed");
        (*env)->DeleteGlobalRef(env, ctx.callbacks);
        close(pipe_fds[0]);
        close(pipe_fds[1]);
        return -4;
    }
    zdtun_set_mtu(ctx.tun, mtu > 0 ? mtu : 1500);

    if (ctx.mitm_port > 0) {
        zdtun_ip_t proxy_ip;
        memset(&proxy_ip, 0, sizeof(proxy_ip));
        int proxy_ipver = 4;
        char proxy_ip_str[INET6_ADDRSTRLEN] = "127.0.0.1";
        if (proxy_host != NULL) {
            const char *host_c = (*env)->GetStringUTFChars(env, proxy_host, NULL);
            if (host_c) {
                int parsed_ver = zdtun_parse_ip(host_c, &proxy_ip);
                if (parsed_ver == 4 || parsed_ver == 6) {
                    proxy_ipver = parsed_ver;
                } else {
                    LOGE("Invalid proxy host '%s', falling back to 127.0.0.1", host_c);
                    proxy_ip.ip4 = htonl(INADDR_LOOPBACK);
                }
                (*env)->ReleaseStringUTFChars(env, proxy_host, host_c);
            }
        } else {
            proxy_ip.ip4 = htonl(INADDR_LOOPBACK);
        }
        format_ip((uint8_t)proxy_ipver, &proxy_ip, proxy_ip_str, sizeof(proxy_ip_str));
        zdtun_set_socks5_proxy(ctx.tun, &proxy_ip, htons((uint16_t)ctx.mitm_port), (uint8_t)proxy_ipver);

        if (proxy_user != NULL && proxy_pass != NULL) {
            const char *u = (*env)->GetStringUTFChars(env, proxy_user, NULL);
            const char *p = (*env)->GetStringUTFChars(env, proxy_pass, NULL);
            if (u && p && u[0] != '\0') {
                zdtun_set_socks5_userpass(ctx.tun, u, p);
            }
            if (u) (*env)->ReleaseStringUTFChars(env, proxy_user, u);
            if (p) (*env)->ReleaseStringUTFChars(env, proxy_pass, p);
        }
        LOGI("SOCKS5 proxy configured at %s:%d (ipver=%d, upstream=%d)",
             proxy_ip_str, ctx.mitm_port, proxy_ipver, ctx.upstream_proxy_active);
    }

    pthread_mutex_lock(&g_stop_lock);
    g_stop_pipe_wr = pipe_fds[1];
    g_running = 1;
    pthread_mutex_unlock(&g_stop_lock);

    char *buf = (char *)malloc(TUN_BUF_SIZE);
    if (!buf) {
        LOGE("malloc TUN buffer failed");
        pthread_mutex_lock(&g_stop_lock);
        g_running = 0;
        g_stop_pipe_wr = -1;
        pthread_mutex_unlock(&g_stop_lock);
        zdtun_finalize(ctx.tun);
        (*env)->DeleteGlobalRef(env, ctx.callbacks);
        close(pipe_fds[0]);
        close(pipe_fds[1]);
        return -5;
    }

    LOGI("GateWatch zdtun loop started (tun_fd=%d, mtu=%d)", tun_fd, mtu);

    int64_t last_flush_ms = now_mono_ms();
    int64_t last_purge_ms = last_flush_ms;
    int exit_code = 0;

    while (g_running) {
        fd_set rd_fds, wr_fds;
        int max_fd = 0;

        // NOTE: zdtun_fds() OVERWRITES max_fd, rd_fds, and wr_fds — so call it FIRST!
        zdtun_fds(ctx.tun, &max_fd, &rd_fds, &wr_fds);

        FD_SET(ctx.tun_fd, &rd_fds);
        FD_SET(ctx.stop_pipe_rd, &rd_fds);
        if (ctx.tun_fd > max_fd) max_fd = ctx.tun_fd;
        if (ctx.stop_pipe_rd > max_fd) max_fd = ctx.stop_pipe_rd;

        struct timeval tv;
        tv.tv_sec = 0;
        tv.tv_usec = 500000; // 500 ms

        int ready = select(max_fd + 1, &rd_fds, &wr_fds, NULL, &tv);
        if (ready < 0) {
            if (errno == EINTR) continue;
            LOGE("select failed: %s", strerror(errno));
            exit_code = -6;
            break;
        }

        if (FD_ISSET(ctx.stop_pipe_rd, &rd_fds)) {
            char drain[16];
            while (read(ctx.stop_pipe_rd, drain, sizeof(drain)) > 0) {}
            break;
        }

        if (FD_ISSET(ctx.tun_fd, &rd_fds)) {
            while (1) {
                ssize_t n = read(ctx.tun_fd, buf, TUN_BUF_SIZE);
                if (n > 0) {
                    ctx.pending_close_conn = NULL;
                    zdtun_easy_forward(ctx.tun, buf, (int)n);
                    if (ctx.pending_close_conn != NULL) {
                        zdtun_conn_close(ctx.tun, ctx.pending_close_conn, CONN_STATUS_RESET);
                        ctx.pending_close_conn = NULL;
                    }
                } else if (n < 0 && (errno == EAGAIN || errno == EWOULDBLOCK)) {
                    break;
                } else if (n < 0 && errno == EINTR) {
                    continue;
                } else {
                    LOGI("TUN read returned %zd (errno=%d), stopping loop", n, errno);
                    g_running = 0;
                    break;
                }
            }
        }

        if (ready > 0) {
            zdtun_handle_fd(ctx.tun, &rd_fds, &wr_fds);
        }

        int64_t now_m = now_mono_ms();
        if (now_m - last_flush_ms >= STATS_FLUSH_INTERVAL_MS) {
            zdtun_iter_connections(ctx.tun, flush_flow_iterator, &ctx);
            last_flush_ms = now_m;
        }
        if (now_m - last_purge_ms >= PURGE_INTERVAL_MS) {
            zdtun_purge_expired(ctx.tun);
            last_purge_ms = now_m;
        }
    }

    LOGI("GateWatch zdtun loop stopping");

    free(buf);
    zdtun_finalize(ctx.tun);
    ctx.tun = NULL;

    pthread_mutex_lock(&g_stop_lock);
    g_running = 0;
    g_stop_pipe_wr = -1;
    pthread_mutex_unlock(&g_stop_lock);

    close(pipe_fds[0]);
    close(pipe_fds[1]);
    (*env)->DeleteGlobalRef(env, ctx.callbacks);

    return exit_code;
}

JNIEXPORT void JNICALL
Java_com_mskashef_gatewatch_vpn_ZdtunEngine_nativeStop(JNIEnv *env, jobject thiz) {
    pthread_mutex_lock(&g_stop_lock);
    g_running = 0;
    int wr = g_stop_pipe_wr;
    if (wr >= 0) {
        char b = 1;
        ssize_t ignored = write(wr, &b, 1);
        (void)ignored;
    }
    pthread_mutex_unlock(&g_stop_lock);
}
