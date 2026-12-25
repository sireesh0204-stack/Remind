package com.portfolio.remind.domain

import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.RecurrenceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class LocalReminderRephraserTest {

    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val nowMillis: Long = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
        .toInstant()
        .toEpochMilli()

    @Test
    fun stripsFillersAndTimePhrase() {
        val res = LocalReminderRephraser.process(
            rawTranscript = "Hey um remind me to buy milk at 6:30 pm please",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(res.hasTime)
        assertNotNull(res.triggerAtMillis)
        assertEquals(CaptureSource.OFFLINE_LOCAL, res.captureSource)
        assertEquals("Buy milk", res.cleanText)
    }

    @Test
    fun preservesUntimedNoteAndFlagsMissingTime() {
        val res = LocalReminderRephraser.process(
            rawTranscript = "please remind me to pick up dry cleaning",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(res.hasTime)
        assertNull(res.triggerAtMillis)
        assertEquals("Pick up dry cleaning", res.cleanText)
    }

    @Test
    fun handlesRelativeTimeAndCapitalization() {
        val res = LocalReminderRephraser.process(
            rawTranscript = "set a reminder to call the plumber in 20 minutes",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(res.hasTime)
        assertEquals("Call the plumber", res.cleanText)
    }

    @Test
    fun keepsTrailingPrepositionWhenNoTimeWasParsed() {
        val res = LocalReminderRephraser.process(
            rawTranscript = "Check what she asked for",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(res.hasTime)
        assertEquals("Check what she asked for", res.cleanText)
    }

    @Test
    fun preservesDosageAndRatioTextWhenAnotherTimeIsPresent() {
        val meds = LocalReminderRephraser.process(
            rawTranscript = "Take morning 2 tablets at 8 am",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(meds.hasTime)
        assertEquals("Take morning 2 tablets", meds.cleanText)

        val ratio = LocalReminderRephraser.process(
            rawTranscript = "Prepare 1:1 notes tomorrow",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(ratio.hasTime)
        assertEquals("Prepare 1:1 notes", ratio.cleanText)
    }

    @Test
    fun detectsExplicitNoteIntentAndStripsBoilerplate() {
        val leading = LocalReminderRephraser.process(
            rawTranscript = "This is a note, wifi password is blue42",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(leading.isNote)
        assertFalse(leading.hasTime)
        assertNull(leading.triggerAtMillis)
        assertEquals(CaptureSource.OFFLINE_LOCAL, leading.captureSource)
        assertEquals("Wifi password is blue42", leading.cleanText)

        val trailing = LocalReminderRephraser.process(
            rawTranscript = "Buy curtain rods, save it as a note",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(trailing.isNote)
        assertFalse(trailing.hasTime)
        assertNull(trailing.triggerAtMillis)
        assertEquals("Buy curtain rods", trailing.cleanText)

        val timedNote = LocalReminderRephraser.process(
            rawTranscript = "It is a note plumber comes tomorrow at 10 am",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(timedNote.isNote)
        assertFalse(timedNote.hasTime)
        assertNull(timedNote.triggerAtMillis)
        assertEquals("Plumber comes tomorrow at 10 am", timedNote.cleanText)

        val takeNote = LocalReminderRephraser.process(
            rawTranscript = "Take a note gate code is 4821",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(takeNote.isNote)
        assertFalse(takeNote.hasTime)
        assertNull(takeNote.triggerAtMillis)
        assertEquals("Gate code is 4821", takeNote.cleanText)
    }

    @Test
    fun keepsNonNoteEntriesOutOfNoteMode() {
        val meetingNotes = LocalReminderRephraser.process(
            rawTranscript = "Prepare 1:1 notes tomorrow",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(meetingNotes.isNote)
        assertTrue(meetingNotes.hasTime)
        assertNotNull(meetingNotes.triggerAtMillis)
        assertEquals("Prepare 1:1 notes", meetingNotes.cleanText)

        val doctorsNote = LocalReminderRephraser.process(
            rawTranscript = "Bring doctor's note at 3 pm",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(doctorsNote.isNote)
        assertTrue(doctorsNote.hasTime)
        assertNotNull(doctorsNote.triggerAtMillis)
        assertEquals("Bring doctor's note", doctorsNote.cleanText)

        val untimed = LocalReminderRephraser.process(
            rawTranscript = "Pick up dry cleaning",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(untimed.isNote)
        assertFalse(untimed.hasTime)
        assertNull(untimed.triggerAtMillis)
        assertEquals("Pick up dry cleaning", untimed.cleanText)
    }

    @Test
    fun stripsPeriodFirstPhraseBeforeColonTime() {
        val morning = LocalReminderRephraser.process(
            rawTranscript = "Call mom tomorrow morning 8:30",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(morning.hasTime)
        assertFalse(morning.isNote)
        assertNotNull(morning.triggerAtMillis)
        assertEquals("Call mom", morning.cleanText)
        val morningZdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(morning.triggerAtMillis!!), zone)
        assertEquals(26, morningZdt.dayOfMonth)
        assertEquals(8, morningZdt.hour)
        assertEquals(30, morningZdt.minute)

        val evening = LocalReminderRephraser.process(
            rawTranscript = "Take pills evening at 7:15",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(evening.hasTime)
        assertFalse(evening.isNote)
        assertNotNull(evening.triggerAtMillis)
        assertEquals("Take pills", evening.cleanText)
        val eveningZdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(evening.triggerAtMillis!!), zone)
        assertEquals(25, eveningZdt.dayOfMonth)
        assertEquals(19, eveningZdt.hour)
        assertEquals(15, eveningZdt.minute)
    }

    @Test
    fun doesNotTriggerNoteIntentOnPluralNotesOrNotebookWithTime() {
        val lecture = LocalReminderRephraser.process(
            rawTranscript = "Take notes at the lecture tomorrow at 10 am",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(lecture.isNote)
        assertTrue(lecture.hasTime)
        assertNotNull(lecture.triggerAtMillis)
        assertEquals("Take notes at the lecture", lecture.cleanText)

        val classNotes = LocalReminderRephraser.process(
            rawTranscript = "Write notes for class at 5 pm",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(classNotes.isNote)
        assertTrue(classNotes.hasTime)
        assertNotNull(classNotes.triggerAtMillis)
        assertEquals("Write notes for class", classNotes.cleanText)

        val notebook = LocalReminderRephraser.process(
            rawTranscript = "Take a notebook to class at 9 am",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(notebook.isNote)
        assertTrue(notebook.hasTime)
        assertNotNull(notebook.triggerAtMillis)
    }

    @Test
    fun handlesSoftNotePhrasesSafelyWhenTimeIsSpoken() {
        val noteThat = LocalReminderRephraser.process(
            rawTranscript = "Note that the dentist appointment is at 4 pm",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(noteThat.isNote)
        assertTrue(noteThat.hasTime)
        assertNotNull(noteThat.triggerAtMillis)

        val softTimed = LocalReminderRephraser.process(
            rawTranscript = "Note to self: call mom at 5 pm",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(softTimed.isNote)
        assertFalse(softTimed.hasTime)
        assertNull(softTimed.triggerAtMillis)
        assertEquals("Call mom at 5 pm", softTimed.cleanText)

        val softUntimed = LocalReminderRephraser.process(
            rawTranscript = "Note to self: buy batteries",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(softUntimed.isNote)
        assertFalse(softUntimed.hasTime)
        assertNull(softUntimed.triggerAtMillis)
        assertEquals("Buy batteries", softUntimed.cleanText)
    }

    @Test
    fun handlesCurlyApostropheInNoteIntent() {
        val leading = LocalReminderRephraser.process(
            rawTranscript = "It\u2019s a note wifi password is blue42",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(leading.isNote)
        assertFalse(leading.hasTime)
        assertNull(leading.triggerAtMillis)
        assertEquals("Wifi password is blue42", leading.cleanText)

        val trailing = LocalReminderRephraser.process(
            rawTranscript = "Gate code 4821, it\u2019s a note",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(trailing.isNote)
        assertFalse(trailing.hasTime)
        assertNull(trailing.triggerAtMillis)
        assertEquals("Gate code 4821", trailing.cleanText)
    }

    @Test
    fun routesVerbNoteWithSpokenTimeToConfirmationPreservingText() {
        val teacher = LocalReminderRephraser.process(
            rawTranscript = "Write a note to the teacher tomorrow at 8 am",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(teacher.isNote)
        assertFalse(teacher.hasTime)
        assertNull(teacher.triggerAtMillis)
        assertEquals("Write a note to the teacher tomorrow at 8 am", teacher.cleanText)

        val fridge = LocalReminderRephraser.process(
            rawTranscript = "Put a note on the fridge at 9 pm",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(fridge.isNote)
        assertFalse(fridge.hasTime)
        assertNull(fridge.triggerAtMillis)
        assertEquals("Put a note on the fridge at 9 pm", fridge.cleanText)

        val pr = LocalReminderRephraser.process(
            rawTranscript = "Add a note to the PR at 3 pm",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(pr.isNote)
        assertFalse(pr.hasTime)
        assertNull(pr.triggerAtMillis)
    }

    @Test
    fun handlesCommaAfterFillerAndRejectsHyphenatedNoteCompound() {
        val commaFiller = LocalReminderRephraser.process(
            rawTranscript = "Okay, this is a note, spare key is under the mat",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(commaFiller.isNote)
        assertFalse(commaFiller.hasTime)
        assertNull(commaFiller.triggerAtMillis)
        assertEquals("Spare key is under the mat", commaFiller.cleanText)

        val compound = LocalReminderRephraser.process(
            rawTranscript = "Note-taking supplies",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(compound.isNote)
        assertFalse(compound.hasTime)
        assertNull(compound.triggerAtMillis)
        assertEquals("Note-taking supplies", compound.cleanText)
    }

    @Test
    fun processesRecurringRemindersAndKeepsNoteOverrideClean() {
        val daily = LocalReminderRephraser.process(
            rawTranscript = "Remind me to take vitamins every day at 8 am",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(daily.isNote)
        assertTrue(daily.hasTime)
        assertNotNull(daily.triggerAtMillis)
        assertEquals(RecurrenceType.DAILY, daily.recurrence.type)
        assertEquals("Take vitamins", daily.cleanText)

        val altDays = LocalReminderRephraser.process(
            rawTranscript = "Water plants alternate days at 7 am",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(altDays.hasTime)
        assertEquals(RecurrenceType.EVERY_N_DAYS, altDays.recurrence.type)
        assertEquals(2, altDays.recurrence.interval)
        assertEquals("Water plants", altDays.cleanText)

        val bareDaily = LocalReminderRephraser.process(
            rawTranscript = "Drink water every day",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertFalse(bareDaily.isNote)
        assertFalse(bareDaily.hasTime)
        assertNull(bareDaily.triggerAtMillis)
        assertEquals(RecurrenceType.DAILY, bareDaily.recurrence.type)
        assertEquals("Drink water", bareDaily.cleanText)

        val selectiveMonths = LocalReminderRephraser.process(
            rawTranscript = "Service AC in March and September on the 15th at 11 am",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(selectiveMonths.hasTime)
        assertEquals(RecurrenceType.MONTHLY, selectiveMonths.recurrence.type)
        assertEquals(setOf(3, 9), selectiveMonths.recurrence.monthsOfYear)
        assertEquals(15, selectiveMonths.recurrence.dayOfMonth)

        val yearly = LocalReminderRephraser.process(
            rawTranscript = "Wish Mom every year on December 25 at 9 am",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(yearly.hasTime)
        assertEquals(RecurrenceType.YEARLY, yearly.recurrence.type)
        assertEquals(setOf(12), yearly.recurrence.monthsOfYear)
        assertEquals(25, yearly.recurrence.dayOfMonth)

        val noteWins = LocalReminderRephraser.process(
            rawTranscript = "This is a note, plumber comes every Monday at 10 am",
            nowMillis = nowMillis,
            zoneId = zone,
        )
        assertTrue(noteWins.isNote)
        assertFalse(noteWins.hasTime)
        assertEquals(RecurrenceType.NONE, noteWins.recurrence.type)
    }
}
