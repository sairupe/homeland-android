package com.homeland.sync

import android.content.Context
import androidx.room.Room
import com.homeland.sync.core.FileHasher
import com.homeland.sync.data.local.HomeLandDatabase
import com.homeland.sync.data.local.MIGRATION_1_2
import com.homeland.sync.data.media.MediaStoreRepository
import com.homeland.sync.data.settings.SettingsRepository
import com.homeland.sync.data.upload.RemoteUploadChecker
import com.homeland.sync.data.upload.UploadRepository
import com.homeland.sync.data.upload.UploadScheduler

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: HomeLandDatabase = Room.databaseBuilder(
        appContext,
        HomeLandDatabase::class.java,
        "homeland.db",
    )
        .addMigrations(MIGRATION_1_2)
        .build()

    val mediaRepository = MediaStoreRepository(appContext.contentResolver)
    val settingsRepository = SettingsRepository(appContext)
    private val fileHasher = FileHasher(appContext.contentResolver)
    val uploadRepository = UploadRepository(
        dao = database.uploadTaskDao(),
        hasher = fileHasher,
        scheduler = UploadScheduler(appContext),
        settingsRepository = settingsRepository,
    )
    val remoteUploadChecker = RemoteUploadChecker(
        hasher = fileHasher,
        settingsRepository = settingsRepository,
    )
}
