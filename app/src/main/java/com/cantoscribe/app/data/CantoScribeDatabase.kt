package com.cantoscribe.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [TranscriptEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class CantoScribeDatabase : RoomDatabase() {
    abstract fun transcriptDao(): TranscriptDao

    companion object {
        fun build(context: Context): CantoScribeDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                CantoScribeDatabase::class.java,
                "cantoscribe.db",
            ).build()
        }
    }
}
