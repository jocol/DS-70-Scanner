package com.example.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ErrorCategory
import com.example.data.local.ErrorLogEntity
import com.example.data.local.ErrorSeverity
import com.example.data.local.ScanRecordEntity
import com.example.data.local.ScannerSettings
import com.example.data.repository.ScannerRepository
import com.example.usb.EpsonDs70UsbManager
import com.example.usb.ScanColorMode
import com.example.usb.ScanDocumentExporter
import com.example.usb.ScanDpi
import com.example.usb.ScanOutputFormat
import com.example.usb.ScanPageSize
import com.example.usb.UsbConnectionState
import com.example.usb.UsbDeviceInfo
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Ds70UiState(
  val isUsbHostSupported: Boolean = true,
  val detectedDevices: List<UsbDeviceInfo> = emptyList(),
  val usbState: UsbConnectionState = UsbConnectionState.Disconnected,
  val settings: ScannerSettings = ScannerSettings(),
  val batchPages: List<Bitmap> = emptyList(),
  val isSavingBatch: Boolean = false,
  val appendTargetPdf: ScanRecordEntity? = null,
  val latestSavedPdf: ScanRecordEntity? = null,
  val totalScanCount: Int = 0,
  val unresolvedErrorCount: Int = 0,
  val totalErrorCount: Int = 0,
)

