package com.example

import android.app.Application
import com.example.data.AppDatabase
import com.example.data.ExamRepository
import com.example.data.SettingsStore

class LmcMarkerApplication : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val repository: ExamRepository by lazy { ExamRepository(database.examDao(), this) }
    val settingsStore: SettingsStore by lazy { SettingsStore(this) }
}
