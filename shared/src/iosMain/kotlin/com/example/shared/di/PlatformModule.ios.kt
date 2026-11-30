package com.example.shared.di

import com.example.shared.db.DriverFactory
import org.koin.dsl.module
import com.example.shared.cloud.*
import com.example.shared.domain.reminder.ReminderManager
import com.example.shared.domain.model.Habit

actual val platformModule = module {
    single { DriverFactory() }
    single { CloudRuntimeConfig() }
    single<CloudTokenVault> { MemoryCloudTokenVault() }
    single<ReminderManager> { object : ReminderManager {
        override fun scheduleReminder(habit: Habit) = Unit
        override fun cancelReminder(habitId: Int) = Unit
    } }
}
