package com.mskashef.gatewatch.inspect

import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Passive RFC 9000/9001 QUIC Initial packet SNI extractor.
 *
 * Uses the publicly defined RFC 9001 initial salt to de-protect only the unencrypted
 * QUIC Initial packet's ClientHello header so GateWatch can record the SNI domain
 * on UDP/443 connections without any root, CA certificate, or user-data decryption.
 */
object QuicSniParser {
    // RFC 9001 Section 5.2 (QUIC v1)
    private val QUIC_V1_SALT = hexToBytes("38762cf7f55934b34d179af6a4c80cc8bb7f0b")
    // RFC 9369 (QUIC v2)
    private val QUIC_V2_SALT = hexToBytes("0dede3def700a6db819381be6e269dcbf9bd2ed9")

    private const val QUIC_V1 = 0x00000001
    private const val QUIC_V2 = 0x6b3343cf

    fun extractSni(packet: ByteArray): String? {
        if (packet.size < 64) return null
        val first = packet[0].toInt() and 0xFF
        // Long header form bit (0x80) and fixed bit (0x40)
        if ((first and 0xC0) != 0xC0) return null

        val version = readU32(packet, 1)
        val salt = when (version) {
            QUIC_V1 -> QUIC_V1_SALT
            QUIC_V2 -> QUIC_V2_SALT
            else -> return null
        }

        // Long packet type: Initial is 0x00 in v1, 0x01 in v2
        val pktType = (first ushr 4) and 0x03
        val expectedType = if (version == QUIC_V2) 0x01 else 0x00
        if (pktType != expectedType) return null

        var pos = 5
        val dcidLen = packet[pos].toInt() and 0xFF
        pos += 1
        if (dcidLen == 0 || dcidLen > 20 || pos + dcidLen > packet.size) return null
        val dcid = packet.copyOfRange(pos, pos + dcidLen)
        pos += dcidLen

        if (pos >= packet.size) return null
        val scidLen = packet[pos].toInt() and 0xFF
        pos += 1
        if (scidLen > 20 || pos + scidLen > packet.size) return null
        pos += scidLen

        val tokenLen = readVarInt(packet, pos) ?: return null
        pos = tokenLen.nextPos
        if (tokenLen.value < 0 || pos + tokenLen.value > packet.size) return null
        pos += tokenLen.value.toInt()

        val payloadLenVar = readVarInt(packet, pos) ?: return null
        pos = payloadLenVar.nextPos
        val payloadLen = payloadLenVar.value.toInt()
        if (payloadLen < 20 || pos + payloadLen > packet.size) return null

        val pnOffset = pos

        // Derive client initial secrets (RFC 9001 Section 5.2)
        val initialSecret = hkdfExtract(salt, dcid)
        val clientInitialSecret = hkdfExpandLabel(initialSecret, "client in", byteArrayOf(), 32)
        val keyLabel = if (version == QUIC_V2) "quicv2 key" else "quic key"
        val ivLabel = if (version == QUIC_V2) "quicv2 iv" else "quic iv"
        val hpLabel = if (version == QUIC_V2) "quicv2 hp" else "quic hp"

        val key = hkdfExpandLabel(clientInitialSecret, keyLabel, byteArrayOf(), 16)
        val iv = hkdfExpandLabel(clientInitialSecret, ivLabel, byteArrayOf(), 12)
        val hp = hkdfExpandLabel(clientInitialSecret, hpLabel, byteArrayOf(), 16)

        val sampleOffset = pnOffset + 4
        if (sampleOffset + 16 > packet.size) return null
        val sample = packet.copyOfRange(sampleOffset, sampleOffset + 16)

        val mask = runCatching { aesEcbEncrypt(hp, sample) }.getOrNull() ?: return null
        val unprotectedFirst = first xor (mask[0].toInt() and 0x0F)
        val pnLen = (unprotectedFirst and 0x03) + 1
        if (pnOffset + pnLen >= packet.size) return null

        // Build reconstructed header (up to end of packet number)
        val headerEnd = pnOffset + pnLen
        val header = packet.copyOfRange(0, headerEnd)
        header[0] = unprotectedFirst.toByte()

        var packetNumber = 0L
        for (i in 0 until pnLen) {
            val b = (packet[pnOffset + i].toInt() and 0xFF) xor (mask[1 + i].toInt() and 0xFF)
            header[pnOffset + i] = b.toByte()
            packetNumber = (packetNumber shl 8) or (b.toLong() and 0xFFL)
        }

        // Nonce = IV XOR packet_number
        val nonce = iv.copyOf()
        for (i in 0 until 8) {
            val idx = nonce.size - 1 - i
            nonce[idx] = (nonce[idx].toInt() xor ((packetNumber ushr (i * 8)) and 0xFFL).toInt()).toByte()
        }

        val ciphertextEnd = pos + payloadLen
        if (headerEnd >= ciphertextEnd || ciphertextEnd > packet.size) return null
        val ciphertext = packet.copyOfRange(headerEnd, ciphertextEnd)

        val plaintext = runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(header)
            cipher.doFinal(ciphertext)
        }.getOrNull() ?: return null