class Ds70ViewModel(
  private val repository: ScannerRepository,
  private val usbManager: EpsonDs70UsbManager,
  private val exporter: ScanDocumentExporter,
) : ViewModel() {

  private val _batchPages = MutableStateFlow<List<Bitmap>>(emptyList())
  private val _isSavingBatch = MutableStateFlow(false)
  private val _appendTargetPdf = MutableStateFlow<ScanRecordEntity?>(null)

  private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
  val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

  private val _scansSearchQuery = MutableStateFlow("")
  val scansSearchQuery: StateFlow<String> = _scansSearchQuery.asStateFlow()

  private val _scansFormatFilter = MutableStateFlow<ScanOutputFormat?>(null)
  val scansFormatFilter: StateFlow<ScanOutputFormat?> = _scansFormatFilter.asStateFlow()

  private val _errorSeverityFilter = MutableStateFlow<ErrorSeverity?>(null)
  val errorSeverityFilter: StateFlow<ErrorSeverity?> = _errorSeverityFilter.asStateFlow()

  private val _errorCategoryFilter = MutableStateFlow<ErrorCategory?>(null)
  val errorCategoryFilter: StateFlow<ErrorCategory?> = _errorCategoryFilter.asStateFlow()

  private val _errorSearchQuery = MutableStateFlow("")
  val errorSearchQuery: StateFlow<String> = _errorSearchQuery.asStateFlow()

  private val latestSavedPdfFlow =
    combine(repository.allScans, repository.latestScan) { allScans, _ ->
      allScans.firstOrNull { it.format == ScanOutputFormat.PDF.name }
    }

  val uiState: StateFlow<Ds70UiState> =
    combine(
        usbManager.isUsbHostSupported,
        usbManager.detectedDevices,
        usbManager.connectionState,
        repository.settings,
        _batchPages,
        _isSavingBatch,
        _appendTargetPdf,
        latestSavedPdfFlow,
        repository.scanCount,
        repository.unresolvedErrorCount,
        repository.totalErrorCount,
      ) { values ->
        @Suppress("UNCHECKED_CAST")
        Ds70UiState(
          isUsbHostSupported = values[0] as Boolean,
          detectedDevices = values[1] as List<UsbDeviceInfo>,
          usbState = values[2] as UsbConnectionState,
          settings = values[3] as ScannerSettings,
          batchPages = values[4] as List<Bitmap>,
          isSavingBatch = values[5] as Boolean,
          appendTargetPdf = values[6] as ScanRecordEntity?,
          latestSavedPdf = values[7] as ScanRecordEntity?,
          totalScanCount = values[8] as Int,
          unresolvedErrorCount = values[9] as Int,
          totalErrorCount = values[10] as Int,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = Ds70UiState(),
      )

  val filteredScans: StateFlow<List<ScanRecordEntity>> =
    combine(repository.allScans, _scansSearchQuery, _scansFormatFilter) { scans, query, fmtFilter ->
        val trimmed = query.trim().lowercase()
        scans.filter { item ->
          val matchesFormat = fmtFilter == null || item.format == fmtFilter.name
          val matchesQuery =
            trimmed.isEmpty() ||
              item.title.lowercase().contains(trimmed) ||
              item.notes.lowercase().contains(trimmed) ||
              item.deviceLabel.lowercase().contains(trimmed)
          matchesFormat && matchesQuery
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  val filteredErrors: StateFlow<List<ErrorLogEntity>> =
    combine(
        repository.allErrors,
        _errorSeverityFilter,
        _errorCategoryFilter,
        _errorSearchQuery,
      ) { errors, severity, category, query ->
        val trimmed = query.trim().lowercase()
        errors.filter { entry ->
          val matchSeverity = severity == null || entry.severity == severity.name
          val matchCategory = category == null || entry.category == category.name
          val matchQuery =
            trimmed.isEmpty() ||
              entry.message.lowercase().contains(trimmed) ||
              entry.technicalDetails.lowercase().contains(trimmed) ||
              entry.category.lowercase().contains(trimmed)
          matchSeverity && matchCategory && matchQuery
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  fun refreshUsbDevices() {
    val devices = usbManager.refreshDevices()
    if (devices.isEmpty()) {
      _snackbarMessages.tryEmit("No USB devices detected on OTG bus")
    } else {
      val epsonCount = devices.count { it.isEpsonVendor }
      _snackbarMessages.tryEmit("Found ${devices.size} USB device(s) ($epsonCount Epson)")
    }
  }

  fun requestUsbPermission(device: UsbDeviceInfo) {
    usbManager.requestPermission(device)
  }

  fun connectUsbDevice(device: UsbDeviceInfo? = null) {
    viewModelScope.launch {
      usbManager
        .connect(device)
        .onSuccess { _snackbarMessages.tryEmit("Connected to Epson DS-70 via USB") }
        .onFailure { err ->
          _snackbarMessages.tryEmit(err.message ?: "USB connection failed — logged")
        }
    }
  }

  fun disconnectUsb() {
    viewModelScope.launch {
      usbManager.disconnect()
      _snackbarMessages.tryEmit("DS-70 USB disconnected")
    }
  }

  fun queryHardwareStatus() {
    viewModelScope.launch {
      usbManager
        .queryStatus()
        .onSuccess { status ->
          val paper =
            when (status.paperLoaded) {
              true -> "Paper Ready"
              false -> "No Paper"
              null -> "Sensor Unknown"
            }
          _snackbarMessages.tryEmit("DS-70 Status: ${status.firmwareVersion} • $paper")
        }
        .onFailure { err ->
          _snackbarMessages.tryEmit(err.message ?: "Status query failed — error logged")
        }
    }
  }

  fun scanPageFromDs70() {
    val settings = uiState.value.settings
    viewModelScope.launch {
      usbManager
        .scanPage(
          dpi = settings.dpi,
          colorMode = settings.colorMode,
          pageSize = settings.pageSize,
          autoEnhance = settings.autoEnhance,
        )
        .onSuccess { bitmap ->
          _batchPages.value = _batchPages.value + bitmap
          _snackbarMessages.tryEmit("Scanned page #${_batchPages.value.size} from DS-70")
        }
        .onFailure { err ->
          _snackbarMessages.tryEmit(err.message ?: "Scan failed — see Error Log")
        }
    }
  }

  fun rotateBatchPage(index: Int) {
    val current = _batchPages.value.toMutableList()
    if (index !in current.indices) return
    val rotated = exporter.rotateBitmap90(current[index])
    current[index] = rotated
    _batchPages.value = current
  }

  fun moveBatchPage(fromIndex: Int, toIndex: Int) {
    val current = _batchPages.value.toMutableList()
    if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
    val item = current.removeAt(fromIndex)
    current.add(toIndex, item)
    _batchPages.value = current
  }

  fun removeBatchPage(index: Int) {
    val current = _batchPages.value.toMutableList()
    if (index !in current.indices) return
    current.removeAt(index)
    _batchPages.value = current
  }

  fun clearBatchPages() {
    _batchPages.value = emptyList()
  }

  fun startAddingPagesToPdf(record: ScanRecordEntity) {
    if (record.format != ScanOutputFormat.PDF.name) return
    _appendTargetPdf.value = record
    viewModelScope.launch {
      repository.updateSettings { it.copy(outputFormat = ScanOutputFormat.PDF) }
    }
    _snackbarMessages.tryEmit("Scan pages to add to '${record.title}' (${record.pageCount} pg)")
  }

  fun cancelAppendTargetPdf() {
    _appendTargetPdf.value = null
  }

  fun saveBatchAsDocument(title: String) {
    saveBatchInternal(title = title, explicitTargetUri = null)
  }

  fun saveBatchAsDocumentToUri(title: String, targetUri: Uri) {
    saveBatchInternal(title = title, explicitTargetUri = targetUri)
  }

  private fun saveBatchInternal(title: String, explicitTargetUri: Uri?) {
    val pages = _batchPages.value
    if (pages.isEmpty() || _isSavingBatch.value) return
    val currentState = uiState.value
    val targetPdf = _appendTargetPdf.value
    val deviceLabel =
      when (val st = currentState.usbState) {
        is UsbConnectionState.Connected -> st.device.productName
        else -> "Epson WorkForce DS-70"
      }

    viewModelScope.launch {
      _isSavingBatch.value = true
      val saveResult =
        if (targetPdf != null) {
          repository.appendPagesToSavedPdf(
            existingRecord = targetPdf,
            newPages = pages,
            pageSize = currentState.settings.pageSize,
          )
        } else {
          repository.saveScannedDocument(
            pages = pages,
            title = title,
            deviceLabel = deviceLabel,
            currentSettings = currentState.settings,
          )
        }

      saveResult
        .onSuccess { record ->
          _batchPages.value = emptyList()
          _appendTargetPdf.value = null

          if (explicitTargetUri != null) {
            val copyResult = exporter.copyFileToUri(record.filePath, explicitTargetUri)
            copyResult
              .onSuccess {
                _snackbarMessages.tryEmit(
                  if (targetPdf != null) {
                    "Updated '${record.title}' (${record.pageCount} pg) & saved to chosen location"
                  } else {
                    "Saved ${record.format} to chosen location: ${record.title} (${record.pageCount} pg)"
                  }
                )
              }
              .onFailure {
                _snackbarMessages.tryEmit(
                  "Saved in App Library, but failed writing to chosen location — error logged"
                )
              }
          } else {
            val customFolderUri = currentState.settings.customSaveFolderUri
            val customFolderLabel = currentState.settings.customSaveFolderLabel
            if (customFolderUri.isNotBlank()) {
              val destName = File(record.filePath).name
              exporter
                .copyFileToTreeFolder(
                  sourcePath = record.filePath,
                  treeUriString = customFolderUri,
                  fileName = destName,
                  mimeType = record.mimeType,
                )
                .onSuccess {
                  _snackbarMessages.tryEmit(
                    if (targetPdf != null) {
                      "Updated '${record.title}' (${record.pageCount} pg) in $customFolderLabel"
                    } else {
                      "Saved ${record.format} (${record.pageCount} pg) to $customFolderLabel"
                    }
                  )
                }
                .onFailure {
                  _snackbarMessages.tryEmit(
                    "Saved in App Library, but failed copying to '$customFolderLabel' — error logged"
                  )
                }
            } else {
              _snackbarMessages.tryEmit(
                if (targetPdf != null) {
                  "Added ${pages.size} page(s) to '${record.title}' (now ${record.pageCount} pages)"
                } else {
                  "Saved ${record.format}: ${record.title} (${record.pageCount} pg)"
                }
              )
            }
          }
        }
        .onFailure { err ->
          _snackbarMessages.tryEmit(
            err.message
              ?: if (targetPdf != null) {
                "Failed to append pages to PDF — error logged"
              } else {
                "Failed to save scan — error logged"
              }
          )
        }
      _isSavingBatch.value = false
    }
  }

  fun setCustomSaveFolder(context: Context, treeUri: Uri) {
    runCatching {
      context.contentResolver.takePersistableUriPermission(
        treeUri,
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
      )
    }.onFailure { err ->
      repository.errorLogger.logWarning(
        category = ErrorCategory.STORAGE_IO,
        message = "Could not persist folder permission across restarts",
        sourceDetail = err.message ?: treeUri.toString(),
      )
    }
    val label = exporter.resolveTreeFolderLabel(treeUri)
    viewModelScope.launch {
      repository.updateSettings {
        it.copy(
          customSaveFolderUri = treeUri.toString(),
          customSaveFolderLabel = label,
        )
      }
      _snackbarMessages.tryEmit("Default save folder set to '$label'")
    }
  }

  fun clearCustomSaveFolder() {
    viewModelScope.launch {
      repository.updateSettings {
        it.copy(customSaveFolderUri = "", customSaveFolderLabel = "")
      }
      _snackbarMessages.tryEmit("Save location reset to App Library only")
    }
  }

  fun updateDpi(dpi: ScanDpi) {
    viewModelScope.launch { repository.updateSettings { it.copy(dpi = dpi) } }
  }

  fun updateColorMode(mode: ScanColorMode) {
    viewModelScope.launch { repository.updateSettings { it.copy(colorMode = mode) } }
  }

  fun updatePageSize(size: ScanPageSize) {
    viewModelScope.launch { repository.updateSettings { it.copy(pageSize = size) } }
  }

  fun updateOutputFormat(format: ScanOutputFormat) {
    viewModelScope.launch { repository.updateSettings { it.copy(outputFormat = format) } }
  }

  fun updateAutoEnhance(enabled: Boolean) {
    viewModelScope.launch { repository.updateSettings { it.copy(autoEnhance = enabled) } }
  }

  fun updateAutoConnect(enabled: Boolean) {
    viewModelScope.launch { repository.updateSettings { it.copy(autoConnectOnAttach = enabled) } }
  }

  fun setScansSearchQuery(query: String) {
    _scansSearchQuery.value = query
  }

  fun setScansFormatFilter(format: ScanOutputFormat?) {
    _scansFormatFilter.value = format
  }

  fun updateScanMetadata(id: Long, title: String, notes: String) {
    viewModelScope.launch {
      repository.updateScanMetadata(id, title, notes)
      _appendTargetPdf.value?.let { currentTarget ->
        if (currentTarget.id == id) {
          _appendTargetPdf.value =
            currentTarget.copy(title = title.trim(), notes = notes.trim())
        }
      }
      _snackbarMessages.tryEmit("Scan details updated")
    }
  }

  fun deleteScan(record: ScanRecordEntity) {
    viewModelScope.launch {
      if (_appendTargetPdf.value?.id == record.id) {
        _appendTargetPdf.value = null
      }
      repository.deleteScan(record)
      _snackbarMessages.tryEmit("Deleted '${record.title}'")
    }
  }

  fun clearAllScans() {
    val current = filteredScans.value
    viewModelScope.launch {
      _appendTargetPdf.value = null
      repository.clearAllScans(current)
      _snackbarMessages.tryEmit("Cleared saved scan documents")
    }
  }

  fun exportScanToUri(record: ScanRecordEntity, uri: Uri) {
    viewModelScope.launch {
      exporter
        .copyFileToUri(record.filePath, uri)
        .onSuccess { _snackbarMessages.tryEmit("Exported '${record.title}'") }
        .onFailure { _snackbarMessages.tryEmit("Export failed — error logged") }
    }
  }

  fun buildShareIntent(record: ScanRecordEntity): Result<Intent> =
    exporter.createShareIntent(record.filePath, record.mimeType, record.title)

  fun setErrorSeverityFilter(severity: ErrorSeverity?) {
    _errorSeverityFilter.value = severity
  }

  fun setErrorCategoryFilter(category: ErrorCategory?) {
    _errorCategoryFilter.value = category
  }

  fun setErrorSearchQuery(query: String) {
    _errorSearchQuery.value = query
  }

  fun setErrorResolved(id: Long, resolved: Boolean) {
    viewModelScope.launch { repository.setErrorResolved(id, resolved) }
  }

  fun resolveAllErrors() {
    viewModelScope.launch {
      repository.resolveAllErrors()
      _snackbarMessages.tryEmit("All errors marked resolved")
    }
  }

  fun deleteError(id: Long) {
    viewModelScope.launch { repository.deleteError(id) }
  }

  fun clearAllErrors() {
    viewModelScope.launch {
      repository.clearAllErrors()
      _snackbarMessages.tryEmit("Error log cleared")
    }
  }

  fun exportErrorsToUri(context: Context, uri: Uri) {
    viewModelScope.launch {
      val errors = filteredErrors.value
      val csv = repository.buildErrorsCsv(errors)
      withContext(Dispatchers.IO) {
        try {
          context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(csv.toByteArray(Charsets.UTF_8))
            stream.flush()
          } ?: throw IllegalStateException("ContentResolver returned null OutputStream")
          _snackbarMessages.tryEmit("Exported ${errors.size} error log entries")
        } catch (t: Throwable) {
          repository.errorLogger.logError(
            category = ErrorCategory.STORAGE_IO,
            message = "Failed to export error CSV: ${t.message ?: t::class.simpleName}",
            throwable = t,
            sourceDetail = "uri=$uri",
          )
          _snackbarMessages.tryEmit("Error log export failed")
        }
      }
    }
  }

  fun runUsbDiagnostics() {
    val summary = usbManager.runUsbHostDiagnostics()
    _snackbarMessages.tryEmit("USB check complete — $summary")
  }

  fun onUsbDeviceAttachedFromIntent() {
    val devices = usbManager.refreshDevices()
    if (uiState.value.settings.autoConnectOnAttach) {
      val ds70 = devices.firstOrNull { it.isEpsonVendor }
      if (ds70 != null) {
        connectUsbDevice(ds70)
      }
    }
  }

  class Factory(
    private val repository: ScannerRepository,
    private val usbManager: EpsonDs70UsbManager,
    private val exporter: ScanDocumentExporter,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return Ds70ViewModel(repository, usbManager, exporter) as T
    }
  }
}
