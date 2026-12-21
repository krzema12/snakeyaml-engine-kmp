@file:Suppress("UNCHECKED_CAST")
package it.krzeminski.snakeyaml.engine.kmp.api

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.throwables.shouldThrowWithMessage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import it.krzeminski.snakeyaml.engine.kmp.api.LoadSettings.SpecVersionMutator
import it.krzeminski.snakeyaml.engine.kmp.exceptions.DuplicateKeyException
import it.krzeminski.snakeyaml.engine.kmp.schema.CoreSchema

class LoadSettingsTest : FunSpec({
    test("accept only YAML 1.2") {
        val strict12 = SpecVersionMutator { t ->
            if (t.major != 1 || t.minor != 2) {
                throw IllegalArgumentException("Only 1.2 is supported.")
            } else {
                t
            }
        }

        val settings = LoadSettings(versionFunction=strict12)
        val load = Load(settings)
        shouldThrowWithMessage<IllegalArgumentException>(message = "Only 1.2 is supported.") {
            load.loadOne("%YAML 1.1\n...\nfoo")
        }
    }

    test("do not allow duplicate keys") {
        val settings = LoadSettings(allowDuplicateKeys=false)
        val load = Load(settings)
        shouldThrow<DuplicateKeyException> {
            load.loadOne("{a: 1, a: 2}")
        }.also {
            it.message shouldContain "found duplicate key a"
        }
    }

    test("do not allow duplicate keys by default") {
        val load = Load()
        shouldThrow<DuplicateKeyException> {
            load.loadOne("{a: 1, a: 2}")
        }.also {
            it.message shouldContain "found duplicate key a"
        }
    }

    test("allow duplicate keys") {
        val settings = LoadSettings(allowDuplicateKeys=true)
        val load = Load(settings)
        val map = load.loadOne("{a: 1, a: 2}") as Map<String, Int>
        map["a"] shouldBe 2
    }

    test("set and get custom property") {
        val key = SomeKey()
        val settings = LoadSettings(
            customProperties = mapOf(
                key to "foo",
                SomeStatus.DELIVERED to "bar",
            ),
        )
        settings.customProperties[key] shouldBe "foo"
        settings.customProperties[SomeStatus.DELIVERED] shouldBe "bar"
    }

    test("set and get custom I/O buffer size") {
        val settings = LoadSettings(bufferSize=4096)
        settings.bufferSize shouldBe 4096
    }

    test("use Core schema by default") {
        val settings = LoadSettings()
        settings.schema::class shouldBe CoreSchema::class
    }

    test("copy individual size limits without changing the defaults") {
        val settings = LoadSettings()
        val changed = settings.copy {
            sizeLimiter = sizeLimiter.copy { tagLimit = 10 }
        }
        settings.sizeLimiter.tagLimit shouldBe 512
        changed.sizeLimiter.tagLimit shouldBe 10
        changed.sizeLimiter.scalarLimit shouldBe 65536
        changed.sizeLimiter.commentLimit shouldBe 65536
        changed.sizeLimiter.anchorLimit shouldBe 512
    }

    test("unlimited settings allow the maximum size for every token") {
        with(SizeLimiter.UNLIMITED) {
            scalarLimit shouldBe Int.MAX_VALUE
            commentLimit shouldBe Int.MAX_VALUE
            tagLimit shouldBe Int.MAX_VALUE
            anchorLimit shouldBe Int.MAX_VALUE
        }
    }

    test("token limits must be positive") {
        shouldThrow<IllegalArgumentException> { SizeLimiter(scalarLimit = -1) }
        shouldThrow<IllegalArgumentException> { SizeLimiter(commentLimit = 0) }
        shouldThrow<IllegalArgumentException> { SizeLimiter(tagLimit = 0) }
        shouldThrowWithMessage<IllegalArgumentException>("anchorLimit must be positive: 0") {
            SizeLimiter.DEFAULT.copy { anchorLimit = 0 }
        }
    }

    test("copy DSL smoke test") {
        val settings1 = LoadSettings()
        val settings2 = settings1.copy {
            label = "foobarbaz"
        }
        settings1.label shouldNotBe settings2.label
    }
})

private enum class SomeStatus : SettingKey {
    ORDERED, DELIVERED
}

private class SomeKey : SettingKey
