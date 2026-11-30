package com.example.shared.di

import com.example.shared.db.DriverFactory
import com.example.shared.domain.reminder.ReminderManager
import com.example.shared.reminder.AndroidReminderManager
import org.koin.dsl.module
import com.example.shared.cloud.*
import android.content.Context
import android.content.pm.ApplicationInfo

actual val platformModule = module {
    single { DriverFactory(get()) }
    single<CloudTokenVault> { AndroidCloudTokenVault(get()) }
    single {
        val debug = get<Context>().applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        CloudRuntimeConfig(debug, if (debug) "http://10.0.2.2:8000/api/v1" else "", autoSync = false)
    }
    single<ReminderManager> { AndroidReminderManager(get(), get()) }
}
