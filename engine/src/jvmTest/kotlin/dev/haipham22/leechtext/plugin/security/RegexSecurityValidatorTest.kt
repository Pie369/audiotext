package dev.haipham22.leechtext.plugin.security

import kotlin.test.Test
import kotlin.test.assertFailsWith

class RegexSecurityValidatorTest {
    @Test
    fun validRegexPasses() {
        RegexSecurityValidator.validateRegex("[a-z]+\\.com") // không throw
        RegexSecurityValidator.validateRegex("^https?://example\\.com/.*$")
        RegexSecurityValidator.validateRegex("truyen-(cu|moi)\\.html")
    }

    @Test
    fun emptyOrNullRegexBlocked() {
        assertFailsWith<SecurityValidationException> { RegexSecurityValidator.validateRegex("") }
        assertFailsWith<SecurityValidationException> { RegexSecurityValidator.validateRegex(null) }
    }

    @Test
    fun regexTooLongBlocked() {
        assertFailsWith<SecurityValidationException> {
            RegexSecurityValidator.validateRegex("a".repeat(1001))
        }
    }

    @Test
    fun nestedRepetitionReDoSPatternBlocked() {
        listOf("(a+)+", "(.+)*", "(.+)+", "(\\d+)+", "(\\w+)+", "([a-z]+)+", "([a-zA-Z]+)+")
            .forEach {
                assertFailsWith<SecurityValidationException>("phải chặn ReDoS pattern $it") {
                    RegexSecurityValidator.validateRegex(it)
                }
            }
    }

    @Test
    fun invalidRegexSyntaxBlocked() {
        assertFailsWith<SecurityValidationException> { RegexSecurityValidator.validateRegex("[") }
        assertFailsWith<SecurityValidationException> { RegexSecurityValidator.validateRegex("(unclosed") }
    }

    @Test
    fun realVBookComicRegexPasses() {
        // Regex thực của Truyện QQ trên kho vBook (11 quantifier — trước đây bị chặn nhầm)
        RegexSecurityValidator.validateRegex(
            "(https?://)?(www\\.)?truyenqq[a-z0-9]*\\.[a-z.]+/truyen-tranh/(?![0-9a-z-]*-chap-[0-9.-]+/?$)[0-9a-z-]+/?",
        )
    }

    @Test
    fun tooManyQuantifiersBlocked() {
        // 41 dấu '+' → vượt limit 40
        assertFailsWith<SecurityValidationException> {
            RegexSecurityValidator.validateRegex("a+".repeat(41))
        }
        // Quantifier chồng trực tiếp
        assertFailsWith<SecurityValidationException> {
            RegexSecurityValidator.validateRegex("a++")
        }
    }

    @Test
    fun longOverlappingAlternationWithCommonPrefixBlocked() {
        val regex =
            "https://aaaa|https://bbbb|https://cccc|https://dddd|https://eeee|https://ffff|https://gggg"
        assertFailsWith<SecurityValidationException> {
            RegexSecurityValidator.validateRegex(regex)
        }
    }
}
