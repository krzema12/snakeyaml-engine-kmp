package it.krzeminski.snakeyaml.engine.kmp.api

import it.krzeminski.snakeyaml.engine.kmp.internal.CopyDsl

/**
 * Maximum source code points per YAML token, including indicators, escapes, line breaks
 * and block indentation. The document limit in [LoadSettings.codePointLimit] applies separately.
 *
 * [anchorLimit] covers both anchors and aliases. [tagLimit] also applies separately to
 * directive names and the handle and prefix of a %TAG directive. Reserved directive
 * parameters count as a comment. A block scalar's header comment counts toward [scalarLimit].
 */
@CopyDsl
class SizeLimiter(
    val scalarLimit: Int = 64 * 1024,
    val commentLimit: Int = 64 * 1024,
    val tagLimit: Int = 512,
    val anchorLimit: Int = 512,
) {
    init {
        require(scalarLimit > 0) { "scalarLimit must be positive: $scalarLimit" }
        require(commentLimit > 0) { "commentLimit must be positive: $commentLimit" }
        require(tagLimit > 0) { "tagLimit must be positive: $tagLimit" }
        require(anchorLimit > 0) { "anchorLimit must be positive: $anchorLimit" }
    }

    companion object {
        val DEFAULT = SizeLimiter()

        /** Disables individual token limits for trusted input. */
        val UNLIMITED = SizeLimiter(Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE)
    }
}
