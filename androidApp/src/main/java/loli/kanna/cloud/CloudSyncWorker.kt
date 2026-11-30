package loli.kanna.cloud

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.work.*
import com.example.shared.cloud.CloudError
import com.example.shared.cloud.CloudPhase
import com.example.shared.cloud.CloudSyncService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext
import java.util.concurrent.TimeUnit

class CloudSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val service = GlobalContext.get().get<CloudSyncService>()
        if (service.sync()) {
            val status = service.state.value
            return if ((status.phase == CloudPhase.READY || status.phase == CloudPhase.CONFLICT) &&
                status.pending > status.conflicts
            ) Result.retry() else Result.success()
        }
        return when (service.state.value.error) {
            CloudError.NETWORK, CloudError.SERVER -> Result.retry()
            else -> Result.success() // Credentials/conflicts require user action, not a busy retry loop.
        }
    }
}

/** Network-constrained persisted work; no polling thread or foreground service. */
object CloudSyncCoordinator {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var registered = false
    @Synchronized fun initialize(context: Context) {
        if (registered) return
        registered = true
        val app = context.applicationContext
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork("kanna-cloud-periodic", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CloudSyncWorker>(15, TimeUnit.MINUTES).setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
        scope.launch {
            GlobalContext.get().get<CloudSyncService>().observeUploadRequests().collect {
                enqueue(app)
            }
        }
        val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        try {
            connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { enqueue(app) }
            })
        } catch (_: SecurityException) { /* Periodic WorkManager sync remains available. */ }
        enqueue(app)
    }
    fun enqueue(context: Context) {
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork("kanna-cloud-now", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
    }
}
