package loli.kanna

import android.app.Application
import android.content.Intent
import loli.kanna.di.initKoin
import org.koin.android.ext.koin.androidContext

class MainApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initKoin { androidContext(this@MainApplication) }
        loli.kanna.cloud.CloudSyncCoordinator.initialize(this)
        HabitWidget.observe(this)
        // Stop an older sticky lock-screen service after upgrading; no foreground service is needed.
        stopService(Intent(this, LockScreenService::class.java))
    }
}
