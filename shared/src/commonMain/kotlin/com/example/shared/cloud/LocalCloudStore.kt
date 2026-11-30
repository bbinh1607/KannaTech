@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)
package com.example.shared.cloud

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOne
import com.example.shared.db.AppDatabase
import com.example.shared.db.Cloud_record
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlin.uuid.Uuid

/** Durable outbox. Every local mutation calls changed() inside its data transaction. */
class LocalCloudStore(private val db: AppDatabase) {
    private val queries = db.cloudQueries
    fun counts() = combine(queries.countPending().asFlow().mapToOne(Dispatchers.IO), queries.countConflicts().asFlow().mapToOne(Dispatchers.IO)) { pending, conflicts -> pending.toInt() to conflicts.toInt() }
    fun config(key: String) = queries.getConfig(key).executeAsOneOrNull()
    fun config(key: String, value: String) = queries.setConfig(key, value)
    fun ensureTracked() = db.transaction { queries.untrackedHabits().executeAsList().forEach { changed(it.toInt()) } }
    fun changed(localId: Int, deleted: Boolean = false) {
        val existing = queries.recordByLocalId(localId.toLong()).executeAsOneOrNull()
        if (existing == null) queries.insertRecord(Uuid.random().toString(), localId.toLong(), 0, Uuid.random().toString(), 1, if (deleted) 1 else 0, null)
        else queries.markDirty(Uuid.random().toString(), if (deleted) 1 else 0, localId.toLong())
    }
    fun request(): CloudRequest = queries.inFlightRequest().executeAsOneOrNull()?.let {
        cloudJson.decodeFromString<CloudRequest>(it)
    } ?: CloudRequest(cursor(), batch()).also { queries.putRequest(cloudJson.encodeToString(it)) }
    fun cursor() = config("cursor")?.toLongOrNull() ?: 0L
    fun batch(): List<CloudChange> = db.transactionWithResult {
        val output = mutableListOf<CloudChange>()
        var bytes = 0
        for (row in queries.pendingRecords(50).executeAsList()) {
            val payload = if (row.deleted == 1L) null else row.local_id?.let { export(it) }
            val change = CloudChange(row.remote_id, row.server_version, row.mutation_id, row.deleted == 1L || payload == null, payload)
            val size = cloudJson.encodeToString(change).encodeToByteArray().size
            if (output.isNotEmpty() && bytes + size > 512 * 1024) break
            output += change; bytes += size
        }
        output
    }
    internal fun export(id: Long): CloudPayload? {
        val habit = db.habitQueries.getHabitById(id).executeAsOneOrNull() ?: return null
        val remoteId = queries.recordByLocalId(id).executeAsOneOrNull()?.remote_id
        return CloudPayload(habit.name, habit.icon, habit.color, habit.goalValue.toInt(), habit.goalUnit,
            habit.frequency, habit.repeatDays, habit.reminderTime, habit.startTime, habit.endTime,
            habit.habitType, habit.createdAt,
            db.habitQueries.getCompletionHistoryForHabit(id).executeAsList().map { CloudCompletion(it.completedDate, it.progressValue.toInt()) },
            db.habitQueries.getLogsForHabit(id).executeAsList().map { CloudLog(if (remoteId == null) it.id.toString() else "$remoteId:${it.id}", it.actionTime, it.targetDate, it.delta.toInt(), it.newValue.toInt()) },
            habit.pauseFrom, habit.pauseUntil, habit.archivedFrom,
            habit.plan_json?.let(com.example.shared.domain.model.HabitPlan::decode))
    }
    /** Acknowledgements never clear newer in-flight edits; dirty local rows are not overwritten. */
    fun apply(response: CloudResponse, sent: List<CloudChange>): Set<Int> = db.transactionWithResult {
        val affected = mutableSetOf<Int>()
        response.accepted.forEach { ack ->
            queries.recordByRemoteId(ack.id).executeAsOneOrNull()?.let { current ->
                if (ack.version >= current.server_version) queries.acknowledge(ack.version, ack.mutationId, ack.id)
            }
        }
        val sentById = sent.associateBy { it.id }
        response.conflicts.forEach { remote -> sentById[remote.id]?.let { request ->
            queries.setConflict(cloudJson.encodeToString(remote), remote.id, request.mutationId)
        } }
        response.records.forEach { remote ->
            val local = queries.recordByRemoteId(remote.id).executeAsOneOrNull()
            when {
                local != null && remote.version <= local.server_version -> Unit
                local != null && local.dirty == 1L -> {
                    // A pull can also discover a conflict when the edit was not in this upload batch.
                    queries.setConflict(cloudJson.encodeToString(remote), remote.id, local.mutation_id)
                }
                else -> applyRemote(remote, local)?.let { affected += it }
            }
        }
        config("cursor", response.cursor.toString())
        queries.clearRequest()
        affected
    }
    private fun applyRemote(remote: CloudRecord, local: Cloud_record?): Int? {
        val oldId = local?.local_id
        var id = oldId
        if (remote.deleted) {
            if (id != null) {
                db.reminderPhotoQueries.deletePhoto(id)
                db.habitQueries.deleteLogsForHabit(id); db.habitQueries.deleteCompletionsForHabit(id); db.habitQueries.deleteHabit(id)
            }
        } else {
            val p = checkNotNull(remote.payload)
            // Recreate only after explicit remote resolution, never discard a dirty local row.
            if (id != null && db.habitQueries.getHabitById(id).executeAsOneOrNull() == null) id = null
            id = writePayload(id, p)
        }
        if (local == null) queries.insertRecord(remote.id, id, remote.version, Uuid.random().toString(), 0, if (remote.deleted) 1 else 0, null)
        else queries.setRemoteState(id, remote.version, if (remote.deleted) 1 else 0, remote.id)
        return id?.toInt()
    }
    internal fun writePayload(existingId: Long?, payload: CloudPayload): Long {
        val p = payload
        val habits = db.habitQueries
        habits.insertHabit(existingId, p.name, p.icon, p.color, p.goalValue.toLong(), p.goalUnit,
            p.frequency, p.repeatDays, p.reminderTime, p.startTime, p.endTime, p.habitType, p.createdAt,
            p.pauseFrom, p.pauseUntil, p.archivedFrom, p.plan?.encode())
        val id = existingId ?: habits.lastInsertedHabitId().executeAsOne()
        habits.deleteCompletionsForHabit(id)
        habits.deleteLogsForHabit(id)
        p.completions.forEach { habits.insertCompletion(id, it.date, it.value.toLong()) }
        p.logs.forEach { habits.insertLog(id, it.actionTime, it.targetDate, it.delta.toLong(), it.newValue.toLong()) }
        return id
    }

    fun resolve(preferLocal: Boolean): Set<Int> = db.transactionWithResult {
        val changed = mutableSetOf<Int>()
        queries.conflictedRecords().executeAsList().forEach { row ->
            val remote = cloudJson.decodeFromString<CloudRecord>(checkNotNull(row.conflict))
            if (preferLocal) queries.rebaseLocal(remote.version, Uuid.random().toString(), row.remote_id)
            else applyRemote(remote, queries.recordByRemoteId(row.remote_id).executeAsOne())?.let { changed += it }
        }
        changed
    }
    fun pendingCount() = queries.countPending().executeAsOne().toInt()
    fun conflictCount() = queries.countConflicts().executeAsOne().toInt()
}
