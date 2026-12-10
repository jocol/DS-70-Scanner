package com.example.data.repository

import android.graphics.Bitmap
import com.example.data.local.ErrorCategory
import com.example.data.local.ErrorLogDao
import com.example.data.local.ErrorLogEntity
import com.example.data.local.ScanRecordDao
import com.example.data.local.ScanRecordEntity
import com.example.data.local.ScannerSettings
import com.example.data.local.ScannerSettingsStore
import com.example.data.logging.ErrorLogger
import com.example.usb.ScanDocumentExporter
import com.example.usb.ScanPageSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.Flow

class ScannerRepository(
  private val scanRecordDao: ScanRecordDao,
  private val errorLogDao: ErrorLogDao,
  private val settingsStore: ScannerSettingsStore,
  private val exporter: ScanDocumentExporter,
  val errorLogger: ErrorLogger,
) {
  val allScans: Flow<List<ScanRecordEntity>> = scanRecordDao.observeAll()
  val scanCount: Flow<Int> = scanRecordDao.observeCount()
  val latestScan: Flow<ScanRecordEntity?> = scanRecordDao.observeLatest()

  val allErrors: Flow<List<ErrorLogEntity>> = errorLogDao.observeAll()
  val totalErrorCount: Flow<Int> = errorLogDao.observeTotalCount()
  val unresolvedErrorCount: Flow<Int> = errorLogDao.observeUnresolvedCount()

  val settings: Flow<ScannerSettings> = settingsStore.settingsFlow

  suspend fun saveScannedDocument(
    pages: List<Bitmap>,
    title: String,
    deviceLabel: String,
    currentSettings: ScannerSettings,
  ): Result<ScanRecordEntity> {
    val exportResult =
      exporter.saveBatchToLocalFiles(
        pages = pages,
        title = title,
        format = currentSettings.outputFormat,
        pageSize = currentSettings.pageSize,
      )
    val exported =
      exportResult.getOrElse { err ->
        return Result.failure(err)
      }

    return try {
      val entity =
        ScanRecordEntity(
          title = title.trim().ifBlank { exported.documentFile.nameWithoutExtension },
          filePath = exported.documentFile.absolutePath,
          thumbnailPath = exported.thumbnailFile?.absolutePath.orEmpty(),
          format = currentSettings.outputFormat.name,
          mimeType = currentSettings.outputFormat.mimeType,
          pageCount = pages.size,
          dpi = currentSettings.dpi.dpi,
          colorMode = currentSettings.colorMode.label,
          pageSize = currentSettings.pageSize.label,
          byteSize = exported.byteSize,
          deviceLabel = deviceLabel,
          timestampMs = System.currentTimeMillis(),
        )
      val newId = scanRecordDao.insert(entity)
      Result.success(entity.copy(id = newId))
    } catch (t: Throwable) {
      exporter.deleteFiles(
        exported.documentFile.absolutePath,
        exported.thumbnailFile?.absolutePath.orEmpty(),
      )
      errorLogger.logError(
        category = ErrorCategory.STORAGE_IO,
        message = "Failed to save scan record in Room database",
        throwable = t,
      )
      Result.failure(t)
    }
  }

  suspend fun appendPagesToSavedPdf(
    existingRecord: ScanRecordEntity,
    newPages: List<Bitmap>,
    pageSize: ScanPageSize,
  ): Result<ScanRecordEntity> {
    val appendResult =
      exporter.appendPagesToPdf(
        existingPdfPath = existingRecord.filePath,
        newPages = newPages,
        pageSize = pageSize,
      )
    val appended =
      appendResult.getOrElse { err ->
        return Result.failure(err)
      }

    return try {
      val now = System.currentTimeMillis()
      scanRecordDao.updatePdfStats(
        id = existingRecord.id,
        pageCount = appended.totalPageCount,
        byteSize = appended.byteSize,
        timestampMs = now,
      )
      Result.success(
        existingRecord.copy(
          pageCount = appended.totalPageCount,
          byteSize = appended.byteSize,
          timestampMs = now,
        )
      )
    } catch (t: Throwable) {
      errorLogger.logError(
        category = ErrorCategory.STORAGE_IO,
        message = "Failed to update PDF page count in Room database",
        throwable = t,
      )
      Result.failure(t)
    }
  }

  suspend fun updateScanMetadata(id: Long, title: String, notes: String) {
    try {
      scanRecordDao.updateMetadata(id, title.trim(), notes.trim())
    } catch (t: Throwable) {
      errorLogger.logError(
        category = ErrorCategory.STORAGE_IO,
        message = "Failed to update scan #$id metadata",
        throwable = t,
      )
    }
  }

  suspend fun deleteScan(record: ScanRecordEntity) {
    try {
      scanRecordDao.deleteById(record.id)
      exporter.deleteFiles(record.filePath, record.thumbnailPath)
    } catch (t: Throwable) {
      errorLogger.logError(
        category = ErrorCategory.STORAGE_IO,
        message = "Failed to delete scan #${record.id}",
        throwable = t,
      )
    }
  }

  suspend fun clearAllScans(records: List<ScanRecordEntity>) {
    try {
      scanRecordDao.clearAll()
      records.forEach { exporter.deleteFiles(it.filePath, it.thumbnailPath) }
    } catch (t: Throwable) {
      errorLogger.logError(
        category = ErrorCategory.STORAGE_IO,
        message = "Failed to clear saved scans",
        throwable = t,
      )
    }
  }

  suspend fun setErrorResolved(id: Long, resolved: Boolean) {
    try {
      errorLogDao.setResolved(id, resolved)
    } catch (t: Throwable) {
      errorLogger.logError(
        category = ErrorCategory.STORAGE_IO,
        message = "Failed to update error #$id status",
        throwable = t,
      )
    }
  }

  suspend fun resolveAllErrors() {
    try {
      errorLogDao.resolveAll()
    } catch (t: Throwable) {
      errorLogger.logError(
        category = ErrorCategory.STORAGE_IO,
        message = "Failed to resolve all error logs",
        throwable = t,
      )
    }
  }

  suspend fun deleteError(id: Long) {
    try {
      errorLogDao.deleteById(id)
    } catch (t: Throwable) {
      errorLogger.logError(
        category = ErrorCategory.STORAGE_IO,
        message = "Failed to delete error log #$id",
        throwable = t,
      )
    }
  }

  suspend fun clearAllErrors() {
    try {
      errorLogDao.clearAll()
    } catch (t: Throwable) {
      errorLogger.logError(
        category = ErrorCategory.STORAGE_IO,
        message = "Failed to clear error logs",
        throwable = t,
      )
    }
  }

  suspend fun updateSettings(transform: (ScannerSettings) -> ScannerSettings) {
    try {
      settingsStore.updateSettings(transform)
    } catch (t: Throwable) {
      errorLogger.logError(
        category = ErrorCategory.STORAGE_IO,
        message = "Failed to persist DS-70 scan settings",
        throwable = t,
      )
    }
  }

  fun buildErrorsCsv(errors: List<ErrorLogEntity>): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US)
    val sb = StringBuilder("id,timestamp,severity,category,resolved,message,technical_details\n")
    for (err in errors) {
      sb
        .append(err.id)
        .append(',')
        .append(csvEscape(fmt.format(Date(err.timestampMs))))
        .append(',')
        .append(csvEscape(err.severity))
        .append(',')
        .append(csvEscape(err.category))
        .append(',')
        .append(err.resolved)
        .append(',')
        .append(csvEscape(err.message))
        .append(',')
        .append(csvEscape(err.technicalDetails))
        .append('\n')
    }
    return sb.toString()
  }

  private fun csvEscape(value: String): String {
    val escaped = value.replace("\"", "\"\"")
    return "\"$escaped\""
  }
}
