package com.portfolio.remind.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.portfolio.remind.domain.RecurrenceCalculator
import com.portfolio.remind.model.CaptureSource
import com.portfolio.remind.model.RecurrenceRule
import com.portfolio.remind.model.ReminderItem
import com.portfolio.remind.model.ReminderStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.ZoneId

class ReminderRepository(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    private val _reminders = MutableStateFlow<List<ReminderItem>>(emptyList())
    val reminders: StateFlow<List<ReminderItem>> = _reminders.asStateFlow()

    init {
        reload()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE (
                $C_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $C_RAW_TEXT TEXT NOT NULL,
                $C_CLEAN_TEXT TEXT NOT NULL,
                $C_STATUS TEXT NOT NULL,
                $C_TRIGGER_AT INTEGER,
                $C_RINGTONE_URI TEXT,
                $C_RINGTONE_TITLE TEXT,
                $C_CAPTURE_SOURCE TEXT NOT NULL,
                $C_CREATED_AT INTEGER NOT NULL,
                $C_UPDATED_AT INTEGER NOT NULL,
                $C_RECURRENCE TEXT
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_reminders_status ON $TABLE($C_STATUS)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_reminders_trigger ON $TABLE($C_TRIGGER_AT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            addColumnIfMissing(db, TABLE, C_RECURRENCE, "TEXT")
        }
    }

    private fun addColumnIfMissing(db: SQLiteDatabase, table: String, column: String, typeSql: String) {
        var exists = false
        db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIdx >= 0 && cursor.getString(nameIdx) == column) {
                    exists = true
                    break
                }
            }
        }
        if (!exists) {
            db.execSQL("ALTER TABLE $table ADD COLUMN $column $typeSql")
        }
    }

    @Synchronized
    fun insert(item: ReminderItem): ReminderItem {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put(C_RAW_TEXT, item.rawTranscript)
            put(C_CLEAN_TEXT, item.cleanText)
            put(C_STATUS, item.status.name)
            if (item.triggerAtMillis != null) put(C_TRIGGER_AT, item.triggerAtMillis) else putNull(C_TRIGGER_AT)
            if (item.ringtoneUri != null) put(C_RINGTONE_URI, item.ringtoneUri) else putNull(C_RINGTONE_URI)
            if (item.ringtoneTitle != null) put(C_RINGTONE_TITLE, item.ringtoneTitle) else putNull(C_RINGTONE_TITLE)
            put(C_CAPTURE_SOURCE, item.captureSource.name)
            put(C_CREATED_AT, item.createdAtMillis)
            put(C_UPDATED_AT, now)
            val recJson = RecurrenceCalculator.toJsonOrNull(item.recurrence)
            if (recJson != null) put(C_RECURRENCE, recJson) else putNull(C_RECURRENCE)
        }
        val id = writableDatabase.insert(TABLE, null, values)
        if (id == -1L) {
            throw IllegalStateException("Failed to insert reminder into SQLite")
        }
        val saved = item.copy(id = id, updatedAtMillis = now)
        reload()
        return saved
    }

    @Synchronized
    fun update(item: ReminderItem): ReminderItem {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put(C_RAW_TEXT, item.rawTranscript)
            put(C_CLEAN_TEXT, item.cleanText)
            put(C_STATUS, item.status.name)
            if (item.triggerAtMillis != null) put(C_TRIGGER_AT, item.triggerAtMillis) else putNull(C_TRIGGER_AT)
            if (item.ringtoneUri != null) put(C_RINGTONE_URI, item.ringtoneUri) else putNull(C_RINGTONE_URI)
            if (item.ringtoneTitle != null) put(C_RINGTONE_TITLE, item.ringtoneTitle) else putNull(C_RINGTONE_TITLE)
            put(C_CAPTURE_SOURCE, item.captureSource.name)
            put(C_UPDATED_AT, now)
            val recJson = RecurrenceCalculator.toJsonOrNull(item.recurrence)
            if (recJson != null) put(C_RECURRENCE, recJson) else putNull(C_RECURRENCE)
        }
        val rows = writableDatabase.update(TABLE, values, "$C_ID = ?", arrayOf(item.id.toString()))
        if (rows <= 0) {
            throw IllegalStateException("Failed to update reminder id=${item.id} (0 rows affected)")
        }
        val updated = item.copy(updatedAtMillis = now)
        reload()
        return updated
    }

    @Synchronized
    fun delete(id: Long) {
        writableDatabase.delete(TABLE, "$C_ID = ?", arrayOf(id.toString()))
        reload()
    }

    @Synchronized
    fun getById(id: Long): ReminderItem? {
        readableDatabase.query(
            TABLE,
            null,
            "$C_ID = ?",
            arrayOf(id.toString()),
            null,
            null,
            null,
            "1",
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.toReminder() else null
        }
    }

    @Synchronized
    fun getScheduledAlarms(): List<ReminderItem> {
        return queryAll().filter {
            (it.status == ReminderStatus.SCHEDULED || it.status == ReminderStatus.SNOOZED) &&
                it.triggerAtMillis != null
        }
    }

    @Synchronized
    fun setAlarmTime(
        id: Long,
        triggerAtMillis: Long,
        cleanText: String? = null,
        ringtoneUri: String? = null,
        ringtoneTitle: String? = null,
        status: ReminderStatus = ReminderStatus.SCHEDULED,
        recurrence: RecurrenceRule? = null,
    ): ReminderItem? {
        val existing = getById(id) ?: return null
        return update(
            existing.copy(
                cleanText = cleanText ?: existing.cleanText,
                triggerAtMillis = triggerAtMillis,
                ringtoneUri = ringtoneUri ?: existing.ringtoneUri,
                ringtoneTitle = ringtoneTitle ?: existing.ringtoneTitle,
                status = status,
                recurrence = recurrence ?: existing.recurrence,
            ),
        )
    }

    @Synchronized
    fun markAsNote(id: Long, cleanText: String? = null): ReminderItem? {
        val existing = getById(id) ?: return null
        return update(
            existing.copy(
                cleanText = cleanText ?: existing.cleanText,
                triggerAtMillis = null,
                status = ReminderStatus.NOTE,
                recurrence = RecurrenceRule.NONE,
            ),
        )
    }

    @Synchronized
    fun updateById(id: Long, transform: (ReminderItem) -> ReminderItem): ReminderItem? {
        val existing = getById(id) ?: return null
        return update(transform(existing))
    }

    @Synchronized
    fun completeOrAdvance(
        id: Long,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        onlyIfDue: Boolean = false,
    ): ReminderItem? {
        val existing = getById(id) ?: return null
        if (existing.recurrence.isRepeating) {
            if (onlyIfDue && !RecurrenceCalculator.isDue(existing.triggerAtMillis, nowMillis)) {
                return existing
            }
            val nextMillis = RecurrenceCalculator.nextOccurrenceAfter(
                rule = existing.recurrence,
                previousTriggerMillis = existing.triggerAtMillis,
                nowMillis = nowMillis,
                zoneId = zoneId,
            )
            if (nextMillis != null) {
                return update(
                    existing.copy(
                        triggerAtMillis = nextMillis,
                        status = ReminderStatus.SCHEDULED,
                    ),
                )
            }
        }
        return markCompleted(id)
    }

    @Synchronized
    fun markCompleted(id: Long): ReminderItem? {
        val existing = getById(id) ?: return null
        return update(existing.copy(status = ReminderStatus.COMPLETED))
    }

    @Synchronized
    fun reload() {
        val sorted = queryAll().sortedWith(REMINDER_SORT)
        _reminders.value = sorted
    }

    private fun queryAll(): List<ReminderItem> {
        val list = mutableListOf<ReminderItem>()
        readableDatabase.query(TABLE, null, null, null, null, null, null).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(cursor.toReminder())
            }
        }
        return list
    }

    private fun Cursor.toReminder(): ReminderItem {
        val statusRaw = getString(getColumnIndexOrThrow(C_STATUS))
        val sourceRaw = getString(getColumnIndexOrThrow(C_CAPTURE_SOURCE))
        val triggerIdx = getColumnIndexOrThrow(C_TRIGGER_AT)
        val uriIdx = getColumnIndexOrThrow(C_RINGTONE_URI)
        val titleIdx = getColumnIndexOrThrow(C_RINGTONE_TITLE)
        val recIdx = getColumnIndex(C_RECURRENCE)
        val recJson = if (recIdx >= 0 && !isNull(recIdx)) getString(recIdx) else null
        return ReminderItem(
            id = getLong(getColumnIndexOrThrow(C_ID)),
            rawTranscript = getString(getColumnIndexOrThrow(C_RAW_TEXT)),
            cleanText = getString(getColumnIndexOrThrow(C_CLEAN_TEXT)),
            status = enumValues<ReminderStatus>().firstOrNull { it.name == statusRaw }
                ?: ReminderStatus.MISSING_TIME,
            triggerAtMillis = if (isNull(triggerIdx)) null else getLong(triggerIdx),
            ringtoneUri = if (isNull(uriIdx)) null else getString(uriIdx),
            ringtoneTitle = if (isNull(titleIdx)) null else getString(titleIdx),
            captureSource = enumValues<CaptureSource>().firstOrNull { it.name == sourceRaw }
                ?: CaptureSource.MANUAL,
            createdAtMillis = getLong(getColumnIndexOrThrow(C_CREATED_AT)),
            updatedAtMillis = getLong(getColumnIndexOrThrow(C_UPDATED_AT)),
            recurrence = RecurrenceCalculator.fromJson(recJson),
        )
    }

    companion object {
        private const val DB_NAME = "remind.db"
        private const val DB_VERSION = 2
        private const val TABLE = "reminders"

        private const val C_ID = "id"
        private const val C_RAW_TEXT = "raw_text"
        private const val C_CLEAN_TEXT = "clean_text"
        private const val C_STATUS = "status"
        private const val C_TRIGGER_AT = "trigger_at"
        private const val C_RINGTONE_URI = "ringtone_uri"
        private const val C_RINGTONE_TITLE = "ringtone_title"
        private const val C_CAPTURE_SOURCE = "capture_source"
        private const val C_CREATED_AT = "created_at"
        private const val C_UPDATED_AT = "updated_at"
        private const val C_RECURRENCE = "recurrence_json"

        private val REMINDER_SORT = Comparator<ReminderItem> { a, b ->
            val rankA = statusRank(a.status)
            val rankB = statusRank(b.status)
            if (rankA != rankB) return@Comparator rankA.compareTo(rankB)
            when (a.status) {
                ReminderStatus.MISSING_TIME, ReminderStatus.NOTE, ReminderStatus.COMPLETED ->
                    b.updatedAtMillis.compareTo(a.updatedAtMillis)
                ReminderStatus.SCHEDULED, ReminderStatus.SNOOZED ->
                    (a.triggerAtMillis ?: Long.MAX_VALUE).compareTo(b.triggerAtMillis ?: Long.MAX_VALUE)
            }
        }

        private fun statusRank(status: ReminderStatus): Int = when (status) {
            ReminderStatus.MISSING_TIME -> 0
            ReminderStatus.SNOOZED -> 1
            ReminderStatus.SCHEDULED -> 1
            ReminderStatus.NOTE -> 2
            ReminderStatus.COMPLETED -> 3
        }
    }
}