        return extractSniFromCryptoFrames(plaintext)
    }

    private fun extractSniFromCryptoFrames(plaintext: ByteArray): String? {
        var pos = 0
        val cryptoChunks = mutableMapOf<Int, ByteArray>()
        var minOffset = Int.MAX_VALUE
        var totalMax = 0

        while (pos < plaintext.size) {
            val frameType = plaintext[pos].toInt() and 0xFF
            pos++
            when (frameType) {
                0x00 -> continue // PADDING
                0x01 -> continue // PING
                0x06 -> { // CRYPTO
                    val offVar = readVarInt(plaintext, pos) ?: break
                    pos = offVar.nextPos
                    val lenVar = readVarInt(plaintext, pos) ?: break
                    pos = lenVar.nextPos
                    val len = lenVar.value.toInt()
                    val off = offVar.value.toInt()
                    if (off < 0 || len < 0 || pos + len > plaintext.size) break
                    cryptoChunks[off] = plaintext.copyOfRange(pos, pos + len)
                    if (off < minOffset) minOffset = off
                    if (off + len > totalMax) totalMax = off + len
                    pos += len
                }
                else -> break
            }
        }

        if (cryptoChunks.isEmpty() || minOffset != 0 || totalMax <= 0 || totalMax > 8192) {
            return null
        }

        val handshake = ByteArray(totalMax)
        for ((off, data) in cryptoChunks) {
            System.arraycopy(data, 0, handshake, off, data.size)
        }
        return TlsSniParser.extractSniFromHandshakeMessage(handshake)
    }

    private data class VarInt(val value: Long, val nextPos: Int)

    private fun readVarInt(buf: ByteArray, pos: Int): VarInt? {
        if (pos >= buf.size) return null
        val first = buf[pos].toInt() and 0xFF
        val prefix = first ushr 6
        val len = 1 shl prefix
        if (pos + len > buf.size) return null
        var value = (first and 0x3F).toLong()
        for (i in 1 until len) {
            value = (value shl 8) or (buf[pos + i].toLong() and 0xFFL)
        }
        return VarInt(value, pos + len)
    }

    private fun readU32(buf: ByteArray, pos: Int): Int =
        ((buf[pos].toInt() and 0xFF) shl 24) or
            ((buf[pos + 1].toInt() and 0xFF) shl 16) or
            ((buf[pos + 2].toInt() and 0xFF) shl 8) or
            (buf[pos + 3].toInt() and 0xFF)

    private fun hkdfExtract(salt: ByteArray, ikm: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        return mac.doFinal(ikm)
    }

    private fun hkdfExpandLabel(secret: ByteArray, label: String, context: ByteArray, length: Int): ByteArray {
        val fullLabel = "tls13 $label".toByteArray(Charsets.US_ASCII)
        val info = ByteArray(2 + 1 + fullLabel.size + 1 + context.size)
        info[0] = ((length ushr 8) and 0xFF).toByte()
        info[1] = (length and 0xFF).toByte()
        info[2] = fullLabel.size.toByte()
        System.arraycopy(fullLabel, 0, info, 3, fullLabel.size)
        info[3 + fullLabel.size] = context.size.toByte()
        System.arraycopy(context, 0, info, 4 + fullLabel.size, context.size)

        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret, "HmacSHA256"))
        val out = ByteArray(length)
        var t = byteArrayOf()
        var counter = 1
        var copied = 0
        while (copied < length) {
            mac.reset()
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val toCopy = minOf(t.size, length - copied)
            System.arraycopy(t, 0, out, copied, toCopy)
            copied += toCopy
            counter++
        }
        return out
    }

    private fun aesEcbEncrypt(key: ByteArray, input: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(input)
    }

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }
}
