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

            val wordlistCandidates = listOf(
                File("src/main/res/raw/eff_large_wordlist.gz"),
                File("app/src/main/res/raw/eff_large_wordlist.gz")
            )
            val wordlistFile = wordlistCandidates.firstOrNull { it.exists() }
                ?: error("未找到内置短语词表资源文件")
            assertTrue("短语词表 GZIP 体积必须严格小于 30KB", wordlistFile.length() < 30 * 1024)
            val loaded = PasswordGenerator.loadWordlistFromStream { FileInputStream(wordlistFile) }
            assertTrue("短语词表流式加载应成功", loaded)
            assertTrue(PasswordGenerator.isWordlistLoaded.value)
            // 官方 7,776 词中剔除 4 个含内嵌连字符的复合词（drop-down/felt-tip/t-shirt/yo-yo），防止 "-" 折行劈断单词
            assertEquals("词表应精确加载 7,772 个纯字母去重词", 7772, PasswordGenerator.loadedWordCount)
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

    @Test
    fun `compact config encoding supports passphrase mode and preserves legacy 2-part compatibility`() {
        // 旧版 2 段格式零迁移兼容
        val legacy = PasswordGenConfig.decodeCompact("20:1101")
        assertEquals(20, legacy.length)
        assertTrue(legacy.includeUpper && legacy.includeLower && !legacy.includeDigits && legacy.includeSymbols)
        assertFalse(legacy.isPassphraseMode)
        assertEquals(PasswordGenConfig.DEFAULT_PASSPHRASE_WORDS, legacy.passphraseWords)

        // 新版 3 段短语模式往返无损
        val passphraseCfg = PasswordGenConfig(
            length = 18,
            includeUpper = true,
            includeLower = true,
            includeDigits = false,
            includeSymbols = true,
            isPassphraseMode = true,
            passphraseWords = 5
        )
        assertEquals("18:1101:p5", passphraseCfg.encodeCompact())
        assertEquals(passphraseCfg, PasswordGenConfig.decodeCompact(passphraseCfg.encodeCompact()))

        // 字符模式同步记忆短语词数
        val charWithWordMem = passphraseCfg.copy(isPassphraseMode = false, passphraseWords = 6)
        assertEquals("18:1101:c6", charWithWordMem.encodeCompact())
        assertEquals(charWithWordMem, PasswordGenConfig.decodeCompact(charWithWordMem.encodeCompact()))

        // 兼容无数字尾缀的旧草案 3 段格式与越界钳位
        assertEquals(PasswordGenConfig.DEFAULT_PASSPHRASE_WORDS, PasswordGenConfig.decodeCompact("16:1111:c").passphraseWords)
        assertEquals(PasswordGenConfig.MIN_PASSPHRASE_WORDS, PasswordGenConfig.decodeCompact("16:1111:p1").passphraseWords)
        assertEquals(PasswordGenConfig.MAX_PASSPHRASE_WORDS, PasswordGenConfig.decodeCompact("16:1111:p99").passphraseWords)
    }

    @Test
    fun `passphrase generator satisfies 3 to 6 word bounds total length and 18x2 line wrap`() {
        val expectedBounds = mapOf(
            3 to 16..28,
            4 to 20..36,
            5 to 22..36,
            6 to 24..36
        )
        for ((wordCount, bounds) in expectedBounds) {
            val cfg = PasswordGenConfig(isPassphraseMode = true, passphraseWords = wordCount)
            repeat(200) {
                val phrase = PasswordGenerator.generate(cfg)
                val parts = phrase.split('-')
                assertEquals("词数应严格等于 $wordCount: $phrase", wordCount, parts.size)
                assertEquals("同一次生成的各词不应重复: $phrase", wordCount, parts.toSet().size)
                assertTrue(
                    "总长应落在 $bounds 区间内，实际 ${phrase.length}: $phrase",
                    phrase.length in bounds
                )
                assertTrue("总长不得超过 36 字符: $phrase", phrase.length <= 36)
                for (word in parts) {
                    assertTrue("词长应在 3..9 之间: $word", word.length in 3..9)
                    assertTrue("首字母应大写: $word", word[0] in 'A'..'Z')
                    assertTrue("其余字母应小写: $word", word.substring(1).all { it in 'a'..'z' })
                }
                assertTrue("必须存在连字符词边界拆分为两行各 <= 18 字符: $phrase", PasswordGenerator.canWrapPassphrase(phrase, 18))
                val (line1, line2) = PasswordGenerator.splitPassphraseLines(phrase, 18)
                assertEquals("拆行拼接后应与原短语完全一致", phrase, line1 + line2)
                assertTrue("第一行不得超过 18 字符: '$line1'", line1.length <= 18)
                assertTrue("第二行不得超过 18 字符: '$line2'", line2.length <= 18)
                if (line2.isNotEmpty()) {
                    assertTrue("双行拆点必须落在连字符后，绝不劈断单词: '$line1' / '$line2'", line1.endsWith("-"))
                }
                assertFalse("生成的记忆短语不应被误报为低安全度: $phrase", PasswordStrengthAdvisor.isLowSecurity(phrase))
            }
        }
    }

    @Test
    fun `passphrase dp distribution spans valid length spectrum and runs fast on 6 words`() {
        val cfg4 = PasswordGenConfig(isPassphraseMode = true, passphraseWords = 4)
        val observed4Lengths = HashSet<Int>()
        repeat(600) {
            observed4Lengths.add(PasswordGenerator.generate(cfg4).length)
        }
        assertTrue("4 词总长应覆盖足够宽的合法区间，实际 $observed4Lengths", observed4Lengths.size >= 10)

        val cfg6 = PasswordGenConfig(isPassphraseMode = true, passphraseWords = 6)
        val observedTotalLengths = HashSet<Int>()
        val observedWordLengths = HashSet<Int>()
        val startMs = System.currentTimeMillis()
        repeat(600) {
            val phrase = PasswordGenerator.generate(cfg6)
            observedTotalLengths.add(phrase.length)
            phrase.split('-').forEach { observedWordLengths.add(it.length) }
        }
        val elapsedMs = System.currentTimeMillis() - startMs
        // 6 词在 <=36 截断尾部组合数随总长指数增长，真实均匀分布下 600 次主要覆盖 30..36 核心权重桶
        assertTrue("6 词总长应覆盖多个合法长度桶，实际 $observedTotalLengths", observedTotalLengths.size >= 5)
        assertTrue("6 词单字长应覆盖短中长多个词桶，实际 $observedWordLengths", observedWordLengths.size >= 5)
        assertTrue("6 词 600 次 DP 采样应远快于 1000ms，实际 ${elapsedMs}ms", elapsedMs < 1000L)
    }

    @Test
    fun `splitPassphraseLines balances hyphen breaks and handles single-line bounds`() {
        val short16 = "Ace-Orbit-Candle"
        assertEquals(short16 to "", PasswordGenerator.splitPassphraseLines(short16, 18))

        val exact18 = "Timber-Orbit-Maple"
        assertEquals(exact18 to "", PasswordGenerator.splitPassphraseLines(exact18, 18))

        val balanced24 = "Timber-Orbit-Maple-Cedar"
        val (l1, l2) = PasswordGenerator.splitPassphraseLines(balanced24, 18)
        assertEquals("Timber-Orbit-", l1)
        assertEquals("Maple-Cedar", l2)

        val unwrappable = "Abcdefghi-Abcdefghi-Abcdefghi"
        assertFalse("3 个 9 字母词（29 字符）无合法 18x2 词边界拆法", PasswordGenerator.canWrapPassphrase(unwrappable, 18))
    }

    @Test
    fun `invalid or impossible wordlist index returns null cleanly without crash`() {
        assertEquals(null, PasswordGenerator.buildWordlistIndex(emptyList()))
        val nineOnly = PasswordGenerator.buildWordlistIndex(listOf("abcdefghi", "jklmnopqr", "stuvwxyzx"))
        assertTrue(nineOnly != null)
        assertEquals(
            "全 9 字母词在 6 词 <= 36 字符约束下应安全返回 null",
            null,
            PasswordGenerator.generatePassphrase(6, nineOnly!!)
        )
    }

    @Test
    fun `sparse word count slider resolves directional intent cleanly around 5 words`() {
        // 4 -> 5 向右拖动过 30%（4.35 -> frac = 1.35 / 3 = 0.45）顺势挂上 5 词
        assertEquals(
            5,
            com.jc.laclave.ui.editor.resolveSliderStep(
                fraction = 1.35f / 3f,
                minValue = 3,
                maxValue = 6,
                dragDirection = 1,
                startValue = 4
            )
        )
        // 6 -> 5 向左拖动过 30%（5.65 -> frac = 2.65 / 3 = 0.8833）顺势挂上 5 词
        assertEquals(
            5,
            com.jc.laclave.ui.editor.resolveSliderStep(
                fraction = 2.65f / 3f,
                minValue = 3,
                maxValue = 6,
                dragDirection = -1,
                startValue = 6
            )
        )
        // 紧贴原刻度（4.10）即使方向向右也维持原位 4 词
        assertEquals(
            4,
            com.jc.laclave.ui.editor.resolveSliderStep(
                fraction = 1.10f / 3f,
                minValue = 3,
                maxValue = 6,
                dragDirection = 1,
                startValue = 4
            )
        )
        // 密集字符模式（6..32）严格四舍五入
        assertEquals(
            16,
            com.jc.laclave.ui.editor.resolveSliderStep(
                fraction = 10f / 26f,
                minValue = 6,
                maxValue = 32,
                dragDirection = 1,
                startValue = 15
            )
        )
    }
}
