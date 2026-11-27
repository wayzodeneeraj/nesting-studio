package com.geoproof.pro.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter fun fromType(t: MediaType): String = t.name
    @TypeConverter fun toType(s: String): MediaType = runCatching { MediaType.valueOf(s) }.getOrDefault(MediaType.PHOTO)
}

@Database(
    entities = [
        MediaEntity::class,
        ProjectEntity::class,
        StampTemplateEntity::class,
        FrameAssetEntity::class,
        FrameTemplateEntity::class,
        ScanSessionEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun media(): MediaDao
    abstract fun projects(): ProjectDao
    abstract fun stampTemplates(): StampTemplateDao
    abstract fun frameAssets(): FrameAssetDao
    abstract fun frameTemplates(): FrameTemplateDao
    abstract fun scanSessions(): ScanSessionDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "geoproof.db")
                .build()

        fun inMemory(context: Context): AppDatabase =
            Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
    }
}
