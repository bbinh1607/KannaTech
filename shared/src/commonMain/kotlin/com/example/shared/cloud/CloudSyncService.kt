package com.example.shared.cloud

import com.example.shared.db.AppDatabase
import com.example.shared.domain.reminder.ReminderManager
import com.example.shared.data.repository.toReminderHabit
import com.russhwolf.settings.Settings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

/** Local-first sync. Network is never part of the save/progress transaction. */
@OptIn(FlowPreview::class)
class CloudSyncService(private val store: LocalCloudStore, private val api: CloudApi,
    private val settings: Settings, private val vault: CloudTokenVault,
    private val runtime: CloudRuntimeConfig, private val db: AppDatabase,
    private val reminders: ReminderManager) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(CloudStatus())
    val state = mutable.asStateFlow()
    val endpoint: String get() = settings.getStringOrNull("cloud.endpoint") ?: runtime.defaultEndpoint

    /** Emits after committed outbox changes, including edits that leave the count unchanged. */
    fun observeUploadRequests(): Flow<Unit> = combine(
        store.counts(),
        state.map { it.email != null && it.phase != CloudPhase.AUTH_REQUIRED }.distinctUntilChanged(),
    ) { (pending, conflicts), connected -> connected && pending > conflicts }
        .filter { it }
        .map { Unit }

    init {
        scope.launch {
            store.ensureTracked()
            updateSession()
            store.counts().onEach { (pending, conflicts) -> mutable.update { it.copy(pending = pending, conflicts = conflicts) } }
                .debounce(1000).collect { (pending, conflicts) ->
                    if (runtime.autoSync && pending > conflicts && vault.read() != null) sync()
                }
        }
    }
    private fun updateSession() {
        val email = settings.getStringOrNull("cloud.email")
        val token = vault.read()
        val signedOut = settings.getBoolean("cloud.signedOut", true)
        mutable.update { it.copy(email = if (!signedOut) email else null,
            phase = if (signedOut || email == null) CloudPhase.LOCAL_ONLY else if (token == null) CloudPhase.AUTH_REQUIRED else CloudPhase.READY,
            lastSyncMillis = store.config("last_sync")?.toLongOrNull()) }
    }
    suspend fun connect(endpoint: String, email: String, password: String, name: String? = null) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val normalized = try { normalizeCloudEndpoint(endpoint, runtime.allowLocalHttp) }
                catch (_: Exception) { fail(CloudError.ENDPOINT); throw IllegalArgumentException("Invalid cloud endpoint") }
            mutable.update { it.copy(phase = CloudPhase.SYNCING, error = null) }
            try {
                val auth = api.authenticate(normalized, CloudAuthRequest(email.trim(), password, name))
                val owner = store.config("owner_id")
                if (owner != null && owner != auth.user.id) {
                    scope.launch { runCatching { api.logout(normalized, auth.accessToken) } }
                    fail(CloudError.ACCOUNT_BOUND)
                    throw IllegalStateException("Local library belongs to another account")
                }
                store.ensureTracked()
                store.config("owner_id", auth.user.id)
                vault.write(auth.accessToken)
                settings.putString("cloud.endpoint", normalized)
                settings.putString("cloud.email", auth.user.email)
                settings.putBoolean("cloud.signedOut", false)
                mutable.update { it.copy(email = auth.user.email, phase = CloudPhase.READY, error = null) }
                syncLocked()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (state.value.error != CloudError.ACCOUNT_BOUND) fail(errorOf(e))
                throw e
            }
        }
    }
    suspend fun sync(): Boolean = withContext(Dispatchers.IO) { mutex.withLock { syncLocked() } }
    private suspend fun syncLocked(): Boolean {
        val token = vault.read()
        if (token == null) { updateSession(); return true }
        mutable.update { it.copy(phase = CloudPhase.SYNCING, error = null) }
        return try {
            store.ensureTracked()
            var rounds = 0
            var more: Boolean
            do {
                val request = store.request()
                val changes = request.changes
                val before = request.cursor
                val response = api.exchange(endpoint, token, request)
                check(response.cursor >= before) { "Invalid server cursor" }
                reminders.withReminderLock {
                    val changed = store.apply(response, changes)
                    refreshReminders(changed)
                }
                more = response.hasMore || store.batch().isNotEmpty()
                check(!response.hasMore || response.cursor > before) { "Server cursor did not advance" }
                rounds++
            } while (more && rounds < 100)
            store.config("last_sync", Clock.System.now().toEpochMilliseconds().toString())
            val conflicts = store.conflictCount()
            mutable.update { it.copy(phase = if (conflicts > 0) CloudPhase.CONFLICT else CloudPhase.READY,
                pending = store.pendingCount(), conflicts = conflicts, error = null,
                lastSyncMillis = store.config("last_sync")?.toLongOrNull()) }
            true
        } catch (e: CancellationException) {
            fail(CloudError.NETWORK)
            throw e
        }
        catch (e: Exception) {
            val error = errorOf(e)
            if (error == CloudError.AUTH) vault.write(null)
            fail(error); false
        }
    }
    private fun refreshReminders(ids: Set<Int>) {
        ids.forEach { id ->
            val habit = db.habitQueries.getHabitById(id.toLong()).executeAsOneOrNull()?.toReminderHabit()
            if (habit == null) reminders.cancelReminder(id) else reminders.scheduleReminder(habit)
        }
    }
    suspend fun resolveAllConflicts(preferLocal: Boolean) = withContext(Dispatchers.IO) {
        mutex.withLock {
            reminders.withReminderLock { refreshReminders(store.resolve(preferLocal)) }
            syncLocked()
        }
    }
    suspend fun signOut() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val token = vault.read(); val server = endpoint
            vault.write(null)
            settings.putBoolean("cloud.signedOut", true)
            mutable.update { it.copy(email = null, phase = CloudPhase.LOCAL_ONLY, error = null) }
            // Revocation is best effort; local logout never waits on a dead/offline backend.
            if (token != null) scope.launch { runCatching { api.logout(server, token) } }
        }
    }
    private fun fail(error: CloudError) {
        mutable.update { it.copy(error = error, phase = when (error) {
            CloudError.NETWORK -> CloudPhase.OFFLINE
            CloudError.AUTH -> CloudPhase.AUTH_REQUIRED
            else -> CloudPhase.ERROR
        }) }
    }
    private fun errorOf(error: Exception): CloudError = when (error) {
        is CloudApiException -> when (error.code) { 401 -> CloudError.AUTH; 422, 413 -> CloudError.VALIDATION; else -> CloudError.SERVER }
        is IllegalArgumentException, is IllegalStateException -> CloudError.SERVER
        else -> CloudError.NETWORK
    }
    fun close() { scope.cancel() }
}
