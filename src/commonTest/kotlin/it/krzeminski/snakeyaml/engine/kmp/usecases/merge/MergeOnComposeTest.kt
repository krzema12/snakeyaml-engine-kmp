package it.krzeminski.snakeyaml.engine.kmp.usecases.merge

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import it.krzeminski.snakeyaml.engine.kmp.api.DumpSettings
import it.krzeminski.snakeyaml.engine.kmp.api.Load
import it.krzeminski.snakeyaml.engine.kmp.api.LoadSettings
import it.krzeminski.snakeyaml.engine.kmp.api.lowlevel.Compose
import it.krzeminski.snakeyaml.engine.kmp.api.lowlevel.Present
import it.krzeminski.snakeyaml.engine.kmp.api.lowlevel.Serialize
import it.krzeminski.snakeyaml.engine.kmp.exceptions.ComposerException
import it.krzeminski.snakeyaml.engine.kmp.schema.CoreSchema
import it.krzeminski.snakeyaml.engine.kmp.stringFromResources

class MergeOnComposeTest : FunSpec({
    for ((yaml, position) in listOf(
        "x: &r\n  <<: *r\n" to "line 2, column 3:",
        "&r {<<: *r}" to "line 1, column 5:",
        "&r\na: 1\n<<: [*r]\n" to "line 3, column 1:",
    )) {
        test("reject self merge at $position") {
            val error = shouldThrow<ComposerException> { Compose(LoadSettings()).compose(yaml) }
            error.message shouldContain "recursive merge is not supported"
            error.message shouldContain position
        }
    }

    for (source in listOf("*b", "[*b, *b]")) {
        test("inherit values from an ancestor via $source and keep explicit keys") {
            val yaml = "&b\n<<: {x: 1}\nc:\n  <<: $source\n  y: 2\n"
            Load().loadOne(yaml) shouldBe mapOf("x" to 1, "c" to mapOf("x" to 1, "y" to 2))
        }
    }

    test("simple load merge") {
        val out = merge(
            inputName = "/merge/issue1096-simple-merge-input.yaml",
            loadSettings = LoadSettings(schema = CoreSchema()),
        )
        val expected = stringFromResources("/merge/issue1096-simple-merge-output.yaml")
        out shouldBe expected
    }

    test("complex load merge") {
        val out = merge(
            inputName = "/merge/issue1096-complex-merge-input.yaml",
            loadSettings = LoadSettings(schema = CoreSchema()),
        )
        val expected = stringFromResources("/merge/issue1096-complex-merge-output.yaml")
        out shouldBe expected
    }

    test("specs load merge") {
        val out = merge(
            inputName = "/merge/issue1096-merge-input.yaml",
            loadSettings = LoadSettings(schema = CoreSchema()),
        )
        val expected = stringFromResources("/merge/issue1096-merge-output.yaml")
        out shouldBe expected
    }

    test("merge as scalar") {
        val str = """
            test-list:
             - &1
              a: 1
              b: 2
             - &2 <<: *1
             - <<: *2""".trimIndent()

        val loader = Compose(LoadSettings(schema = CoreSchema(), parseComments = false))

        shouldThrow<Exception> {
            loader.compose(str)
        }.also {
            it.message shouldContain "Expected mapping node or an anchor referencing mapping"
            it.message shouldContain "in reader, line 6, column 10:"
        }
    }
})

private fun merge(inputName: String, loadSettings: LoadSettings): String {
    val input = stringFromResources(inputName)
    val loader = Compose(loadSettings)
    val sourceTree = loader.compose(input)!!
    val serialize = Serialize(DumpSettings(isDereferenceAliases = true))
    val events = serialize.serializeOne(sourceTree)
    val present = Present(DumpSettings())

    return present.emitToString(events.iterator())
}
