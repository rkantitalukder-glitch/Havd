package com.example.security

import com.example.automation.DomGlyphCodec
import com.example.extensions.ManifestChunkCodec
import com.example.model.LocaleByteTable

internal object EndpointAssembler {
    private val proto = intArrayOf(0x35, 0xC5, 0x7D, 0xE4, 0x02, 0x97, 0x42, 0xDF)
    private val protoKey = intArrayOf(0x91, 0x44, 0xBA, 0x2E)

    private val acceptBytes = intArrayOf(
        0xCB, 0x2A, 0x4E, 0x0F, 0xBE, 0xEC, 0x58, 0x27, 0x75, 0xD5, 0x82, 0x33, 0x02, 0x57,
        0xFD, 0x1F, 0x94, 0xE0, 0xAE, 0x14, 0x63, 0xB4, 0x81, 0x9D, 0x50, 0x14, 0xDB
    )
    private val acceptKey = intArrayOf(0x4D, 0xB3, 0x19, 0xE2, 0x7A)

    private val certBytes = intArrayOf(
        0xF6, 0xF0, 0xB8, 0x8C, 0xAA, 0x9A, 0xDB, 0x9C, 0xCD, 0xFD, 0xC2, 0xC4, 0xF9, 0xD2, 0xEE, 0x27,
        0x64, 0x33, 0x0A, 0x3F, 0x38, 0x7D, 0x2E, 0x62, 0x58, 0x11, 0x5B, 0x05, 0x37, 0x41, 0x01, 0x23,
        0x67, 0xD9, 0xED, 0xDD, 0x8C, 0xCD, 0xCC, 0xFB, 0xDB, 0x9E, 0xA3, 0x9F, 0xD4, 0x81, 0xB6, 0xB1,
        0x80, 0xA5, 0x9E, 0xA7, 0x18, 0x2A, 0x7E, 0x3B, 0x4B, 0x0D, 0x41, 0x17, 0x20, 0x16, 0x53, 0x00
    )
    private val certKey = intArrayOf(0x33, 0xAC, 0x75, 0x19, 0xE0, 0x4B)

    fun scheme(): String = DomGlyphCodec.unpack(proto, protoKey)
    fun apiAcceptHeader(): String = DomGlyphCodec.unpack(acceptBytes, acceptKey)
    fun expectedSignerSha256(): String = DomGlyphCodec.unpack(certBytes, certKey)

    private fun apiBase(): String =
        scheme() + DomGlyphCodec.decodeA() + LocaleByteTable.cellA()

    private fun rawBase(): String =
        scheme() + ManifestChunkCodec.readA() + LocaleByteTable.cellB()

    private fun buildContentsApiUrl(fileName: String, cacheBusterMs: Long): String {
        return buildString {
            append(apiBase())
            append('/')
            append(DomGlyphCodec.decodeD())
            append('/')
            append(DomGlyphCodec.decodeB())
            append('/')
            append(ManifestChunkCodec.readB())
            append('/')
            append(ManifestChunkCodec.readD())
            append('/')
            append(fileName)
            append("?ref=")
            append(LocaleByteTable.cellC())
            append("&t=")
            append(cacheBusterMs)
        }
    }

    private fun buildRawUrl(fileName: String, cacheBusterMs: Long): String {
        return buildString {
            append(rawBase())
            append('/')
            append(DomGlyphCodec.decodeB())
            append('/')
            append(ManifestChunkCodec.readB())
            append('/')
            append(LocaleByteTable.cellC())
            append('/')
            append(fileName)
            append("?t=")
            append(cacheBusterMs)
        }
    }

    fun userKeyApiUrl(cacheBusterMs: Long = System.currentTimeMillis()): String =
        buildContentsApiUrl(DomGlyphCodec.decodeC(), cacheBusterMs)

    fun userKeyRawUrl(cacheBusterMs: Long = System.currentTimeMillis()): String =
        buildRawUrl(DomGlyphCodec.decodeC(), cacheBusterMs)

    fun updateApiUrl(cacheBusterMs: Long = System.currentTimeMillis()): String =
        buildContentsApiUrl(ManifestChunkCodec.readC(), cacheBusterMs)

    fun updateRawUrl(cacheBusterMs: Long = System.currentTimeMillis()): String =
        buildRawUrl(ManifestChunkCodec.readC(), cacheBusterMs)

    fun telegramAdminUrl(): String = LocaleByteTable.cellD()
    fun telegramUpdateFallbackUrl(): String = LocaleByteTable.cellE()
}
