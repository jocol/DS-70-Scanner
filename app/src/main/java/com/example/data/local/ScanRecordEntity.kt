package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scan_records")
data class ScanRecordEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val title: String,
  val filePath: String,
  val thumbnailPath: String = "",
  val format: String,
  val mimeType: String,
  val pageCount: Int,
  val dpi: Int,
  val colorMode: String,
  val pageSize: String,
  val byteSize: Long,
  val deviceLabel: String,
  val notes: String = "",
  val timestampMs: Long = System.currentTimeMillis(),
)
