package com.homeland.sync.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class UploadStatusConverter {
    @TypeConverter
    fun fromUploadStatus(status: UploadStatus): String = status.name

    @TypeConverter
    fun toUploadStatus(value: String): UploadStatus = UploadStatus.valueOf(value)
}

@Database(
    entities = [UploadTaskEntity::class],
    version = 1,
    exportSchema = false,
)
@TypeConverters(UploadStatusConverter::class)
abstract class HomeLandDatabase : RoomDatabase() {
    abstract fun uploadTaskDao(): UploadTaskDao
}
