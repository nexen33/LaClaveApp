package com.jc.laclave.ui.state

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.io.FileInputStream

class PasswordGeneratorAndStrengthTest {

    companion object {
        @JvmStatic
        @BeforeClass
        fun loadRealDictionary() = runBlocking {
            val candidates = listOf(
                File("src/main/res/raw/weak_passwords_fnv64.gz"),
                File("app/src/main/res/raw/weak_passwords_fnv64.gz")
            )
            val dictFile = candidates.firstOrNull { it.exists() }
                ?: error("未找到内置弱密码字典资源文件")
            assertTrue("字典资源体积必须严格小于 300KB", dictFile.length() < 300 * 1024)
            val ok = PasswordStrengthAdvisor.loadFromStream { FileInputStream(dictFile) }
            assertTrue("弱密码字典流式加载应成功", ok)
            assertTrue(PasswordStrengthAdvisor.isDictionaryLoaded.value)
        }
    }

    @Test
    fun `default generator produces 16 chars from all 4 classes excluding ambiguous chars`() {
        val ambiguous = setOf('i', 'I', '|', 'l', 'L', 'o', 'O', '0', '1')
        repeat(80) {
            val pwd = PasswordGenerator.generate()
            assertEquals(16, pwd.length)
            assertTrue("应包含大写字母", pwd.any { it in PasswordGenerator.UPPER_CLEAN })
            assertTrue("应包含小写字母", pwd.any { it in PasswordGenerator.LOWER_CLEAN })
            assertTrue("应包含数字", pwd.any { it in PasswordGenerator.DIGITS_CLEAN })
            assertTrue("应包含符号", pwd.any { it in PasswordGenerator.SYMBOLS_ALL })
            assertFalse("多类混合模式严禁出现易混淆字符", pwd.any { it in ambiguous })
            assertFalse("默认生成的 16 位强密码不应被判低安全度", PasswordStrengthAdvisor.isLowSecurity(pwd))
        }
    }

    @Test
    fun `digits only mode preserves 0 and 1 without livelock on length 6`() {
        val cfg = PasswordGenConfig(
            length = 6,
            includeUpper = false,
            includeLower = false,
            includeDigits = true,
            includeSymbols = false
        )
        var sawZeroOrOne = false
        repeat(120) {
            val pwd = PasswordGenerator.generate(cfg)
            assertEquals(6, pwd.length)
            assertTrue(pwd.all { it in '0'..'9' })
            if ('0' in pwd || '1' in pwd) sawZeroOrOne = true
        }
        assertTrue("纯数字模式应保留 0 和 1", sawZeroOrOne)
    }

    @Test
    fun `symbol pool includes dot and prioritizes primary symbols`() {
        val cfg = PasswordGenConfig(
            length = 32,
            includeUpper = false,
            includeLower = false,
            includeDigits = false,
            includeSymbols = true
        )
        var primaryCount = 0
        var secondaryCount = 0
        var dotSeen = false
        repeat(40) {
            val pwd = PasswordGenerator.generate(cfg)
            assertEquals(32, pwd.length)
            for (ch in pwd) {
                assertTrue(ch in PasswordGenerator.SYMBOLS_ALL)
                if (ch == '.') dotSeen = true
                if (ch in PasswordGenerator.SYMBOLS_PRIMARY) primaryCount++ else secondaryCount++
            }
        }
        assertTrue("符号候选应包含小数点", dotSeen)
        assertTrue("主流高兼容符号出现频次应显著高于次级符号", primaryCount > secondaryCount * 2)
    }

    @Test
    fun `weak dictionary detects common english chinese and signed negative hash entries`() {
        assertTrue(PasswordStrengthAdvisor.isInWeakDictionary("password"))
        assertTrue(PasswordStrengthAdvisor.isInWeakDictionary("5201314"))
        assertTrue(PasswordStrengthAdvisor.isInWeakDictionary("woaini"))
        assertTrue(PasswordStrengthAdvisor.isInWeakDictionary("中国"))
        assertTrue(PasswordStrengthAdvisor.isInWeakDictionary("密码"))
        // 核验最高位为 1（有符号负数 Long）的哈希同样可被准确二分命中
        val negativeSample = listOf("password", "dragon", "monkey", "sunshine", "football", "princess", "123456", "woaini")
            .firstOrNull { PasswordStrengthAdvisor.fnv1a64Signed(it) < 0L }
        assertTrue("应存在负值 64-bit 哈希样本且准确命中", negativeSample != null && PasswordStrengthAdvisor.isInWeakDictionary(negativeSample))
        assertFalse(PasswordStrengthAdvisor.isInWeakDictionary("k9#mP2.xQ7!vR4_z"))
    }

    @Test
    fun `strength advisor flags weak variants and spares strong passwords`() {
        assertFalse("空密码不触发低安全提示", PasswordStrengthAdvisor.isLowSecurity(""))
        val weakSamples = listOf(
            "123456",
            "12345",
            "password",
            "P@ssw0rd!",
            "Admin2026!",
            "Qwerty123!",
            "aaaa1111",
            "5201314",
            "woaini1314",
            "1q2w3e4r"
        )
        for (sample in weakSamples) {
            assertTrue("弱密码 '$sample' 应被标记为安全系数低", PasswordStrengthAdvisor.isLowSecurity(sample))
        }

        val strongSamples = listOf(
            "K7#mP2.xQ9!v",
            "Tr9_vB4.nM2@xL8q",
            "我的专属密钥#8294!X",
            "h3X.9qP_2mR7"
        )
        for (sample in strongSamples) {
            assertFalse("强密码 '$sample' 不应误报安全系数低", PasswordStrengthAdvisor.isLowSecurity(sample))
        }
    }

    @Test
    fun `compact config encoding round trips safely with bounds`() {
        val custom = PasswordGenConfig(
            length = 24,
            includeUpper = true,
            includeLower = false,
            includeDigits = true,
            includeSymbols = false
        )
        val decoded = PasswordGenConfig.decodeCompact(custom.encodeCompact())
        assertEquals(custom, decoded)

        // 越界与非法编码安全兜底
        assertEquals(PasswordGenConfig(), PasswordGenConfig.decodeCompact("invalid"))
        assertEquals(PasswordGenConfig(length = 6), PasswordGenConfig.decodeCompact("2:0000"))
        assertEquals(PasswordGenConfig.MAX_LENGTH, PasswordGenConfig.decodeCompact("99:1111").length)
    }
}
