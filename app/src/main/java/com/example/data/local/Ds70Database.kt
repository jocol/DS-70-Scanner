package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [ScanRecordEntity::class, ErrorLogEntity::class],
  version = 2,
  exportSchema = false,
)
abstract class Ds70Database : RoomDatabase() {
  abstract fun scanRecordDao(): ScanRecordDao

  abstract fun errorLogDao(): ErrorLogDao

  companion object {
    @Volatile private var instance: Ds70Database? = null

    fun getInstance(context: Context): Ds70Database {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                Ds70Database::class.java,
                "ds70_scanner.db",
              )
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
              .also { instance = it }
        }
    }
  }
}
