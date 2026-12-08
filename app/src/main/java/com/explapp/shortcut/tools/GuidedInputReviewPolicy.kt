package com.explapp.shortcut.tools

/** Presentation only: never feed a cleaned label back to the document provider. */
internal object GuidedInputReviewPolicy {
    private const val DISPLAY_LIMIT = 160
    private const val TAIL_LENGTH = 20

    fun displayName(providerName: String?, fallback: String): String {
        val clean = providerName.orEmpty()
            .filterNot { it == '\u061C' || it in '\u200E'..'\u200F' ||
                it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' }
            .map { if (it.isISOControl() || it.isWhitespace()) ' ' else it }
            .joinToString("")
            .trim()
            .replace(Regex(" +"), " ")
        if (clean.isEmpty()) return fallback
        val count = clean.codePointCount(0, clean.length)
        if (count <= DISPLAY_LIMIT) return clean
        val prefixEnd = clean.offsetByCodePoints(0, DISPLAY_LIMIT - TAIL_LENGTH - 1)
        val suffixStart = clean.offsetByCodePoints(0, count - TAIL_LENGTH)
        return clean.take(prefixEnd) + "…" + clean.substring(suffixStart)
    }
}
