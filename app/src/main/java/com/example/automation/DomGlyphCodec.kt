package com.example.automation

internal object DomGlyphCodec {
    private val slotA = intArrayOf(0xBB, 0x0A, 0xDF, 0x37, 0x91, 0x0F, 0xA6)
    private val maskA = intArrayOf(0x5A, 0xC3, 0x37, 0x91)

    private val slotB = intArrayOf(
        0xEB, 0x22, 0x5A, 0x03, 0x8D, 0x94, 0x1F, 0x6C, 0x24,
        0xB9, 0xF7, 0x3A, 0x44, 0x1B, 0xCE, 0x72, 0x86, 0xE4
    )
    private val maskB = intArrayOf(0x42, 0x9F, 0x11, 0xD6, 0x6B)

    private val slotC = intArrayOf(0x76, 0xC7, 0x15, 0xBD, 0x64, 0xCD, 0x6D, 0x85, 0x1F, 0xB4, 0x7C)
    private val maskC = intArrayOf(0x94, 0x3A, 0xE1, 0x57)

    private val slotD = intArrayOf(0xE2, 0x51, 0x68, 0x93, 0xCF)
    private val maskD = intArrayOf(0x14, 0x89, 0xD2, 0x3F)

    fun decodeA(): String = unpack(slotA, maskA)
    fun decodeB(): String = unpack(slotB, maskB)
    fun decodeC(): String = unpack(slotC, maskC)
    fun decodeD(): String = unpack(slotD, maskD)

    internal fun unpack(data: IntArray, key: IntArray): String {
        val out = ByteArray(data.size)
        for (i in data.indices) {
            val k = key[(i * 3 + 1) % key.size] xor ((i * 7 + 0x19) and 0xFF)
            out[i] = (data[i] xor k).toByte()
        }
        return String(out, Charsets.UTF_8)
    }
}
