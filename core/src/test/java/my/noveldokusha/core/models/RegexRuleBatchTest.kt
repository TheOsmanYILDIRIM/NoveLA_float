package my.noveldokusha.core.models

import org.junit.Assert.*
import org.junit.Test

class RegexRuleBatchTest {
    @Test fun importsBothTextAndJsonWithoutOverwriting() {
        val rules = RegexRuleBatch.parse("Pattern: Xiao\nReplacement: Şyao\n\nPattern: ad\nReplacement: ")
        assertEquals(2, rules.size)
        val first = RegexRule("Xiao", "existing", isEnabled = false)
        val merged = RegexRuleBatch.merge(listOf(first), rules)
        assertEquals(listOf(first, rules[1]), merged)
        assertEquals(merged, RegexRuleBatch.merge(merged, rules))
        val json = """{"USER_REGEX_CLEANUP_RULES":[{"pattern":"Xiao","foregroundColor":"#FF0000"}]}"""
        assertTrue(RegexRuleBatch.parse(json).single().isColorRule)
        assertEquals("Şyao", RegexRuleBatch.parse("Xiao\tŞyao").single().replacement)
        assertEquals("[A-Z]", RegexRuleBatch.parse("[A-Z]\tx").single().pattern)
    }

    @Test fun colorFieldSurvivesSerializationAndLegacyDefaults() {
        val json = kotlinx.serialization.json.Json
        val legacy = json.decodeFromString<RegexRule>("""{"pattern":"Xiao"}""")
        assertFalse(legacy.isColorRule)
        val color = legacy.copy(foregroundColor = "#FF0000")
        assertEquals(color, json.decodeFromString<RegexRule>(json.encodeToString(RegexRule.serializer(), color)))
    }

    @Test fun rejectsMalformedBatch() {
        listOf("Pattern: [\nReplacement: x", "Pattern: missing", "Replacement: orphan",
            """[{"pattern":"a","foregroundColor":"invalid"}]""").forEach {
            assertTrue(runCatching { RegexRuleBatch.parse(it) }.isFailure)
        }
    }

    @Test fun pinyinPresetPreservesTurkishAndIsIdempotent() {
        val rules = RegexRuleBatch.turkishPinyin()
        assertEquals(203, rules.size)
        fun transform(text: String) = rules.fold(text) { result, rule ->
            Regex(rule.effectivePattern).replace(result, rule.replacement)
        }
        val input = "Xiao Huang, Jiang Chen, Zhang Wei ve Han Can Ali kapının önünde. Şan, Çan, Gün, Dün, Çin, Çay."
        val expected = "Şyao Huvang, Cyang Çın, Cang Vey ve Han Can Ali kapının önünde. Şan, Çan, Gün, Dün, Çin, Çay."
        assertEquals(expected, transform(input))
        assertEquals(expected, transform(expected))
        assertEquals("Cün Şyao", transform("Jun Xiao"))
        assertEquals("Şyao Cün", transform("Xiao Jun"))
        assertEquals("Jun", transform("Jun"))
        assertEquals("çXiao Xiaoç", transform("çXiao Xiaoç"))
    }
}
