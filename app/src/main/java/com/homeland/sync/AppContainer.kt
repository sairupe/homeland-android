package com.homeland.sync

import android.content.Context
import androidx.room.Room
import com.homeland.sync.core.FileHasher
import com.homeland.sync.data.local.HomeLandDatabase
import com.homeland.sync.data.local.MIGRATION_1_2
import com.homeland.sync.data.local.MIGRATION_2_3
import com.homeland.sync.data.local.MIGRATION_3_4
import com.homeland.sync.data.hash.FullHashScanScheduler
import com.homeland.sync.data.hash.MediaHashRepository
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
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
        .build()

    val mediaRepository = MediaStoreRepository(appContext.contentResolver)
    val settingsRepository = SettingsRepository(appContext)
    private val fileHasher = FileHasher(appContext.contentResolver)
    val mediaHashRepository = MediaHashRepository(
        mediaHashDao = database.mediaHashDao(),
        hasher = fileHasher,
    )
    val fullHashScanScheduler = FullHashScanScheduler(appContext)
    val uploadRepository = UploadRepository(
        dao = database.uploadTaskDao(),
        mediaHashRepository = mediaHashRepository,
        scheduler = UploadScheduler(appContext),
        settingsRepository = settingsRepository,
    )
    val remoteUploadChecker = RemoteUploadChecker(
        mediaHashRepository = mediaHashRepository,
        settingsRepository = settingsRepository,
    )
}
