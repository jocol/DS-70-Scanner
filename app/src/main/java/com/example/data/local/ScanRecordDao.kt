package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanRecordDao {
  @Query("SELECT * FROM scan_records ORDER BY timestampMs DESC")
  fun observeAll(): Flow<List<ScanRecordEntity>>

  @Query("SELECT COUNT(*) FROM scan_records")
  fun observeCount(): Flow<Int>

  @Query("SELECT * FROM scan_records ORDER BY timestampMs DESC LIMIT 1")
  fun observeLatest(): Flow<ScanRecordEntity?>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(record: ScanRecordEntity): Long

  @Query("UPDATE scan_records SET title = :title, notes = :notes WHERE id = :id")
  suspend fun updateMetadata(id: Long, title: String, notes: String)

  @Query(
    "UPDATE scan_records SET pageCount = :pageCount, byteSize = :byteSize, timestampMs = :timestampMs WHERE id = :id"
  )
  suspend fun updatePdfStats(id: Long, pageCount: Int, byteSize: Long, timestampMs: Long)

  @Query("DELETE FROM scan_records WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Query("DELETE FROM scan_records")
  suspend fun clearAll()
}
