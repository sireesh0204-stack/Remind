package com.portfolio.remind

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.portfolio.remind.data.ReminderRepository
import com.portfolio.remind.domain.LocalReminderRephraser
import com.portfolio.remind.domain.RecurrenceCalculator
import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.RecurrenceRule
import com.portfolio.remind.model.RecurrenceType
import com.portfolio.remind.model.ReminderItem
import com.portfolio.remind.model.ReminderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
class AndroidRuntimeSmokeTest {

    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val nowMillis: Long = ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone)
        .toInstant()
        .toEpochMilli()

    @Test
    fun recurrenceAndRephraserCompileAndParseUnderAndroidIcu() {
        val bareDaily = LocalReminderRephraser.process("Drink water daily", nowMillis, zone)
        assertFalse(bareDaily.isNote)
        assertEquals(RecurrenceType.DAILY, bareDaily.recurrence.type)

        val dailyTo = LocalReminderRephraser.process("Remind me daily to take pills at 9", nowMillis, zone)
        assertTrue(dailyTo.hasTime)
        assertEquals(RecurrenceType.DAILY, dailyTo.recurrence.type)

        val alt = LocalReminderRephraser.process("Water plants alternate days at 7 am", nowMillis, zone)
        assertTrue(alt.hasTime)
        assertEquals(RecurrenceType.EVERY_N_DAYS, alt.recurrence.type)
        assertEquals(2, alt.recurrence.interval)

        val mwf = LocalReminderRephraser.process("Yoga every Monday, Wednesday and Friday at 7 am", nowMillis, zone)
        assertTrue(mwf.hasTime)
        assertEquals(setOf(1, 3, 5), mwf.recurrence.daysOfWeek)

        val months = LocalReminderRephraser.process("Service AC in March and September on the 15th at 11 am", nowMillis, zone)
        assertTrue(months.hasTime)
        assertEquals(setOf(3, 9), months.recurrence.monthsOfYear)

        val yearly = LocalReminderRephraser.process("Wish Mom every year on December 25 at 9 am", nowMillis, zone)
        assertTrue(yearly.hasTime)
        assertEquals(RecurrenceType.YEARLY, yearly.recurrence.type)

        val weekend = LocalReminderRephraser.process("Clean garage this weekend", nowMillis, zone)
        assertFalse(weekend.recurrence.isRepeating)

        val weeklyReport = LocalReminderRephraser.process("Prepare weekly report tomorrow at 4", nowMillis, zone)
        assertFalse(weeklyReport.recurrence.isRepeating)

        val note = LocalReminderRephraser.process("This is a note, wifi password is blue42", nowMillis, zone)
        assertTrue(note.isNote)
        assertEquals(RecurrenceType.NONE, note.recurrence.type)
    }

    @Test
    fun sqliteV1ToV2MigrationIsIdempotentAndPreservesRows() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repo = ReminderRepository(context)
        val memDb = SQLiteDatabase.create(null)
        try {
            // Exact v1 schema without recurrence_json
            memDb.execSQL(
                """
                CREATE TABLE reminders (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    raw_text TEXT NOT NULL,
                    clean_text TEXT NOT NULL,
                    status TEXT NOT NULL,
                    trigger_at INTEGER,
                    ringtone_uri TEXT,
                    ringtone_title TEXT,
                    capture_source TEXT NOT NULL,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            val cv = ContentValues().apply {
                put("raw_text", "Legacy reminder")
                put("clean_text", "Legacy reminder")
                put("status", ReminderStatus.SCHEDULED.name)
                put("trigger_at", nowMillis + 3_600_000L)
                put("capture_source", CaptureSource.MANUAL.name)
                put("created_at", nowMillis)
                put("updated_at", nowMillis)
            }
            memDb.insertOrThrow("reminders", null, cv)

            // Run onUpgrade twice to prove idempotency
            repo.onUpgrade(memDb, 1, 2)
            repo.onUpgrade(memDb, 1, 2)

            memDb.rawQuery("SELECT clean_text, status, recurrence_json FROM reminders", null).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Legacy reminder", cursor.getString(0))
                assertEquals("SCHEDULED", cursor.getString(1))
                assertTrue(cursor.isNull(2))
            }
        } finally {
            memDb.close()
            repo.close()
        }
    }

    @Test
    fun repositoryCompleteOrAdvanceIsIdempotentWhenOnlyIfDue() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val repo = ReminderRepository(context)
        var insertedId = -1L
        try {
            val anchorDate = LocalDate.of(2026, 12, 25)
            val dueMillis = ZonedDateTime.of(anchorDate.year, anchorDate.monthValue, anchorDate.dayOfMonth, 8, 0, 0, 0, zone)
                .toInstant()
                .toEpochMilli()
            val rule = RecurrenceRule(
                type = RecurrenceType.DAILY,
                anchorHour = 8,
                anchorMinute = 0,
                anchorEpochDay = anchorDate.toEpochDay(),
            )
            val saved = repo.insert(
                ReminderItem(
                    rawTranscript = "Take vitamins daily at 8 am",
                    cleanText = "Take vitamins",
                    status = ReminderStatus.SCHEDULED,
                    triggerAtMillis = dueMillis,
                    captureSource = CaptureSource.MANUAL,
                    recurrence = rule,
                ),
            )
            insertedId = saved.id

            val firstAdvance = repo.completeOrAdvance(
                id = insertedId,
                nowMillis = dueMillis + 60_000L,
                zoneId = zone,
                onlyIfDue = true,
            )
            assertNotNull(firstAdvance)
            assertEquals(ReminderStatus.SCHEDULED, firstAdvance!!.status)
            assertEquals(
                LocalDate.of(2026, 12, 26),
                Instant.ofEpochMilli(firstAdvance.triggerAtMillis!!).atZone(zone).toLocalDate(),
            )

            val secondAdvance = repo.completeOrAdvance(
                id = insertedId,
                nowMillis = dueMillis + 120_000L,
                zoneId = zone,
                onlyIfDue = true,
            )
            assertEquals(firstAdvance.triggerAtMillis, secondAdvance!!.triggerAtMillis)

            val noteCleared = repo.markAsNote(insertedId)
            assertNotNull(noteCleared)
            assertEquals(ReminderStatus.NOTE, noteCleared!!.status)
            assertNull(noteCleared.triggerAtMillis)
            assertEquals(RecurrenceType.NONE, noteCleared.recurrence.type)

            val roundTrip = RecurrenceCalculator.fromJson(RecurrenceCalculator.toJsonOrNull(rule))
            assertEquals(rule, roundTrip)
        } finally {
            if (insertedId > 0L) repo.delete(insertedId)
            repo.close()
        }
    }
}
