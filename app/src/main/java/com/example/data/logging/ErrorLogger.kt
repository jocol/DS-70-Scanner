package com.example.data.logging

import android.util.Log
import com.example.data.local.ErrorCategory
import com.example.data.local.ErrorLogDao
import com.example.data.local.ErrorLogEntity
import com.example.data.local.ErrorSeverity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ErrorLogger(private val errorLogDao: ErrorLogDao) {

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  fun log(
    severity: ErrorSeverity,
    category: ErrorCategory,
    message: String,
    throwable: Throwable? = null,
    sourceDetail: String = "",
  ) {
    val detailsBuilder = StringBuilder()
    if (sourceDetail.isNotBlank()) {
      detailsBuilder.append("Context: ").append(sourceDetail.trim()).append('\n')
    }
    if (throwable != null) {
      detailsBuilder.append(throwable.stackTraceToString())
    }
    val details = detailsBuilder.toString().trim().take(4000)

    when (severity) {
      ErrorSeverity.CRITICAL -> Log.wtf(TAG, "[${category.name}] $message", throwable)
      ErrorSeverity.ERROR -> Log.e(TAG, "[${category.name}] $message", throwable)
      ErrorSeverity.WARNING -> Log.w(TAG, "[${category.name}] $message", throwable)
    }

    val entity =
      ErrorLogEntity(
        severity = severity.name,
        category = category.name,
        message = message.trim().ifEmpty { "Unknown error" },
        technicalDetails = details,
        resolved = false,
        timestampMs = System.currentTimeMillis(),
      )

    scope.launch {
      runCatching { errorLogDao.insert(entity) }
        .onFailure { dbErr -> Log.e(TAG, "Failed to persist error log to Room", dbErr) }
    }
  }

  fun logCritical(
    category: ErrorCategory,
    message: String,
    throwable: Throwable? = null,
    sourceDetail: String = "",
  ) = log(ErrorSeverity.CRITICAL, category, message, throwable, sourceDetail)

  fun logError(
    category: ErrorCategory,
    message: String,
    throwable: Throwable? = null,
    sourceDetail: String = "",
  ) = log(ErrorSeverity.ERROR, category, message, throwable, sourceDetail)

  fun logWarning(
    category: ErrorCategory,
    message: String,
    throwable: Throwable? = null,
    sourceDetail: String = "",
  ) = log(ErrorSeverity.WARNING, category, message, throwable, sourceDetail)

  fun installUncaughtExceptionHandler() {
    val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
      runCatching {
        val entity =
          ErrorLogEntity(
            severity = ErrorSeverity.CRITICAL.name,
            category = ErrorCategory.SYSTEM.name,
            message = "Uncaught exception on thread '${thread.name}': ${throwable.message ?: throwable::class.simpleName}",
            technicalDetails = throwable.stackTraceToString().take(4000),
            resolved = false,
            timestampMs = System.currentTimeMillis(),
          )
        errorLogDao.insertBlocking(entity)
      }
      previousHandler?.uncaughtException(thread, throwable)
    }
  }

  companion object {
    private const val TAG = "Ds70ErrorLogger"
  }
}
