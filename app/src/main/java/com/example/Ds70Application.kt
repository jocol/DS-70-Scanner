package com.example

import android.app.Application
import com.example.data.local.Ds70Database
import com.example.data.local.ScannerSettingsStore
import com.example.data.logging.ErrorLogger
import com.example.data.repository.ScannerRepository
import com.example.usb.EpsonDs70UsbManager
import com.example.usb.ScanDocumentExporter

class Ds70Application : Application() {

  lateinit var database: Ds70Database
    private set

  lateinit var errorLogger: ErrorLogger
    private set

  lateinit var usbManager: EpsonDs70UsbManager
    private set

  lateinit var exporter: ScanDocumentExporter
    private set

  lateinit var repository: ScannerRepository
    private set

  override fun onCreate() {
    super.onCreate()
    database = Ds70Database.getInstance(this)
    errorLogger = ErrorLogger(database.errorLogDao())
    errorLogger.installUncaughtExceptionHandler()
    usbManager = EpsonDs70UsbManager(this, errorLogger)
    exporter = ScanDocumentExporter(this, errorLogger)
    val settingsStore = ScannerSettingsStore(this)
    repository =
      ScannerRepository(
        scanRecordDao = database.scanRecordDao(),
        errorLogDao = database.errorLogDao(),
        settingsStore = settingsStore,
        exporter = exporter,
        errorLogger = errorLogger,
      )
  }
}
