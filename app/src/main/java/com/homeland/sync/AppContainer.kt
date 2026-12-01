package com.homeland.sync

import android.content.Context
import androidx.room.Room
import com.homeland.sync.core.FileHasher
import com.homeland.sync.data.local.HomeLandDatabase
import com.homeland.sync.data.media.MediaStoreRepository
import com.homeland.sync.data.settings.SettingsRepository
import com.homeland.sync.data.upload.UploadRepository
import com.homeland.sync.data.upload.UploadScheduler

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: HomeLandDatabase = Room.databaseBuilder(
        appContext,
        HomeLandDatabase::class.java,
        "homeland.db",
    ).build()

    val mediaRepository = MediaStoreRepository(appContext.contentResolver)
    val settingsRepository = SettingsRepository(appContext)
    val uploadRepository = UploadRepository(
        dao = database.uploadTaskDao(),
        hasher = FileHasher(appContext.contentResolver),
        scheduler = UploadScheduler(appContext),
    )
}
