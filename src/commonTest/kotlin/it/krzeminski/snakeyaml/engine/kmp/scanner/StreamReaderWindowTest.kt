package it.krzeminski.snakeyaml.engine.kmp.scanner

import io.kotest.assertions.throwables.shouldThrowWithMessage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import it.krzeminski.snakeyaml.engine.kmp.api.LoadSettings
import it.krzeminski.snakeyaml.engine.kmp.api.SizeLimiter
import it.krzeminski.snakeyaml.engine.kmp.exceptions.YamlEngineException

class StreamReaderWindowTest : FunSpec({
    test("look-ahead grows geometrically and preserves marks across appends and compaction") {
        val input = "0123456789".repeat(10_000)
        val reader = StreamReader(LoadSettings(bufferSize = 16), input + "x")
        reader.peek(32) shouldBe '2'.code
        val mark = reader.getMark()!!
        val original = mark.codepoints.toList()
        var growths = 0
        for (i in input.indices) {
            val capacity = reader.windowCapacity
            check(reader.peek(i) == input[i].code)
            if (reader.windowCapacity > capacity) growths++
        }
        growths shouldBeLessThanOrEqual 14
        reader.forward(50_001)
        val beforeCompaction = reader.getMark()!!
        val snapshot = beforeCompaction.codepoints.toList()
        reader.peek(49_994) shouldBe '5'.code
        reader.peek(49_999) shouldBe 'x'.code
        beforeCompaction.codepoints shouldBe snapshot
        mark.codepoints shouldBe original
    }

    val limits = SizeLimiter(scalarLimit = 1000, commentLimit = 1000)
    for (kind in listOf(null, LimitedToken.SCALAR, LimitedToken.COMMENT)) {
        val label = kind?.name?.lowercase() ?: "document"
        test("bound window growth by the $label limit") {
            val config = LoadSettings(
                codePointLimit = if (kind == null) 1000 else Int.MAX_VALUE,
                sizeLimiter = limits,
                bufferSize = 16,
            )
            val reader = StreamReader(config, "a".repeat(10_000))
            fun scan() {
                for (i in 0 until 10_000) reader.peek(i)
            }
            shouldThrowWithMessage<YamlEngineException>("The incoming YAML $label exceeds the limit: 1000 code points.") {
                if (kind == null) scan() else reader.limited(kind) { scan() }
            }
            reader.windowCapacity shouldBeLessThanOrEqual 1000 + LOOKAHEAD_SLACK + config.bufferSize
        }
    }

    test("clear the token limit even after failure") {
        val reader = StreamReader(LoadSettings(sizeLimiter = SizeLimiter(anchorLimit = 3)), "abcdefghi")
        for (kind in listOf(LimitedToken.ALIAS, LimitedToken.ANCHOR)) {
            val label = kind.name.lowercase()
            shouldThrowWithMessage<YamlEngineException>("The incoming YAML $label exceeds the limit: 3 code points.") {
                reader.limited(kind) { reader.forward(4) }
            }
        }
        reader.peek() shouldBe 'i'.code
    }
})
