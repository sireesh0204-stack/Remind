package com.portfolio.remind.domain

import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.ParsedReminderResult
import java.time.ZoneId
import java.util.Locale

/**
 * Fast, deterministic offline sentence rephraser (< 5ms).
 * Cleans spoken filler words and assistant lead-ins into a crisp reminder sentence,
 * while extracting any time expression with [LocalTimeParser].
 */
object LocalReminderRephraser {

    private val FILLER_PREFIXES = listOf(
        Regex("""^\s*(?:hey\s+|ok\s+|okay\s+|hi\s+|please\s+|um+\s+|uh+\s+|so\s+)+""", RegexOption.IGNORE_CASE),
        Regex(
            """^\s*(?:can\s+you\s+|could\s+you\s+|would\s+you\s+)?(?:please\s+)?(?:set\s+(?:a\s+|an\s+)?(?:reminder|alarm)\s+(?:to|for|that)|remind\s+me\s+(?:to|that|about)|don'?t\s+let\s+me\s+forget\s+(?:to|that)?|remember\s+to|i\s+need\s+to|i\s+have\s+to)\s+""",
            RegexOption.IGNORE_CASE,
        ),
    )

    private val INLINE_FILLERS = Regex("""\b(?:um+|uh+|er+|hmm+)\b""", RegexOption.IGNORE_CASE)
    private val TRAILING_PLEASE = Regex("""[\s,]+(?:please|thanks|thank\s+you|bro|dear|okay|ok)\.?$""", RegexOption.IGNORE_CASE)
    private val DANGLING_PREP = Regex("""\b(?:at|by|on|in|for|after)\s*$""", RegexOption.IGNORE_CASE)
    private val LEADING_PREP = Regex("""^(?:at|by|on|in|for|after)\s+""", RegexOption.IGNORE_CASE)
    private val MULTI_SPACE = Regex("""\s{2,}""")

    private const val QUANTITY_UNIT_PATTERN =
        "tablets?|pills?|capsules?|drops?|mg|ml|mins?|minutes?|hrs?|hours?|days?|weeks?|times?|items?|cups?|liters?|kg|g|l|rupees?|rs"

    private val COLON_TIME_REGEX = Regex(
        """\b(?:(at\s+|by\s+))?(\d{1,2}:\d{2})(?:\s*(a\.?m\.?|p\.?m\.?))?\b""",
        RegexOption.IGNORE_CASE,
    )

    private val STRIPPABLE_TIME_PHRASES = listOf(
        Regex("""\b(?:in|after)\s+(?:\d+|an?|one|half\s+an?)\s*(?:hours?|hrs?|hr)\s*(?:and\s*)?\d*\s*(?:minutes?|mins?|min)?\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:in|after)\s+(?:half\s+an?\s+hour|\d+\s*(?:minutes?|mins?|min|hours?|hrs?|hr)|(?:an?|one)\s+(?:hour|hr|minute|min))\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:day\s+after\s+tomorrow|tomorrow|today|tonight|this\s+(?:morning|afternoon|evening|night))\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:(?:next|this|on)\s+)?(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b""", RegexOption.IGNORE_CASE),
        Regex(
            """\b(?:morning|afternoon|evening|night|tonight)\s+(?:at\s+)?\d{1,2}(?::\d{2})?(?!(?:\d|:\d))(?:\s*(?:ki|baje)\b)?(?!\s*(?:(?:a\.?m\.?|p\.?m\.?)(?![a-z])|(?:$QUANTITY_UNIT_PATTERN)\b))""",
            RegexOption.IGNORE_CASE,
        ),
        Regex("""\b(?:at\s+|by\s+)?\d{1,2}\s+[0-5]\d\s*(?:a\.?m\.?|p\.?m\.?)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:at\s+|by\s+)?\d{1,2}\s*(?:a\.?m\.?|p\.?m\.?|ki|baje|o'?\s*clock)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:at\s+|by\s+)(?:noon|midday|midnight)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:at|by)\s+\d{1,2}\b(?!\s*(?:$QUANTITY_UNIT_PATTERN)\b)""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:in\s+the\s+(?:morning|afternoon|evening|night)|at\s+night)\b""", RegexOption.IGNORE_CASE),
    )

    fun process(
        rawTranscript: String,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        fallbackNote: String? = null,
    ): ParsedReminderResult {
        val raw = rawTranscript.trim()
        val parsedTime = LocalTimeParser.parse(raw, nowMillis, zoneId)

        var clean = raw
        for (regex in FILLER_PREFIXES) {
            clean = clean.replace(regex, "")
        }
        clean = clean.replace(INLINE_FILLERS, "")

        if (parsedTime.hasTime) {
            val matchedLower = parsedTime.matchedText.orEmpty().lowercase(Locale.ROOT)
            clean = COLON_TIME_REGEX.replace(clean) { match ->
                val hasPrep = match.groupValues[1].isNotEmpty()
                val timeToken = match.groupValues[2]
                val hasMeridiem = match.groupValues[3].isNotEmpty()
                if (hasPrep || hasMeridiem || matchedLower.contains(timeToken.lowercase(Locale.ROOT))) {
                    " "
                } else {
                    match.value
                }
            }
            for (regex in STRIPPABLE_TIME_PHRASES) {
                clean = clean.replace(regex, " ")
            }
        }

        clean = clean
            .replace(MULTI_SPACE, " ")
            .trim(' ', ',', ';', '-', '.')
            .replace(TRAILING_PLEASE, "")

        if (parsedTime.hasTime) {
            clean = clean
                .replace(DANGLING_PREP, "")
                .replace(LEADING_PREP, "")
        }

        clean = clean
            .replace(MULTI_SPACE, " ")
            .trim(' ', ',', ';', '-', '.')

        if (clean.length < 2) {
            clean = raw.replace(MULTI_SPACE, " ").trim()
        }

        val sentence = clean.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
        }

        return ParsedReminderResult(
            rawTranscript = raw,
            cleanText = sentence,
            hasTime = parsedTime.hasTime,
            triggerAtMillis = parsedTime.triggerAtMillis,
            captureSource = CaptureSource.OFFLINE_LOCAL,
            fallbackNote = fallbackNote,
        )
    }
}
