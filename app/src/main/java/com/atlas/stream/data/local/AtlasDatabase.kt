package com.atlas.stream.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [WatchlistEntity::class, HistoryEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AtlasDatabase : RoomDatabase() {
    abstract fun dao(): AtlasDao

    companion object {
        fun create(context: Context): AtlasDatabase =
            Room.databaseBuilder(context.applicationContext, AtlasDatabase::class.java, "atlas.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
