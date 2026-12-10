package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ErrorSeverity(val label: String) {
  CRITICAL("Critical"),
  ERROR("Error"),
  WARNING("Warning"),
}

enum class ErrorCategory(val label: String) {
  USB_HOST("USB Host"),
  USB_PERMISSION("USB Permission"),
  ESCI2_PROTOCOL("ESC/I-2"),
  IMAGE_PDF("Image / PDF"),
  STORAGE_IO("Local Storage"),
  SYSTEM("System"),
}

@Entity(tableName = "error_logs")
data class ErrorLogEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val severity: String,
  val category: String,
  val message: String,
  val technicalDetails: String = "",
  val resolved: Boolean = false,
  val timestampMs: Long = System.currentTimeMillis(),
)
