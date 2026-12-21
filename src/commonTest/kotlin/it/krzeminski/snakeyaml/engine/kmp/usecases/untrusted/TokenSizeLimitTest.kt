package it.krzeminski.snakeyaml.engine.kmp.usecases.untrusted

import io.kotest.assertions.throwables.shouldThrowWithMessage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import it.krzeminski.snakeyaml.engine.kmp.api.Load
import it.krzeminski.snakeyaml.engine.kmp.api.LoadSettings
import it.krzeminski.snakeyaml.engine.kmp.api.SizeLimiter
import it.krzeminski.snakeyaml.engine.kmp.api.copy
import it.krzeminski.snakeyaml.engine.kmp.api.lowlevel.Parse
import it.krzeminski.snakeyaml.engine.kmp.events.ScalarEvent
import it.krzeminski.snakeyaml.engine.kmp.exceptions.YamlEngineException

class TokenSizeLimitTest : FunSpec({
    val limits = SizeLimiter(scalarLimit = 10, commentLimit = 8, tagLimit = 7, anchorLimit = 6)
    val settings = LoadSettings(sizeLimiter = limits)

    fun reject(yaml: String, kind: String, limit: Int, config: LoadSettings = settings) {
        shouldThrowWithMessage<YamlEngineException>("The incoming YAML $kind exceeds the limit: $limit code points.") {
            Load(config).loadOne(yaml)
        }
    }

    test("scalar limits include quotes, escapes, block indicators and indentation") {
        Load(settings).loadOne("123456789a") shouldBe "123456789a"
        Load(settings).loadOne("\"abcdefgh\"") shouldBe "abcdefgh"
        Load(settings).loadOne("|\n  abcde\n") shouldBe "abcde\n"
        for (yaml in listOf(
            "abcdefghijk", "\"abcdefghi\"", "'abcdefghi'", "\"abcdefg\\n\"", "\"a b c d e\"",
            "|\n  abcdef\n", ">\n  abcdef\n", "? abcdefghijk\n: v", "k: abc\n  defgh",
        )) {
            reject(yaml, "scalar", 10)
        }
    }

    for (style in listOf("|", ">")) {
        test("nested $style scalars count the header, indentation and final line break") {
            val header = "p:\n  k: $style\n    "
            Load(settings).loadOne(header + "abc\n") shouldBe mapOf("p" to mapOf("k" to "abc\n"))
            reject(header + "abcd\n", "scalar", 10)
            val withSibling = header + "a\n  n: v\n"
            Load(settings).loadOne(withSibling) shouldBe mapOf("p" to mapOf("k" to "a\n", "n" to "v"))
        }
    }

    test("count Unicode code points independently of UTF-8 bytes, UTF-16 units and marks") {
        val tiny = LoadSettings(sizeLimiter = limits, bufferSize = 4, useMarks = false)
        val value = "😀".repeat(10)
        Load(tiny).loadOne(value) shouldBe value
        reject(value + "😀", "scalar", 10, tiny)
    }

    test("plain scalar whitespace counts only between words") {
        Load(settings).loadOne("k: abcdefghij   # c\n") shouldBe mapOf("k" to "abcdefghij")
        Load(settings).loadOne("abc    def") shouldBe "abc    def"
        reject("abc     def", "scalar", 10)
        val yaml = "k: a" + " ".repeat(5000) + "\nn: b\n"
        Load(LoadSettings(bufferSize = 4, sizeLimiter = limits)).loadOne(yaml) shouldBe mapOf("k" to "a", "n" to "b")
    }

    test("many scalars have independent limits") {
        val yaml = (1..100).joinToString("\n") { "k$it: abcdefghij" }
        (Load(settings).loadOne(yaml) as Map<*, *>).size shouldBe 100
    }

    test("limit comments even when discarded") {
        Load(settings).loadOne("k: v #1234567") shouldBe mapOf("k" to "v")
        reject("k: v #12345678", "comment", 8)
        reject("#12345678\nk: v", "comment", 8)
        reject("k: v #12345678", "comment", 8, LoadSettings(sizeLimiter = limits, parseComments = true))
    }

    test("a block header comment counts only toward the scalar") {
        val yaml = "| #12345678\n  x\n"
        val largerScalar = limits.copy { scalarLimit = 20 }
        Load(LoadSettings(sizeLimiter = largerScalar)).loadOne(yaml) shouldBe "x\n"
        reject(yaml, "scalar", 10)
    }

    test("anchor and alias limits include their indicators") {
        Load(settings).loadOne("- &abcde v\n- *abcde") shouldBe listOf("v", "v")
        reject("&abcdef v", "anchor", 6)
        reject("- &a v\n- *abcdef", "alias", 6)
    }

    test("limit tags and each part of a TAG directive separately") {
        fun tag(yaml: String) = Parse(settings).parse(yaml).filterIsInstance<ScalarEvent>().single().tag
        tag("!abcdef v") shouldBe "!abcdef"
        tag("%TAG !e! tag:abc\n---\n!e!x v") shouldBe "tag:abcx"
        reject("!abcdefg v", "tag", 7)
        reject("!<abcdef> v", "tag", 7)
        reject("%TAG !abcdef! tag:abc\n---\nv", "tag", 7)
        reject("%TAG !e! tag:abcd\n---\nv", "tag", 7)
        reject("%DIRECTIV\n---\nv", "tag", 7)
        reject("%FOO 12345678\n---\nv", "comment", 8)
    }
})
