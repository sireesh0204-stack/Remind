package com.portfolio.remind.domain

import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.ParsedReminderResult
import com.portfolio.remind.model.RecurrenceRule
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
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

    private val DECLARATIVE_NOTE_REGEX = Regex(
        """^\s*(?:(?:hey|ok|okay|hi|please|um+|uh+|so)[\s,]+)*(?:(?:this|it)\s+is\s+(?:just\s+)?a\s+note|it['’]?s\s+(?:just\s+)?a\s+note|just\s+a\s+note|new\s+note)\b\s*[:,\-]?\s*(?:that\s+)?""",
        RegexOption.IGNORE_CASE,
    )

    private val VERB_LEADING_NOTE_REGEX = Regex(
        """^\s*(?:(?:hey|ok|okay|hi|please|um+|uh+|so)[\s,]+)*(?:(?:create|make|take|save|add|write|keep|put|record)\s+(?:this\s+|it\s+)?(?:as\s+)?(?:a\s+)?note|note\s+down)\b\s*[:,\-]?\s*(?:that\s+)?""",
        RegexOption.IGNORE_CASE,
    )

    private val SOFT_LEADING_NOTE_REGEX = Regex(
        """^\s*(?:(?:hey|ok|okay|hi|please|um+|uh+|so)[\s,]+)*(?:note\s+to\s+self\b|note\s*[:,]|note\s+-\s)\s*[:,\-]?\s*(?:that\s+)?""",
        RegexOption.IGNORE_CASE,
    )

    private val TRAILING_NOTE_REGEX = Regex(
        """(?:[\s,.;\-]+|^)(?:(?:this|it)\s+is\s+(?:just\s+)?a\s+note|it['’]?s\s+(?:just\s+)?a\s+note|(?:save|keep|store|mark|make|put)\s+(?:this\s+|it\s+)?(?:as\s+)?(?:a\s+)?note|as\s+a\s+note|just\s+a\s+note)\b[\s.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    private val INLINE_FILLERS = Regex("""\b(?:um+|uh+|er+|hmm+)\b""", RegexOption.IGNORE_CASE)
    private val TRAILING_PLEASE = Regex("""[\s,]+(?:please|thanks|thank\s+you|bro|dear|okay|ok)\.?$""", RegexOption.IGNORE_CASE)
    private val DANGLING_PREP = Regex("""\b(?:at|by|on|in|for|after)\s*$""", RegexOption.IGNORE_CASE)
    private val LEADING_PREP = Regex("""^(?:at|by|on|in|for|after)\s+""", RegexOption.IGNORE_CASE)
    private val MULTI_SPACE = Regex("""\s{2,}""")

    private const val QUANTITY_UNIT_PATTERN =
        "tablets?|pills?|capsules?|drops?|mg|ml|mins?|minutes?|hrs?|hours?|days?|weeks?|times?|items?|cups?|liters?|kg|g|l|rupees?|rs"

    private val PERIOD_FIRST_REGEX = Regex(
        """\b(?:morning|afternoon|evening|night|tonight)\s+(?:at\s+)?\d{1,2}(?::\d{2})?(?!(?:\d|:\d))(?:\s*(?:ki|baje)\b)?(?!\s*(?:(?:a\.?m\.?|p\.?m\.?)(?![a-z])|(?:$QUANTITY_UNIT_PATTERN)\b))""",
        RegexOption.IGNORE_CASE,
    )

    private val COLON_TIME_REGEX = Regex(
        """\b(?:(at\s+|by\s+))?(\d{1,2}:\d{2})(?:\s*(a\.?m\.?|p\.?m\.?))?\b""",
        RegexOption.IGNORE_CASE,
    )

    private val STRIPPABLE_TIME_PHRASES = listOf(
        Regex("""\b(?:in|after)\s+(?:\d+|an?|one|half\s+an?)\s*(?:hours?|hrs?|hr)\s*(?:and\s*)?\d*\s*(?:minutes?|mins?|min)?\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:in|after)\s+(?:half\s+an?\s+hour|\d+\s*(?:minutes?|mins?|min|hours?|hrs?|hr)|(?:an?|one)\s+(?:hour|hr|minute|min))\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:day\s+after\s+tomorrow|tomorrow|today|tonight|this\s+(?:morning|afternoon|evening|night))\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:(?:next|this|on)\s+)?(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:at\s+|by\s+)?\d{1,2}\s+[0-5]\d\s*(?:a\.?m\.?|p\.?m\.?)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:at\s+|by\s+)?\d{1,2}\s*(?:a\.?m\.?|p\.?m\.?|ki|baje|o'?\s*clock)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:at\s+|by\s+)(?:noon|midday|midnight)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:at|by)\s+\d{1,2}\b(?!\s*(?:$QUANTITY_UNIT_PATTERN)\b)""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:in\s+the\s+(?:morning|afternoon|evening|night)|at\s+night)\b""", RegexOption.IGNORE_CASE),
    )

    internal fun isDeclarativeNoteIntent(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return DECLARATIVE_NOTE_REGEX.containsMatchIn(trimmed) || TRAILING_NOTE_REGEX.containsMatchIn(trimmed)
    }

    internal fun detectNoteIntent(
        raw: String,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        if (isDeclarativeNoteIntent(trimmed)) return true
        if (VERB_LEADING_NOTE_REGEX.containsMatchIn(trimmed) || SOFT_LEADING_NOTE_REGEX.containsMatchIn(trimmed)) {
            val body = stripNotePhrases(trimmed)
            return !LocalTimeParser.parse(body, nowMillis, zoneId).hasTime &&
                !LocalRecurrenceParser.parse(body).rule.isRepeating
        }
        return false
    }

    internal fun isAmbiguousNoteWithTime(
        raw: String,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || isDeclarativeNoteIntent(trimmed)) return false
        if (VERB_LEADING_NOTE_REGEX.containsMatchIn(trimmed) || SOFT_LEADING_NOTE_REGEX.containsMatchIn(trimmed)) {
            val body = stripNotePhrases(trimmed)
            return LocalTimeParser.parse(body, nowMillis, zoneId).hasTime ||
                LocalRecurrenceParser.parse(body).rule.isRepeating
        }
        return false
    }

    internal fun stripNotePhrases(text: String): String {
        return text
            .replace(DECLARATIVE_NOTE_REGEX, "")
            .replace(VERB_LEADING_NOTE_REGEX, "")
            .replace(SOFT_LEADING_NOTE_REGEX, "")
            .replace(TRAILING_NOTE_REGEX, "")
            .replace(MULTI_SPACE, " ")
            .trim(' ', ',', ';', '-', '.', ':')
    }

    fun process(
        rawTranscript: String,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        fallbackNote: String? = null,
    ): ParsedReminderResult {
        val raw = rawTranscript.trim()
        val isNote = detectNoteIntent(raw, nowMillis, zoneId)
        if (isNote) {
            var cleanNote = stripNotePhrases(raw)
            cleanNote = cleanNote.replace(INLINE_FILLERS, "")
            cleanNote = cleanNote
                .replace(MULTI_SPACE, " ")
                .trim(' ', ',', ';', '-', '.')
                .replace(TRAILING_PLEASE, "")
                .replace(MULTI_SPACE, " ")
                .trim(' ', ',', ';', '-', '.')
            if (cleanNote.length < 2) {
                cleanNote = raw.replace(MULTI_SPACE, " ").trim()
            }
            val sentence = cleanNote.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
            }
            return ParsedReminderResult(
                rawTranscript = raw,
                cleanText = sentence,
                hasTime = false,
                triggerAtMillis = null,
                captureSource = CaptureSource.OFFLINE_LOCAL,
                fallbackNote = fallbackNote,
                isNote = true,
            )
        }

        if (isAmbiguousNoteWithTime(raw, nowMillis, zoneId)) {
            var cleanBody = if (VERB_LEADING_NOTE_REGEX.containsMatchIn(raw)) {
                raw.replace(FILLER_PREFIXES[0], "")
            } else {
                stripNotePhrases(raw)
            }
            cleanBody = cleanBody.replace(INLINE_FILLERS, "")
            cleanBody = cleanBody
                .replace(MULTI_SPACE, " ")
                .trim(' ', ',', ';', '-', '.')
                .replace(TRAILING_PLEASE, "")
                .replace(MULTI_SPACE, " ")
                .trim(' ', ',', ';', '-', '.')
            if (cleanBody.length < 2) {
                cleanBody = raw.replace(MULTI_SPACE, " ").trim()
            }
            val sentence = cleanBody.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
            }
            val preservedRecurrence = LocalRecurrenceParser.parse(raw).rule.sanitized()
            return ParsedReminderResult(
                rawTranscript = raw,
                cleanText = sentence,
                hasTime = false,
                triggerAtMillis = null,
                captureSource = CaptureSource.OFFLINE_LOCAL,
                fallbackNote = fallbackNote,
                isNote = false,
                recurrence = preservedRecurrence,
            )
        }

        val recParse = LocalRecurrenceParser.parse(raw)
        val workingText = if (recParse.rule.isRepeating) recParse.strippedText else raw
        val parseTimeInput = if (recParse.rule.isRepeating && recParse.impliedPeriod != null) {
            "$workingText in the ${recParse.impliedPeriod}"
        } else {
            workingText
        }
        val parsedTime = LocalTimeParser.parse(parseTimeInput, nowMillis, zoneId)

        var clean = workingText
        for (regex in FILLER_PREFIXES) {
            clean = clean.replace(regex, "")
        }
        clean = clean.replace(INLINE_FILLERS, "")

        if (parsedTime.hasTime) {
            // Strip period-first phrases ("morning 8:30") before COLON_TIME_REGEX so "morning" isn't left dangling.
            clean = clean.replace(PERIOD_FIRST_REGEX, " ")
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

        if (parsedTime.hasTime || recParse.rule.isRepeating) {
            clean = clean
                .replace(DANGLING_PREP, "")
                .replace(LEADING_PREP, "")
        }

        clean = clean
            .replace(MULTI_SPACE, " ")
            .trim(' ', ',', ';', '-', '.')

        if (clean.length < 2) {
            clean = workingText.replace(MULTI_SPACE, " ").trim().ifEmpty {
                raw.replace(MULTI_SPACE, " ").trim()
            }
        }

        val sentence = clean.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
        }

        if (recParse.rule.isRepeating) {
            val seedTrigger = when {
                parsedTime.hasTime && parsedTime.triggerAtMillis != null -> parsedTime.triggerAtMillis
                recParse.hasCalendarAnchor -> {
                    val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
                    ZonedDateTime.of(today, LocalTime.of(9, 0), zoneId).toInstant().toEpochMilli()
                }
                else -> null
            }
            return if (seedTrigger != null) {
                val (alignedTrigger, anchoredRule) = RecurrenceCalculator.alignFirstTrigger(
                    rule = recParse.rule,
                    desiredTriggerMillis = seedTrigger,
                    nowMillis = nowMillis,
                    zoneId = zoneId,
                )
                ParsedReminderResult(
                    rawTranscript = raw,
                    cleanText = sentence,
                    hasTime = true,
                    triggerAtMillis = alignedTrigger,
                    captureSource = CaptureSource.OFFLINE_LOCAL,
                    fallbackNote = fallbackNote,
                    isNote = false,
                    recurrence = anchoredRule,
                )
            } else {
                ParsedReminderResult(
                    rawTranscript = raw,
                    cleanText = sentence,
                    hasTime = false,
                    triggerAtMillis = null,
                    captureSource = CaptureSource.OFFLINE_LOCAL,
                    fallbackNote = fallbackNote,
                    isNote = false,
                    recurrence = recParse.rule.sanitized(),
                )
            }
        }

        return ParsedReminderResult(
            rawTranscript = raw,
            cleanText = sentence,
            hasTime = parsedTime.hasTime,
            triggerAtMillis = parsedTime.triggerAtMillis,
            captureSource = CaptureSource.OFFLINE_LOCAL,
            fallbackNote = fallbackNote,
            isNote = false,
        )
    }
}
