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
    entities = [
        UploadTaskEntity::class,
        MediaHashEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
@TypeConverters(UploadStatusConverter::class, MediaHashStateConverter::class)
abstract class HomeLandDatabase : RoomDatabase() {
    abstract fun uploadTaskDao(): UploadTaskDao
    abstract fun mediaHashDao(): MediaHashDao
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "ALTER TABLE upload_tasks ADD COLUMN uploader TEXT NOT NULL DEFAULT ''",
        )
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `media_hash_cache` (" +
                "`mediaKey` TEXT NOT NULL, " +
                "`volumeName` TEXT NOT NULL, " +
                "`mediaStoreId` INTEGER NOT NULL, " +
                "`mediaType` TEXT NOT NULL, " +
                "`displayName` TEXT NOT NULL, " +
                "`sizeBytes` INTEGER NOT NULL, " +
                "`dateModifiedMillis` INTEGER NOT NULL, " +
                "`sha256` TEXT, " +
                "`hashState` TEXT NOT NULL, " +
                "`hashedAt` INTEGER, " +
                "`errorMessage` TEXT, " +
                "PRIMARY KEY(`mediaKey`))",
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_media_hash_cache_sha256` " +
                "ON `media_hash_cache` (`sha256`)",
        )
        database.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_media_hash_cache_hashState` " +
                "ON `media_hash_cache` (`hashState`)",
        )
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS `sha256_status` (" +
                "`endpoint` TEXT NOT NULL, " +
                "`sha256` TEXT NOT NULL, " +
                "`remoteExists` INTEGER NOT NULL, " +
                "`mediaId` TEXT, " +
                "`checkedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`endpoint`, `sha256`))",
        )
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(database: SupportSQLiteDatabase) {
        database.execSQL("DROP TABLE IF EXISTS `sha256_status`")
    }
}
