package com.jc.laclave.core.passkey

import java.io.ByteArrayOutputStream

/**
 * 纯 Kotlin CTAP2 Canonical CBOR 编码器（RFC 8949 / CTAP2.1 §6）：
 * - 整数采用最短定长编码（支持完整 64-bit 正/负整数）
 * - 文本串严格按 UTF-8 字节长度编码
 * - Map 键严格按「编码后字节长度升序 -> 无符号字节字典序升序」排序
 */
object CanonicalCbor {

    private const val MAJOR_UNSIGNED_INT = 0
    private const val MAJOR_NEGATIVE_INT = 1
    private const val MAJOR_BYTE_STRING = 2
    private const val MAJOR_TEXT_STRING = 3
    private const val MAJOR_ARRAY = 4
    private const val MAJOR_MAP = 5
    private const val MAJOR_SIMPLE = 7

    fun encode(value: Any?): ByteArray {
        val out = ByteArrayOutputStream(128)
        writeValue(out, value)
        return out.toByteArray()
    }

    private fun writeValue(out: ByteArrayOutputStream, value: Any?) {
        when (value) {
            null -> out.write((MAJOR_SIMPLE shl 5) or 22)
            is Boolean -> out.write((MAJOR_SIMPLE shl 5) or if (value) 21 else 20)
            is Byte -> writeInteger(out, value.toLong())
            is Short -> writeInteger(out, value.toLong())
            is Int -> writeInteger(out, value.toLong())
            is Long -> writeInteger(out, value)
            is ByteArray -> {
                writeHead(out, MAJOR_BYTE_STRING, value.size.toLong())
                out.write(value)
            }
            is String -> {
                val utf8 = value.toByteArray(Charsets.UTF_8)
                writeHead(out, MAJOR_TEXT_STRING, utf8.size.toLong())
                out.write(utf8)
            }
            is List<*> -> {
                writeHead(out, MAJOR_ARRAY, value.size.toLong())
                for (item in value) {
                    writeValue(out, item)
                }
            }
            is Map<*, *> -> {
                val encodedEntries = value.entries.map { entry ->
                    encode(entry.key) to encode(entry.value)
                }.sortedWith { a, b ->
                    compareCanonicalKeys(a.first, b.first)
                }
                writeHead(out, MAJOR_MAP, encodedEntries.size.toLong())
                for ((kBytes, vBytes) in encodedEntries) {
                    out.write(kBytes)
                    out.write(vBytes)
                }
            }
            else -> throw IllegalArgumentException("Unsupported CBOR value type: ${value::class.java.name}")
        }
    }

    private fun writeInteger(out: ByteArrayOutputStream, v: Long) {
        if (v >= 0L) {
            writeHead(out, MAJOR_UNSIGNED_INT, v)
        } else {
            // 负整数 n 编码为 (-1 - n)，对 Long.MIN_VALUE 需无符号算术避免溢出
            val magnitude = (-1L - v).toULong()
            writeHeadUnsigned(out, MAJOR_NEGATIVE_INT, magnitude)
        }
    }

    private fun writeHead(out: ByteArrayOutputStream, majorType: Int, arg: Long) {
        require(arg >= 0L) { "CBOR length/argument must be non-negative: $arg" }
        writeHeadUnsigned(out, majorType, arg.toULong())
    }

    private fun writeHeadUnsigned(out: ByteArrayOutputStream, majorType: Int, arg: ULong) {
        val prefix = majorType shl 5
        when {
            arg < 24UL -> {
                out.write(prefix or arg.toInt())
            }
            arg <= 0xFFUL -> {
                out.write(prefix or 24)
                out.write(arg.toInt() and 0xFF)
            }
            arg <= 0xFFFFUL -> {
                out.write(prefix or 25)
                val v = arg.toInt()
                out.write((v ushr 8) and 0xFF)
                out.write(v and 0xFF)
            }
            arg <= 0xFFFF_FFFFUL -> {
                out.write(prefix or 26)
                val v = arg.toLong()
                out.write(((v ushr 24) and 0xFFL).toInt())
                out.write(((v ushr 16) and 0xFFL).toInt())
                out.write(((v ushr 8) and 0xFFL).toInt())
                out.write((v and 0xFFL).toInt())
            }
            else -> {
                out.write(prefix or 27)
                for (shift in 56 downTo 0 step 8) {
                    out.write(((arg shr shift) and 0xFFUL).toInt())
                }
            }
        }
    }

    internal fun compareCanonicalKeys(a: ByteArray, b: ByteArray): Int {
        if (a.size != b.size) return a.size - b.size
        for (i in a.indices) {
            val ua = a[i].toInt() and 0xFF
            val ub = b[i].toInt() and 0xFF
            if (ua != ub) return ua - ub
        }
        return 0
    }
}
