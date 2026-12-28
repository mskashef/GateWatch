package com.mskashef.gatewatch.data

import android.content.Context
import android.net.Uri
import com.mskashef.gatewatch.core.Formatters
import com.mskashef.gatewatch.inspect.DomainClassifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter

enum class ExportFormat(val mimeType: String, val extension: String) {
    CSV("text/csv", "csv"),
    JSON("application/json", "json")
}

object ExportManager {
    suspend fun exportConnections(
        context: Context,
        uri: Uri,
        format: ExportFormat,
        flows: List<FlowEntity>,
        dnsEvents: List<DnsEntity>,
        httpExchanges: List<HttpExchangeEntity> = emptyList()
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openOutputStream(uri)
                ?: error("Unable to open output stream for selected destination")
            stream.use { out ->
                OutputStreamWriter(out, Charsets.UTF_8).buffered().use { writer ->
                    when (format) {
                        ExportFormat.CSV -> writeCsv(writer, flows)
                        ExportFormat.JSON -> writeJson(writer, flows, dnsEvents, httpExchanges)
                    }
                }
            }
            flows.size
        }
    }

    private fun writeCsv(writer: Appendable, flows: List<FlowEntity>) {
        // UTF-8 BOM for clean Persian rendering in Excel
        writer.append('\uFEFF')
        writer.appendLine(
            "id,uid,package_name,app_name,protocol,ip_version,src_ip,src_port,dst_ip,dst_port," +
                "domain,domain_source,domain_category,status,error_code,tx_bytes,rx_bytes,tx_packets,rx_packets," +
                "started_at_ms,last_seen_at_ms,ended_at_ms,single_app_mode"
        )
        for (f in flows) {
            writer.append(f.id.toString()).append(',')
            writer.append(f.uid.toString()).append(',')
            writer.append(csvCell(f.packageName ?: "")).append(',')
            writer.append(csvCell(f.appName)).append(',')
            writer.append(Formatters.protocolName(f.protocol)).append(',')
            writer.append(f.ipVersion.toString()).append(',')
            writer.append(csvCell(f.srcIp)).append(',')
            writer.append(f.srcPort.toString()).append(',')
            writer.append(csvCell(f.dstIp)).append(',')
            writer.append(f.dstPort.toString()).append(',')
            writer.append(csvCell(f.domain ?: "")).append(',')
            writer.append(csvCell(f.domainSource)).append(',')
            writer.append(csvCell(DomainClassifier.classify(f.domain).label)).append(',')
            writer.append(csvCell(Formatters.connectionStatusLabel(f.status))).append(',')
            writer.append(f.errorCode.toString()).append(',')
            writer.append(f.txBytes.toString()).append(',')
            writer.append(f.rxBytes.toString()).append(',')
            writer.append(f.txPackets.toString()).append(',')
            writer.append(f.rxPackets.toString()).append(',')
            writer.append(f.startedAt.toString()).append(',')
            writer.append(f.lastSeenAt.toString()).append(',')
            writer.append((f.endedAt ?: "").toString()).append(',')
            writer.appendLine(f.isSingleAppMode.toString())
        }
    }

    private fun writeJson(
        writer: Appendable,
        flows: List<FlowEntity>,
        dnsEvents: List<DnsEntity>,
        httpExchanges: List<HttpExchangeEntity>
    ) {
        val root = JSONObject()
        root.put("schema", "gatewatch_export_v2")
        root.put("exported_at_ms", System.currentTimeMillis())
        root.put("connection_count", flows.size)
        root.put("dns_event_count", dnsEvents.size)
        root.put("http_exchange_count", httpExchanges.size)

        val connArray = JSONArray()
        for (f in flows) {
            connArray.put(
                JSONObject()
                    .put("id", f.id)
                    .put("uid", f.uid)
                    .put("package_name", f.packageName ?: JSONObject.NULL)
                    .put("app_name", f.appName)
                    .put("protocol", Formatters.protocolName(f.protocol))
                    .put("protocol_num", f.protocol)
                    .put("ip_version", f.ipVersion)
                    .put("src_ip", f.srcIp)
                    .put("src_port", f.srcPort)
                    .put("dst_ip", f.dstIp)
                    .put("dst_port", f.dstPort)
                    .put("domain", f.domain ?: JSONObject.NULL)
                    .put("domain_source", f.domainSource)
                    .put("domain_category", DomainClassifier.classify(f.domain).label)
                    .put("status", Formatters.connectionStatusLabel(f.status))
                    .put("error_code", f.errorCode)
                    .put("tx_bytes", f.txBytes)
                    .put("rx_bytes", f.rxBytes)
                    .put("tx_packets", f.txPackets)
                    .put("rx_packets", f.rxPackets)
                    .put("started_at_ms", f.startedAt)
                    .put("last_seen_at_ms", f.lastSeenAt)
                    .put("ended_at_ms", f.endedAt ?: JSONObject.NULL)
                    .put("single_app_mode", f.isSingleAppMode)
            )
        }
        root.put("connections", connArray)

        val dnsArray = JSONArray()
        for (d in dnsEvents) {
            dnsArray.put(
                JSONObject()
                    .put("id", d.id)
                    .put("uid", d.uid)
                    .put("package_name", d.packageName ?: JSONObject.NULL)
                    .put("app_name", d.appName)
                    .put("domain", d.domain)
                    .put("query_type", d.queryType)
                    .put("resolved_ips", d.resolvedIps)
                    .put("rcode", d.rcode)
                    .put("is_response", d.isResponse)
                    .put("timestamp_ms", d.timestamp)
            )
        }
        root.put("dns_events", dnsArray)

        val httpArray = JSONArray()
        for (h in httpExchanges) {
            httpArray.put(
                JSONObject()
                    .put("id", h.id)
                    .put("uid", h.uid)
                    .put("package_name", h.packageName ?: JSONObject.NULL)
                    .put("app_name", h.appName)
                    .put("scheme", h.scheme)
                    .put("host", h.host)
                    .put("port", h.port)
                    .put("method", h.method)
                    .put("path", h.path)
                    .put("response_code", h.responseCode)
                    .put("content_type", h.contentType ?: JSONObject.NULL)
                    .put("inspection_status", h.inspectionStatus)
                    .put("status", h.status)
                    .put("request_headers", h.requestHeaders)
                    .put("request_body", h.requestBody)
                    .put("response_headers", h.responseHeaders)
                    .put("response_body", h.responseBody)
                    .put("request_size", h.requestSize)
                    .put("response_size", h.responseSize)
                    .put("duration_ms", h.durationMs)
                    .put("timestamp_ms", h.timestamp)
            )
        }
        root.put("http_exchanges", httpArray)

        writer.append(root.toString(2))
    }

    internal fun csvCell(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
