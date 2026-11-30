package loli.kanna

import android.net.ConnectivityManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.shared.cloud.CloudApi
import com.example.shared.cloud.CloudAuthRequest
import com.example.shared.cloud.CloudRequest
import com.example.shared.cloud.CloudSyncService
import com.example.shared.cloud.LocalCloudStore
import com.example.shared.db.AppDatabase
import com.example.shared.domain.model.Habit
import com.example.shared.domain.repository.HabitRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.util.UUID
import kotlin.time.Clock

/** Opt-in integration test for a fresh emulator install and a disposable local Kanna server. */
@RunWith(AndroidJUnit4::class)
class CloudReconnectTest {
    @Test
    fun localWritesUploadAutomaticallyWhenNetworkReturns() = runBlocking {
        val endpoint = InstrumentationRegistry.getArguments().getString("cloudTestEndpoint")
            ?: return@runBlocking
        assumeTrue("Expected a disposable emulator server", endpoint.startsWith("http://10.0.2.2:"))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val koin = GlobalContext.get()
        val store = koin.get<LocalCloudStore>()
        val db = koin.get<AppDatabase>()
        val service = koin.get<CloudSyncService>()
        val repository = koin.get<HabitRepository>()
        val api = koin.get<CloudApi>()
        assumeTrue("Use a fresh app install", store.config("owner_id") == null &&
            db.habitQueries.countHabits().executeAsOne() == 0L)
        val network = instrumentation.targetContext.getSystemService(ConnectivityManager::class.java)
        val marker = UUID.randomUUID().toString()
        val email = "sync-$marker@example.com"
        val password = "OfflineTest-$marker"
        val date = LocalDate(2026, 11, 19)
        fun shell(command: String) {
            instrumentation.uiAutomation.executeShellCommand(command).use {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(it.dup()).use { stream -> stream.readBytes() }
            }
        }

        service.connect(endpoint, email, password, "Reconnect test")
        try {
            shell("svc wifi disable")
            shell("svc data disable")
            withTimeout(30_000) { while (network.activeNetwork != null) delay(200) }

            repository.upsertHabit(
                Habit(name = marker, icon = "book", color = 0xFF123456L, goalValue = 10,
                    goalUnit = "pages", frequency = "Hàng ngày", reminderTime = null, createdAt = Clock.System.now()),
            )
            val id = db.habitQueries.lastInsertedHabitId().executeAsOne().toInt()
            repository.updateHabitProgress(id, date, 3)
            assertEquals(marker, repository.getHabitById(id)?.name)
            assertEquals(1, store.pendingCount())
            delay(1_500)
            assertEquals(1, store.pendingCount())

            shell("svc wifi enable")
            shell("svc data enable")
            withTimeout(120_000) { while (store.pendingCount() != 0) delay(250) }

            val token = api.authenticate(service.endpoint, CloudAuthRequest(email, password)).accessToken
            val remote = api.exchange(service.endpoint, token, CloudRequest(0, emptyList())).records
            val uploaded = remote.mapNotNull { it.payload }.single { it.name == marker }
            assertTrue(uploaded.completions.any { it.date == date.toString() && it.value == 3 })
        } finally {
            shell("svc wifi enable")
            shell("svc data enable")
            service.signOut()
        }
    }
}
