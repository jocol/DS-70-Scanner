package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ErrorLogDao {
  @Query("SELECT * FROM error_logs ORDER BY timestampMs DESC")
  fun observeAll(): Flow<List<ErrorLogEntity>>

  @Query("SELECT COUNT(*) FROM error_logs")
  fun observeTotalCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM error_logs WHERE resolved = 0")
  fun observeUnresolvedCount(): Flow<Int>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(log: ErrorLogEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  fun insertBlocking(log: ErrorLogEntity): Long

  @Query("UPDATE error_logs SET resolved = :resolved WHERE id = :id")
  suspend fun setResolved(id: Long, resolved: Boolean)

  @Query("UPDATE error_logs SET resolved = 1 WHERE resolved = 0")
  suspend fun resolveAll()

  @Query("DELETE FROM error_logs WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM error_logs")
  suspend fun clearAll()
}
