package it.krzeminski.snakeyaml.engine.kmp.usecases.untrusted

import io.kotest.assertions.throwables.shouldThrowWithMessage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import it.krzeminski.snakeyaml.engine.kmp.api.Load
import it.krzeminski.snakeyaml.engine.kmp.api.LoadSettings
import it.krzeminski.snakeyaml.engine.kmp.api.SizeLimiter
import it.krzeminski.snakeyaml.engine.kmp.exceptions.YamlEngineException
import okio.Buffer
import okio.Source

class StreamingLimitTest : FunSpec({
    fun checkReads(settings: LoadSettings, prefix: String, kind: String, limit: Int) {
        val input = Buffer().writeUtf8(prefix).writeUtf8("a".repeat(100_000))
        val before = input.size
        val source = object : Source by input {
            override fun read(sink: Buffer, byteCount: Long): Long =
                input.read(sink, minOf(256L, byteCount))
        }
        shouldThrowWithMessage<YamlEngineException>("The incoming YAML $kind exceeds the limit: $limit code points.") {
            Load(settings).loadOne(source)
        }
        val bytesRead = before - input.size
        check(bytesRead <= limit + 1024 + settings.bufferSize + 256) { "Read $bytesRead bytes" }
    }

    test("document limit stops unfinished tokens while streaming") {
        val settings = LoadSettings(codePointLimit = 100, sizeLimiter = SizeLimiter.UNLIMITED)
        for (prefix in listOf("\"", "'", "k: ", "# ", "|\n  ", ">\n  ")) {
            checkReads(settings, prefix, "document", 100)
        }
    }

    test("token limits stop streaming even with an unlimited document") {
        val settings = LoadSettings(codePointLimit = Int.MAX_VALUE)
        checkReads(settings, "k: ", "scalar", 65536)
        checkReads(settings, "#", "comment", 65536)
        checkReads(settings, "&", "anchor", 512)
        checkReads(settings, "*", "alias", 512)
        checkReads(settings, "!", "tag", 512)
    }

    test("stop reading oversized continuation lines and block scalars") {
        val settings = LoadSettings(sizeLimiter = SizeLimiter(scalarLimit = 100))
        for (prefix in listOf("k: a\n  ", "|\n  ", ">\n  ")) {
            checkReads(settings, prefix, "scalar", 100)
        }
    }

    test("unlimited settings do not overflow") {
        val settings = LoadSettings(codePointLimit = Int.MAX_VALUE, sizeLimiter = SizeLimiter.UNLIMITED)
        val text = "a".repeat(100_000)
        Load(settings).loadOne("\"$text\"") shouldBe text
    }

    test("tiny buffers allow look-ahead across document boundaries") {
        Load(LoadSettings(codePointLimit = 8, bufferSize = 4))
            .loadAll("---\nfoo\n---\nbarbar\n").toList() shouldBe listOf("foo", "barbar")
        Load(LoadSettings(codePointLimit = 7, bufferSize = 4))
            .loadAll("foo\n...\n---\nbar\n").toList() shouldBe listOf("foo", "bar")
    }
})
