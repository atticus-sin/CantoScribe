package com.cantoscribe.app

import android.app.Application
import android.content.ComponentCallbacks2
import com.cantoscribe.app.asr.TranscriptionEngine
import com.cantoscribe.app.audio.AudioImporter
import com.cantoscribe.app.data.CantoScribeDatabase
import com.cantoscribe.app.data.UserPreferencesRepository
import com.cantoscribe.app.model.ModelManager
import com.cantoscribe.app.update.AppUpdateChecker

class AppContainer(application: Application) {
    val preferences = UserPreferencesRepository(application)
    val database = CantoScribeDatabase.build(application)
    val transcriptDao = database.transcriptDao()
    val modelManager = ModelManager(application)
    val audioImporter = AudioImporter(application)
    val transcriptionEngine = TranscriptionEngine(application, modelManager)
    val updateChecker = AppUpdateChecker()
}

class CantoScribeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            container.transcriptionEngine.unloadModelsAsync()
        }
    }
}
