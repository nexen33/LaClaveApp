package com.jc.laclave.ui.state

import java.security.SecureRandom

/**
 * 高强度随机密码生成器 (沿用 v1.1.5 排除易混淆字符 iIl1o0O 规则，底层升级为 SecureRandom)
 */
object PasswordGenerator {

    private const val UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val LOWER = "abcdefghjkmnpqrstuvwxyz"
    private const val NUMS = "23456789"
    private const val SYMS = ".!"

    private val random = SecureRandom()

    fun generate(): String {
        val totalLen = 10 + random.nextInt(3) // 10 ~ 12 位
        val upperCount = 1 + random.nextInt(3)
        val symCount = 1
        val numCount = 3 + random.nextInt(2)
        val lowerCount = totalLen - upperCount - symCount - numCount

        val chars = ArrayList<Char>(totalLen)
        repeat(upperCount) { chars.add(UPPER[random.nextInt(UPPER.length)]) }
        repeat(symCount) { chars.add(SYMS[random.nextInt(SYMS.length)]) }
        repeat(numCount) { chars.add(NUMS[random.nextInt(NUMS.length)]) }
        repeat(lowerCount) { chars.add(LOWER[random.nextInt(LOWER.length)]) }

        for (i in chars.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars.toCharArray())
    }
}

