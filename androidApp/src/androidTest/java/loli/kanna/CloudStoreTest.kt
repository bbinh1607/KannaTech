package loli.kanna

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.example.shared.cloud.CloudAccepted
import com.example.shared.cloud.CloudChange
import com.example.shared.cloud.CloudCompletion
import com.example.shared.cloud.CloudLog
import com.example.shared.cloud.CloudPayload
import com.example.shared.cloud.CloudRecord
import com.example.shared.cloud.CloudResponse
import com.example.shared.cloud.LocalCloudStore
import com.example.shared.data.repository.HabitRepositoryImpl
import com.example.shared.db.AppDatabase
import com.example.shared.domain.model.Habit
import com.example.shared.domain.model.HabitLog
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import kotlin.time.Instant

/** Real SQLite transactions, without Koin, app data, reminders, networking or a sync worker. */
@RunWith(AndroidJUnit4::class)
class CloudStoreTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var databaseName: String
    private var driver: AndroidSqliteDriver? = null
    private lateinit var db: AppDatabase
    private lateinit var store: LocalCloudStore
    private lateinit var repository: HabitRepositoryImpl
    private val date = LocalDate(2026, 11, 16)
    private val createdAt = Instant.parse("2026-01-01T00:00:00Z")

    @Before
    fun setUp() {
        databaseName = "cloud-store-test-${UUID.randomUUID()}.db"
        openFixture()
    }

    private fun openFixture() {
        val opened = AndroidSqliteDriver(AppDatabase.Schema, context, databaseName)
        driver = opened
        db = AppDatabase(opened)
        store = LocalCloudStore(db)
        repository = HabitRepositoryImpl(db, null, store)
    }

    private fun reopenFixture() {
        driver?.close()
        driver = null
        openFixture()
    }

    @After
    fun tearDown() {
        try {
            driver?.close()
        } finally {
            driver = null
            context.deleteDatabase(databaseName)
        }
    }

    private suspend fun createHabit(name: String = "Offline habit"): Habit {
        val habit = Habit(name = name, icon = "book", color = 0xFF123456L,
            goalValue = 10, goalUnit = "pages", frequency = "Hàng ngày",
            reminderTime = null, createdAt = createdAt)
        repository.upsertHabit(habit)
        val id = db.habitQueries.lastInsertedHabitId().executeAsOne().toInt()
        return habit.copy(id = id)
    }

    private fun response(
        cursor: Long = 1,
        records: List<CloudRecord> = emptyList(),
        accepted: List<CloudAccepted> = emptyList(),
        conflicts: List<CloudRecord> = emptyList(),
    ) = CloudResponse(cursor = cursor, records = records, accepted = accepted, conflicts = conflicts)

    private fun acknowledge(change: CloudChange, version: Long = 1, cursor: Long = version) {
        store.apply(response(cursor, accepted = listOf(CloudAccepted(change.id, change.mutationId, version))), listOf(change))
    }

    private fun payload(name: String = "Cloud habit") = CloudPayload(
        name = name, icon = "cloud", color = 0xFF654321L, goalValue = 8,
        goalUnit = "minutes", frequency = "Hàng ngày", repeatDays = "1,3,5",
        reminderTime = "09:15", startTime = "08:00", endTime = "20:00",
        habitType = "BUILD", createdAt = createdAt.toEpochMilliseconds(),
        completions = listOf(CloudCompletion(date.toString(), 4), CloudCompletion("2026-11-17", 2)),
        logs = listOf(CloudLog("server-log-1", 1000L, date.toString(), 4, 4),
            CloudLog("server-log-2", 2000L, "2026-11-17", 2, 2)),
    )

    @Test
    fun offlineCreateEditProgressAndDeleteRemainInDurableOutbox() = runBlocking {
        val habit = createHabit()
        val initial = store.batch().single()
        assertEquals(0L, initial.baseVersion)
        assertFalse(initial.deleted)
        assertEquals(habit.name, initial.payload!!.name)
        assertEquals(1, store.pendingCount())

        repository.upsertHabit(habit.copy(name = "Edited offline"))
        repository.updateHabitProgress(habit.id, date, 3)
        val edited = store.batch().single()
        assertEquals(initial.id, edited.id)
        assertNotEquals(initial.mutationId, edited.mutationId)
        assertEquals("Edited offline", edited.payload!!.name)
        assertEquals(listOf(CloudCompletion(date.toString(), 3)), edited.payload!!.completions)
        assertEquals(3, edited.payload!!.logs.single().delta)
        assertEquals(3, edited.payload!!.logs.single().newValue)
        reopenFixture()
        assertEquals(listOf(edited), store.batch())

        repository.deleteHabit(habit.id)
        val tombstone = store.batch().single()
        assertEquals(initial.id, tombstone.id)
        assertTrue(tombstone.deleted)
        assertNull(tombstone.payload)
        assertNotEquals(edited.mutationId, tombstone.mutationId)
        assertNull(repository.getHabitById(habit.id))
        assertTrue(db.habitQueries.getCompletionHistoryForHabit(habit.id.toLong()).executeAsList().isEmpty())
        assertTrue(db.habitQueries.getLogsForHabit(habit.id.toLong()).executeAsList().isEmpty())
        reopenFixture()
        assertEquals(listOf(tombstone), store.batch())
        assertEquals(1, store.pendingCount())
    }

    @Test
    fun lostAcknowledgementRetriesPersistedRequestAndCannotClearNewerEdit() = runBlocking {
        val habit = createHabit()
        val sent = store.request()
        val first = sent.changes.single()
        // Server accepted this request, but the response was lost before apply().
        repository.upsertHabit(habit.copy(name = "Edited while response lost"))
        repository.updateHabitProgress(habit.id, date, 2)
        reopenFixture()
        assertEquals("Retry must retain cursor, mutation IDs and original payload", sent, store.request())
        val newer = store.batch().single()
        assertNotEquals(first.mutationId, newer.mutationId)
        assertEquals(habit.name, store.request().changes.single().payload!!.name)

        val accepted = response(cursor = 12,
            accepted = listOf(CloudAccepted(first.id, first.mutationId, 7)),
            records = listOf(CloudRecord(first.id, 7, false, first.payload)))
        store.apply(accepted, sent.changes)
        assertEquals(1, store.pendingCount())
        assertEquals(0, store.conflictCount())
        assertEquals("Edited while response lost", repository.getHabitById(habit.id)!!.name)
        assertEquals(12L, store.cursor())
        val next = store.request()
        assertEquals(12L, next.cursor)
        assertEquals(7L, next.changes.single().baseVersion)
        assertEquals(newer.mutationId, next.changes.single().mutationId)
        assertEquals(2, next.changes.single().payload!!.completions.single().value)
        acknowledge(next.changes.single(), version = 8, cursor = 13)
        assertEquals(0, store.pendingCount())
        reopenFixture()
        assertTrue(store.request().changes.isEmpty())
        assertEquals(13L, store.cursor())
    }

    @Test
    fun remoteSnapshotDownloadsMetadataProgressLogsAndTombstoneWithoutEchoUpload() = runBlocking {
        val remote = CloudRecord("remote-habit", 3, false, payload())
        val affected = store.apply(response(cursor = 5, records = listOf(remote)), emptyList())
        val id = affected.single()
        val habit = repository.getHabitById(id)!!
        assertEquals(remote.payload!!.name, habit.name)
        assertEquals(remote.payload!!.icon, habit.icon)
        assertEquals(remote.payload!!.color, habit.color)
        assertEquals(remote.payload!!.goalValue, habit.goalValue)
        assertEquals(remote.payload!!.goalUnit, habit.goalUnit)
        assertEquals(remote.payload!!.frequency, habit.frequency)
        assertEquals(remote.payload!!.repeatDays, habit.repeatDays)
        assertEquals(remote.payload!!.reminderTime, habit.reminderTime)
        assertEquals(remote.payload!!.startTime, habit.startTime)
        assertEquals(remote.payload!!.endTime, habit.endTime)
        assertEquals(remote.payload!!.habitType, habit.habitType.name)
        assertEquals(createdAt, habit.createdAt)
        assertEquals(mapOf(date.toString() to 4L, "2026-11-17" to 2L),
            db.habitQueries.getCompletionHistoryForHabit(id.toLong()).executeAsList()
                .associate { it.completedDate to it.progressValue })
        val logs = db.habitQueries.getLogsForHabit(id.toLong()).executeAsList()
        assertEquals(setOf(1000L, 2000L), logs.map { it.actionTime }.toSet())
        assertEquals(setOf(Triple(date.toString(), 4L, 4L), Triple("2026-11-17", 2L, 2L)),
            logs.map { Triple(it.targetDate, it.delta, it.newValue) }.toSet())
        assertEquals(0, store.pendingCount())
        assertTrue(store.batch().isEmpty())
        // Replayed snapshots must not duplicate logs or create new local IDs.
        assertTrue(store.apply(response(5, records = listOf(remote)), emptyList()).isEmpty())
        assertEquals(2, db.habitQueries.getLogsForHabit(id.toLong()).executeAsList().size)
        assertEquals(setOf(id), store.apply(response(6,
            records = listOf(CloudRecord(remote.id, 4, true))), emptyList()))
        assertNull(repository.getHabitById(id))
        assertTrue(db.habitQueries.getCompletionHistoryForHabit(id.toLong()).executeAsList().isEmpty())
        assertTrue(db.habitQueries.getLogsForHabit(id.toLong()).executeAsList().isEmpty())
        reopenFixture()
        val tombstone = db.cloudQueries.recordByRemoteId(remote.id).executeAsOne()
        assertEquals(1L, tombstone.deleted)
        assertEquals(4L, tombstone.server_version)
        assertEquals(0, store.pendingCount())
        // An older live snapshot must not resurrect a remotely deleted habit.
        store.apply(response(6, records = listOf(remote)), emptyList())
        assertNull(repository.getHabitById(id))
    }

    @Test
    fun explicitLocalConflictResolutionPreservesLocalSnapshotAndRebasesMutation() = runBlocking {
        val habit = createHabit()
        repository.updateHabitProgress(habit.id, date, 3)
        val sent = store.request().changes.single()
        val remote = CloudRecord(sent.id, 9, false, payload("Different cloud version"))
        store.apply(response(9, conflicts = listOf(remote)), listOf(sent))
        assertEquals(habit.name, repository.getHabitById(habit.id)!!.name)
        assertEquals(1, store.conflictCount())
        assertTrue("Conflicts must not upload before an explicit choice", store.batch().isEmpty())
        reopenFixture()
        assertEquals(1, store.conflictCount())
        assertTrue(store.resolve(preferLocal = true).isEmpty())
        val rebased = store.batch().single()
        assertEquals(0, store.conflictCount())
        assertEquals(1, store.pendingCount())
        assertEquals(9L, rebased.baseVersion)
        assertNotEquals(sent.mutationId, rebased.mutationId)
        assertEquals(sent.payload, rebased.payload)
        acknowledge(rebased, version = 10)
        assertEquals(0, store.pendingCount())
    }

    @Test
    fun explicitRemoteConflictResolutionReplacesLocalProgressAndLogsWithoutEcho() = runBlocking {
        val habit = createHabit()
        repository.updateHabitProgress(habit.id, date, 7)
        val sent = store.request().changes.single()
        val remote = CloudRecord(sent.id, 11, false, payload())
        store.apply(response(11, conflicts = listOf(remote)), listOf(sent))
        assertEquals(habit.name, repository.getHabitById(habit.id)!!.name)
        assertEquals(7L, db.habitQueries.getCompletionForHabitByDate(habit.id.toLong(), date.toString()).executeAsOne().progressValue)
        reopenFixture()
        assertEquals(setOf(habit.id), store.resolve(preferLocal = false))
        assertEquals(remote.payload!!.name, repository.getHabitById(habit.id)!!.name)
        assertEquals(4L, db.habitQueries.getCompletionForHabitByDate(habit.id.toLong(), date.toString()).executeAsOne().progressValue)
        assertEquals(2, db.habitQueries.getLogsForHabit(habit.id.toLong()).executeAsList().size)
        assertEquals(0, store.conflictCount())
        assertEquals(0, store.pendingCount())
        assertTrue(store.batch().isEmpty())
    }

    @Test
    fun dirtyLocalDeleteIsNotResurrectedByPullUntilRemoteResolution() = runBlocking {
        val habit = createHabit()
        val initial = store.batch().single()
        acknowledge(initial)
        repository.deleteHabit(habit.id)
        val remote = CloudRecord(initial.id, 2, false, payload("Restored only by choice"))
        store.apply(response(2, records = listOf(remote)), emptyList())
        assertNull(repository.getHabitById(habit.id))
        assertEquals(1, store.conflictCount())
        assertTrue(store.batch().isEmpty())
        val restoredId = store.resolve(preferLocal = false).single()
        assertEquals("Restored only by choice", repository.getHabitById(restoredId)!!.name)
        assertEquals(0, store.pendingCount())
        assertEquals(0, store.conflictCount())
    }

    @Test
    fun standaloneLogInsertMarksPreviouslySyncedHabitDirty() = runBlocking {
        val habit = createHabit()
        acknowledge(store.batch().single())
        assertEquals(0, store.pendingCount())
        repository.insertLog(HabitLog(id = 0, habitId = habit.id, actionTime = createdAt,
            targetDate = date, delta = 2, newValue = 2))
        assertEquals("A public log mutation must be backed up without an unrelated later edit", 1, store.pendingCount())
        val log = store.batch().single().payload!!.logs.single()
        assertEquals(2, log.delta)
        assertEquals(2, log.newValue)
    }

    @Test
    fun cloudWriteFailureRollsBackHabitInsertEditProgressAndDelete() = runBlocking {
        executeSql("CREATE TRIGGER abort_cloud_insert BEFORE INSERT ON cloud_record BEGIN SELECT RAISE(ABORT, 'injected cloud failure'); END")
        try {
            expectWriteFailure { createHabit("Must roll back") }
            assertTrue(db.habitQueries.getAllHabits().executeAsList().isEmpty())
            assertEquals(0, store.pendingCount())
        } finally {
            executeSql("DROP TRIGGER IF EXISTS abort_cloud_insert")
        }
        val habit = createHabit()
        repository.updateHabitProgress(habit.id, date, 3)
        acknowledge(store.batch().single())
        val before = db.cloudQueries.recordByLocalId(habit.id.toLong()).executeAsOne()
        executeSql("CREATE TRIGGER abort_cloud_update BEFORE UPDATE ON cloud_record BEGIN SELECT RAISE(ABORT, 'injected cloud failure'); END")
        try {
            expectWriteFailure { repository.upsertHabit(habit.copy(name = "Must roll back")) }
            expectWriteFailure { repository.updateHabitProgress(habit.id, date, 4) }
            expectWriteFailure { repository.deleteHabit(habit.id) }
            assertEquals(habit, repository.getHabitById(habit.id))
            assertEquals(3L, db.habitQueries.getCompletionForHabitByDate(habit.id.toLong(), date.toString()).executeAsOne().progressValue)
            assertEquals(1, db.habitQueries.getLogsForHabit(habit.id.toLong()).executeAsList().size)
            assertEquals(before, db.cloudQueries.recordByLocalId(habit.id.toLong()).executeAsOne())
            assertEquals(0, store.pendingCount())
        } finally {
            executeSql("DROP TRIGGER IF EXISTS abort_cloud_update")
        }
        // Removing the fault restores normal writes, not just reads of cached state.
        assertEquals(7, repository.updateHabitProgress(habit.id, date, 4).progress)
        assertEquals(1, store.pendingCount())
    }

    @Test
    fun failedRemoteSnapshotRollsBackDataCursorAndKeepsPersistedRequest() = runBlocking {
        val request = store.request()
        executeSql("CREATE TRIGGER abort_remote_cloud_write BEFORE INSERT ON cloud_record BEGIN SELECT RAISE(ABORT, 'injected cloud failure'); END")
        try {
            expectWriteFailure {
                store.apply(response(15, records = listOf(CloudRecord("remote-failing", 1, false, payload()))), request.changes)
            }
            assertTrue(db.habitQueries.getAllHabits().executeAsList().isEmpty())
            assertEquals(0L, store.cursor())
            assertEquals(0, store.pendingCount())
            assertNotNull(db.cloudQueries.inFlightRequest().executeAsOneOrNull())
            assertEquals(request, store.request())
        } finally {
            executeSql("DROP TRIGGER IF EXISTS abort_remote_cloud_write")
        }
        store.apply(response(15, records = listOf(CloudRecord("remote-failing", 1, false, payload()))), request.changes)
        assertEquals(1, db.habitQueries.getAllHabits().executeAsList().size)
        assertEquals(15L, store.cursor())
        assertNull(db.cloudQueries.inFlightRequest().executeAsOneOrNull())
    }

    private fun executeSql(sql: String) {
        checkNotNull(driver).execute(null, sql, 0)
    }

    private suspend fun expectWriteFailure(action: suspend () -> Unit) {
        var failure: Exception? = null
        try {
            action()
        } catch (error: Exception) {
            failure = error
        }
        assertNotNull("Expected the injected SQLite trigger to reject the write", failure)
        assertTrue("Failure should come from the injected trigger: $failure",
            generateSequence<Throwable>(failure) { it.cause }
                .any { it.message?.contains("injected cloud failure") == true })
    }
}
