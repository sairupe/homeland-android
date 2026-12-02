package com.homeland.sync.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class UploadStatusConverter {
    @TypeConverter
    fun fromUploadStatus(status: UploadStatus): String = status.name

    @TypeConverter
    fun toUploadStatus(value: String): UploadStatus = UploadStatus.valueOf(value)
}

@Database(
    entities = [UploadTaskEntity::class],
    version = 2,
    exportSchema = false,
)
@TypeConverters(UploadStatusConverter::class)
abstract class HomeLandDatabase : RoomDatabase() {
    abstract fun uploadTaskDao(): UploadTaskDao
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE upload_tasks ADD COLUMN uploader TEXT NOT NULL DEFAULT ''",
        )
    }
}
