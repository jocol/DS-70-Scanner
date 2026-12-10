package com.example.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import com.example.data.local.ErrorCategory
import com.example.data.logging.ErrorLogger
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class EpsonDs70UsbManager(
  private val context: Context,
  private val errorLogger: ErrorLogger,
) {
  private val usbManager: UsbManager? =
    context.getSystemService(Context.USB_SERVICE) as? UsbManager

  private val ioMutex = Mutex()

  private val _isUsbHostSupported =
    MutableStateFlow(context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST))
  val isUsbHostSupported: StateFlow<Boolean> = _isUsbHostSupported.asStateFlow()

  private val _detectedDevices = MutableStateFlow<List<UsbDeviceInfo>>(emptyList())
  val detectedDevices: StateFlow<List<UsbDeviceInfo>> = _detectedDevices.asStateFlow()

  private val _connectionState =
    MutableStateFlow<UsbConnectionState>(UsbConnectionState.Disconnected)
  val connectionState: StateFlow<UsbConnectionState> = _connectionState.asStateFlow()

  private var activeConnection: UsbDeviceConnection? = null
  private var activeInterface: UsbInterface? = null
  private var bulkInEndpoint: UsbEndpoint? = null
  private var bulkOutEndpoint: UsbEndpoint? = null
  private var connectedDeviceInfo: UsbDeviceInfo? = null
  private var isReceiverRegistered = false

  private val usbReceiver =
    object : BroadcastReceiver() {
      override fun onReceive(ctx: Context?, intent: Intent?) {
        when (intent?.action) {
          ACTION_USB_PERMISSION -> {
            val device = extractUsbDevice(intent)
            val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            refreshDevices()
            if (granted && device != null) {
              val info = buildDeviceInfo(device)
              _connectionState.value = UsbConnectionState.Connecting(info)
            } else {
              val deviceLabel =
                device?.let {
                  EpsonUsbIds.modelLabel(it.vendorId, it.productId, it.productName)
                } ?: "Unknown USB device"
              val msg = "USB Host permission denied for $deviceLabel"
              errorLogger.logWarning(
                category = ErrorCategory.USB_PERMISSION,
                message = msg,
                sourceDetail =
                  device?.let {
                    "VID=${EpsonUsbIds.formatHexId(it.vendorId)}, PID=${EpsonUsbIds.formatHexId(it.productId)}, path=${it.deviceName}"
                  } ?: "No device extra in permission intent",
              )
              _connectionState.value = UsbConnectionState.Error(msg)
            }
          }
          UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
            val device = extractUsbDevice(intent)
            refreshDevices()
            if (device != null && device.vendorId != EpsonUsbIds.VENDOR_ID_EPSON) {
              errorLogger.logWarning(
                category = ErrorCategory.USB_HOST,
                message =
                  "Non-Epson USB device attached (${EpsonUsbIds.formatHexId(device.vendorId)}:${EpsonUsbIds.formatHexId(device.productId)})",
                sourceDetail = "product=${device.productName ?: "Unknown"}",
              )
            }
          }
          UsbManager.ACTION_USB_DEVICE_DETACHED -> {
            val detached = extractUsbDevice(intent)
            val current = connectedDeviceInfo
            if (detached != null && current != null && detached.deviceName == current.deviceName) {
              errorLogger.logError(
                category = ErrorCategory.USB_HOST,
                message = "Epson DS-70 USB cable disconnected unexpectedly",
                sourceDetail = "device=${current.productName}, vidPid=${current.vidPidLabel}",
              )
              closeActiveHandle()
              _connectionState.value =
                UsbConnectionState.Error("USB scanner disconnected", current)
            }
            refreshDevices()
          }
        }
      }
    }

  fun register() {
    if (isReceiverRegistered) return
    val filter =
      IntentFilter().apply {
        addAction(ACTION_USB_PERMISSION)
        addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
        addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
      }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      context.registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
    } else {
      @Suppress("UnspecifiedRegisterReceiverFlag")
      context.registerReceiver(usbReceiver, filter)
    }
    isReceiverRegistered = true
    refreshDevices()
  }

  fun unregister() {
    if (isReceiverRegistered) {
      runCatching { context.unregisterReceiver(usbReceiver) }
      isReceiverRegistered = false
    }
    closeActiveHandle()
  }

  fun refreshDevices(): List<UsbDeviceInfo> {
    val hostSupported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
    _isUsbHostSupported.value = hostSupported
    val manager = usbManager
    if (!hostSupported || manager == null) {
      _detectedDevices.value = emptyList()
      return emptyList()
    }

    val list =
      manager.deviceList.values
        .map { buildDeviceInfo(it) }
        .sortedWith(
          compareByDescending<UsbDeviceInfo> { it.isDs70Model }
            .thenByDescending { it.isEpsonVendor }
            .thenBy { it.deviceName }
        )
    _detectedDevices.value = list
    return list
  }

  fun requestPermission(deviceInfo: UsbDeviceInfo) {
    val manager = usbManager
    val usbDevice = deviceInfo.usbDevice
    if (manager == null || usbDevice == null) {
      val msg = "USB Manager unavailable or device handle missing"
      errorLogger.logError(
        category = ErrorCategory.USB_HOST,
        message = msg,
        sourceDetail = "device=${deviceInfo.deviceName}",
      )
      _connectionState.value = UsbConnectionState.Error(msg, deviceInfo)
      return
    }

    _connectionState.value = UsbConnectionState.AwaitingPermission(deviceInfo)
    val intent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
    val flags =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
      } else {
        PendingIntent.FLAG_UPDATE_CURRENT
      }
    val pendingIntent = PendingIntent.getBroadcast(context, 0, intent, flags)
    manager.requestPermission(usbDevice, pendingIntent)
  }

  suspend fun connect(targetDevice: UsbDeviceInfo? = null): Result<Ds70HardwareStatus?> =
    withContext(Dispatchers.IO) {
      ioMutex.withLock { connectLocked(targetDevice) }
    }

  private fun connectLocked(targetDevice: UsbDeviceInfo? = null): Result<Ds70HardwareStatus?> {
    val devices = refreshDevices()
    if (!_isUsbHostSupported.value || usbManager == null) {
      val msg = "Android USB Host (OTG) is not supported on this device"
      errorLogger.logError(
        category = ErrorCategory.USB_HOST,
        message = msg,
        sourceDetail = "PackageManager.FEATURE_USB_HOST=false",
      )
      _connectionState.value = UsbConnectionState.Error(msg)
      return Result.failure(IllegalStateException(msg))
    }

    val chosen = targetDevice ?: devices.firstOrNull()
    if (chosen == null || chosen.usbDevice == null) {
      val msg = "No Epson DS-70 USB scanner detected. Connect DS-70 via USB OTG cable."
      errorLogger.logWarning(
        category = ErrorCategory.USB_HOST,
        message = msg,
        sourceDetail = "usbManager.deviceList size=0",
      )
      _connectionState.value = UsbConnectionState.Error(msg)
      return Result.failure(IllegalStateException(msg))
    }

    if (!chosen.isEpsonVendor) {
      errorLogger.logWarning(
        category = ErrorCategory.USB_HOST,
        message = "Selected USB device is not an Epson scanner (${chosen.vidPidLabel})",
        sourceDetail = "Expected VID=0x04B8 (Epson), got ${chosen.vidPidLabel}",
      )
    }

    val usbDevice = chosen.usbDevice
    if (!usbManager.hasPermission(usbDevice)) {
      requestPermission(chosen)
      return Result.failure(SecurityException("Awaiting USB Host permission"))
    }

    _connectionState.value = UsbConnectionState.Connecting(chosen)
    closeActiveHandle()

    val endpointPair = findBulkInterfaceAndEndpoints(usbDevice)
    if (endpointPair == null) {
      val msg = "USB device ${chosen.vidPidLabel} has no Bulk IN/OUT scanner endpoints"
      errorLogger.logError(
        category = ErrorCategory.USB_HOST,
        message = msg,
        sourceDetail = "interfaces=${usbDevice.interfaceCount}, summary=${chosen.endpointSummary}",
      )
      _connectionState.value = UsbConnectionState.Error(msg, chosen)
      return Result.failure(IllegalStateException(msg))
    }

    val connection = usbManager.openDevice(usbDevice)
    if (connection == null) {
      val msg = "UsbManager.openDevice() failed for ${chosen.productName}"
      errorLogger.logError(
        category = ErrorCategory.USB_HOST,
        message = msg,
        sourceDetail = "vidPid=${chosen.vidPidLabel}, path=${chosen.deviceName}",
      )
      _connectionState.value = UsbConnectionState.Error(msg, chosen)
      return Result.failure(IllegalStateException(msg))
    }

    val (usbIntf, inEp, outEp) = endpointPair
    if (!connection.claimInterface(usbIntf, true)) {
      connection.close()
      val msg = "Failed to claim USB scanner interface #${usbIntf.id}"
      errorLogger.logError(
        category = ErrorCategory.USB_HOST,
        message = msg,
        sourceDetail =
          "class=${usbIntf.interfaceClass}, subclass=${usbIntf.interfaceSubclass}, vidPid=${chosen.vidPidLabel}",
      )
      _connectionState.value = UsbConnectionState.Error(msg, chosen)
      return Result.failure(IllegalStateException(msg))
    }

    activeConnection = connection
    activeInterface = usbIntf
    bulkInEndpoint = inEp
    bulkOutEndpoint = outEp
    connectedDeviceInfo = chosen

    return try {
      // Step 1: Verify ESC/I-2 mode (probe STAT first so already-active sessions avoid FS X framing desync)
      val initialStatus = enterEscI2ModeLocked(connection, inEp, outEp)
      // Step 2: Query feeder status via STAT (with NAK recovery)
      val status = initialStatus ?: probeHardwareStatusLocked(connection, inEp, outEp)
      _connectionState.value = UsbConnectionState.Connected(chosen, status)
      Result.success(status)
    } catch (err: EscI2Exception) {
      errorLogger.logError(
        category = err.category,
        message = err.message,
        throwable = err,
        sourceDetail = "${err.technicalDetails}; device=${chosen.vidPidLabel}",
      )
      closeActiveHandle()
      _connectionState.value = UsbConnectionState.Error(err.message, chosen)
      Result.failure(err)
    } catch (t: Throwable) {
      val msg = "USB handshake failed: ${t.message ?: t::class.simpleName}"
      errorLogger.logError(
        category = ErrorCategory.ESCI2_PROTOCOL,
        message = msg,
        throwable = t,
        sourceDetail = "device=${chosen.vidPidLabel}",
      )
      closeActiveHandle()
      _connectionState.value = UsbConnectionState.Error(msg, chosen)
      Result.failure(t)
    }
  }

  suspend fun queryStatus(): Result<Ds70HardwareStatus> =
    withContext(Dispatchers.IO) {
      ioMutex.withLock {
        val conn = activeConnection
        val inEp = bulkInEndpoint
        val outEp = bulkOutEndpoint
        val device = connectedDeviceInfo
        if (conn == null || inEp == null || outEp == null || device == null) {
          val msg = "Cannot query DS-70 status: USB scanner is not connected"
          errorLogger.logWarning(category = ErrorCategory.USB_HOST, message = msg)
          return@withContext Result.failure(IllegalStateException(msg))
        }

        return@withContext try {
          val status = probeHardwareStatusLocked(conn, inEp, outEp)
          _connectionState.value = UsbConnectionState.Connected(device, status)
          if (status.paperJam) {
            errorLogger.logError(
              category = ErrorCategory.ESCI2_PROTOCOL,
              message = "DS-70 reported a paper jam",
              sourceDetail = "raw=${status.rawStatusHex}",
            )
          } else if (status.coverOpen) {
            errorLogger.logWarning(
              category = ErrorCategory.ESCI2_PROTOCOL,
              message = "DS-70 scanner cover is open",
              sourceDetail = "raw=${status.rawStatusHex}",
            )
          }
          Result.success(status)
        } catch (err: EscI2Exception) {
          errorLogger.logError(
            category = err.category,
            message = err.message,
            throwable = err,
            sourceDetail = err.technicalDetails,
          )
          Result.failure(err)
        }
      }
    }

  suspend fun scanPage(
    dpi: ScanDpi,
    colorMode: ScanColorMode,
    pageSize: ScanPageSize,
    autoEnhance: Boolean,
  ): Result<Bitmap> =
    withContext(Dispatchers.IO) {
      ioMutex.withLock {
        val conn = activeConnection
        val inEp = bulkInEndpoint
        val outEp = bulkOutEndpoint
        val device = connectedDeviceInfo
        if (conn == null || inEp == null || outEp == null || device == null) {
          val msg = "Scan aborted: Epson DS-70 is not connected via USB"
          errorLogger.logError(category = ErrorCategory.USB_HOST, message = msg)
          return@withContext Result.failure(IllegalStateException(msg))
        }

        return@withContext try {
          _connectionState.value =
            UsbConnectionState.Scanning(device, "Checking sheet sensor...", 0L)
          val status = probeHardwareStatusLocked(conn, inEp, outEp)
          if (status.coverOpen) {
            throw EscI2Exception(
              category = ErrorCategory.ESCI2_PROTOCOL,
              message = "Cannot scan: DS-70 upper cover is open",
              technicalDetails = "raw=${status.rawStatusHex}",
            )
          }
          if (status.paperJam) {
            throw EscI2Exception(
              category = ErrorCategory.ESCI2_PROTOCOL,
              message = "Cannot scan: Paper jam detected in DS-70 feeder",
              technicalDetails = "raw=${status.rawStatusHex}",
            )
          }
          if (status.paperLoaded == false) {
            throw EscI2Exception(
              category = ErrorCategory.ESCI2_PROTOCOL,
              message = "No document loaded in DS-70 paper feed slot",
              technicalDetails = "Insert sheet face-up and retry; raw=${status.rawStatusHex}",
            )
          }

          _connectionState.value =
            UsbConnectionState.Scanning(device, "Sending ${dpi.shortLabel} parameters...", 0L)
          sendParametersWithFallback(conn, outEp, inEp, dpi, colorMode, pageSize)

          _connectionState.value =
            UsbConnectionState.Scanning(device, "Feeding & reading page...", 0L)
          val trdtReply = sendAndReadReply(conn, outEp, inEp, EscI2Protocol.CMD_TRDT)
          EscI2Protocol.checkReplyErrors(trdtReply, EscI2Protocol.CMD_TRDT)

          val imageStream = ByteArrayOutputStream()
          var totalBytes = 0L
          var chunkCount = 0
          var emptyIdleCount = 0
          var pageWidthPx: Int? = null
          var pageHeightPx: Int? = null

          while (chunkCount < MAX_SCAN_CHUNKS) {
            val imgReply =
              sendAndReadReply(
                conn,
                outEp,
                inEp,
                EscI2Protocol.CMD_IMG,
                readTimeoutMs = SCAN_READ_TIMEOUT_MS,
              )
            EscI2Protocol.checkReplyErrors(imgReply, EscI2Protocol.CMD_IMG)

            val statusText =
              if (imgReply.command == EscI2Protocol.CMD_TOKEN) {
                imgReply.asciiPayload
              } else {
                imgReply.headerTokens
              }
            val upperTokens = statusText.uppercase(java.util.Locale.US)
            EscI2Protocol.parsePageStartDimensions(statusText)?.let { (w, h) ->
              pageWidthPx = w
              pageHeightPx = h
            }

            if (imgReply.command != EscI2Protocol.CMD_TOKEN && imgReply.payload.isNotEmpty()) {
              imageStream.write(imgReply.payload)
              totalBytes += imgReply.payload.size
              emptyIdleCount = 0
              _connectionState.value =
                UsbConnectionState.Scanning(device, "Receiving scan stream...", totalBytes)
            } else if (upperTokens.isEmpty()) {
              emptyIdleCount++
            }

            if (upperTokens.contains("#PEN") ||
              upperTokens.contains("#EOF") ||
              upperTokens.contains("#EOI") ||
              imgReply.command == EscI2Protocol.CMD_FIN ||
              emptyIdleCount >= MAX_EMPTY_IMG_REPLIES
            ) {
              break
            }
            chunkCount++
          }

          runCatching { sendAndReadReply(conn, outEp, inEp, EscI2Protocol.CMD_FIN) }

          val bitmap =
            EscI2Protocol.decodeScanBytesToBitmap(
              imageBytes = imageStream.toByteArray(),
              dpi = dpi,
              colorMode = colorMode,
              pageSize = pageSize,
              autoEnhance = autoEnhance,
              overrideWidthPx = pageWidthPx,
              overrideHeightPx = pageHeightPx,
            )

          _connectionState.value =
            UsbConnectionState.Scanning(device, "Reconnecting DS-70 USB...", totalBytes)
          delay(PRE_CLOSE_SETTLE_DELAY_MS)
          closeActiveHandle()
          _connectionState.value = UsbConnectionState.Disconnected
          delay(POST_SCAN_RECONNECT_DELAY_MS)
          val refreshed =
            refreshDevices().firstOrNull {
              it.deviceName == device.deviceName || it.isDs70Model || it.isEpsonVendor
            } ?: device
          val reconnectResult = connectLocked(refreshed)
          if (reconnectResult.isFailure) {
            delay(POST_SCAN_RECONNECT_DELAY_MS)
            connectLocked(refreshed)
          }

          Result.success(bitmap)
        } catch (err: EscI2Exception) {
          runCatching { sendAndReadReply(conn, outEp, inEp, EscI2Protocol.CMD_CAN) }
          runCatching { sendAndReadReply(conn, outEp, inEp, EscI2Protocol.CMD_FIN) }
          errorLogger.logError(
            category = err.category,
            message = err.message,
            throwable = err,
            sourceDetail = "${err.technicalDetails}; dpi=${dpi.dpi}, color=${colorMode.name}",
          )
          val updatedStatus =
            runCatching { probeHardwareStatusLocked(conn, inEp, outEp) }.getOrNull()
              ?: if (err.message.contains("No paper", ignoreCase = true) ||
                err.technicalDetails.contains("PE", ignoreCase = false)
              ) {
                Ds70HardwareStatus(paperLoaded = false)
              } else {
                null
              }
          _connectionState.value = UsbConnectionState.Connected(device, updatedStatus)
          Result.failure(err)
        } catch (t: Throwable) {
          runCatching { sendAndReadReply(conn, outEp, inEp, EscI2Protocol.CMD_CAN) }
          runCatching { sendAndReadReply(conn, outEp, inEp, EscI2Protocol.CMD_FIN) }
          val msg = "Unexpected scan failure: ${t.message ?: t::class.simpleName}"
          errorLogger.logError(
            category = ErrorCategory.ESCI2_PROTOCOL,
            message = msg,
            throwable = t,
          )
          _connectionState.value = UsbConnectionState.Connected(device, null)
          Result.failure(t)
        }
      }
    }

  suspend fun disconnect() {
    ioMutex.withLock {
      closeActiveHandle()
      _connectionState.value = UsbConnectionState.Disconnected
    }
  }

  fun runUsbHostDiagnostics(): String {
    val devices = refreshDevices()
    val hostSupported = _isUsbHostSupported.value
    val managerAvailable = usbManager != null
    val summary =
      buildString {
        append("USB Host Feature=").append(hostSupported)
        append(", UsbManager=").append(if (managerAvailable) "Ready" else "Unavailable")
        append(", AttachedDevices=").append(devices.size)
        if (devices.isNotEmpty()) {
          append(" [")
          append(
            devices.joinToString("; ") {
              "${it.productName} (${it.vidPidLabel}, perm=${it.hasPermission}, eps=${it.endpointSummary})"
            }
          )
          append("]")
        }
      }

    if (!hostSupported || !managerAvailable) {
      errorLogger.logError(
        category = ErrorCategory.USB_HOST,
        message = "USB Host diagnostic check failed: hardware host mode unavailable",
        sourceDetail = summary,
      )
    } else if (devices.none { it.isEpsonVendor }) {
      errorLogger.logWarning(
        category = ErrorCategory.USB_HOST,
        message = "USB Host diagnostic check: no Epson DS-70 scanner detected on USB bus",
        sourceDetail = summary,
      )
    } else {
      val epson = devices.first { it.isEpsonVendor }
      if (!epson.hasPermission) {
        errorLogger.logWarning(
          category = ErrorCategory.USB_PERMISSION,
          message = "Epson scanner detected (${epson.vidPidLabel}) without USB Host permission",
          sourceDetail = summary,
        )
      }
    }
    return summary
  }

  private fun enterEscI2ModeLocked(
    connection: UsbDeviceConnection,
    inEp: UsbEndpoint,
    outEp: UsbEndpoint,
  ): Ds70HardwareStatus? {
    // First probe with a valid 12-byte STAT command: if DS-70 is already in ESC/I-2 mode
    // (e.g., after scanning a page and reconnecting USB), sending 2-byte FS X (0x1C 0x58)
    // can desynchronize the 12-byte ESC/I-2 header parser and cause NAK on the next command.
    val alreadyActive =
      runCatching {
        val reply =
          sendAndReadReply(
            connection = connection,
            outEp = outEp,
            inEp = inEp,
            command = EscI2Protocol.CMD_STAT,
            readTimeoutMs = FSX_REPLY_TIMEOUT_MS,
          )
        if (reply.command == EscI2Protocol.CMD_INVD || reply.command == EscI2Protocol.CMD_UNKN) {
          null
        } else {
          EscI2Protocol.parseHardwareStatus(reply)
        }
      }.getOrNull()
    if (alreadyActive != null) {
      return alreadyActive
    }

    drainBulkInLocked(connection, inEp, DRAIN_TIMEOUT_MS)

    val fsx = EscI2Protocol.ENTER_ESCI2_COMMAND
    val sent = connection.bulkTransfer(outEp, fsx, fsx.size, COMMAND_TIMEOUT_MS)
    if (sent < 0) {
      throw EscI2Exception(
        category = ErrorCategory.USB_HOST,
        message = "USB bulk write failed during FS X mode initialization (result=$sent)",
        technicalDetails = "outEp=0x${outEp.address.toString(16)}",
      )
    }

    val rxBuf = ByteArray(inEp.maxPacketSize.coerceAtLeast(64))
    val read = connection.bulkTransfer(inEp, rxBuf, rxBuf.size, FSX_REPLY_TIMEOUT_MS)
    if (read > 0 && rxBuf[0] == EscI2Protocol.BYTE_NAK) {
      // Allow ESC/I-2 parser to settle and drain any residual response bytes
      Thread.sleep(NAK_SETTLE_DELAY_MS)
      drainBulkInLocked(connection, inEp, DRAIN_TIMEOUT_MS)
    }
    return null
  }

  private fun probeHardwareStatusLocked(
    connection: UsbDeviceConnection,
    inEp: UsbEndpoint,
    outEp: UsbEndpoint,
  ): Ds70HardwareStatus {
    var lastError: EscI2Exception? = null
    for (attempt in 1..STATUS_RETRY_ATTEMPTS) {
      try {
        val statReply =
          sendAndReadReply(connection, outEp, inEp, EscI2Protocol.CMD_STAT)
        return EscI2Protocol.parseHardwareStatus(statReply)
      } catch (err: EscI2Exception) {
        lastError = err
        val isUnkn = err.message.contains("UNKN", ignoreCase = true)
        val isNak = err.message.contains("NAK", ignoreCase = true)
        if (isUnkn) {
          val infoReply = sendAndReadReply(connection, outEp, inEp, EscI2Protocol.CMD_INFO)
          return EscI2Protocol.parseHardwareStatus(infoReply)
        }
        if (!isNak || attempt == STATUS_RETRY_ATTEMPTS) {
          throw err
        }
        Thread.sleep(NAK_SETTLE_DELAY_MS)
        drainBulkInLocked(connection, inEp, DRAIN_TIMEOUT_MS)
        if (attempt == STATUS_RETRY_ATTEMPTS - 1) {
          runCatching {
            connection.bulkTransfer(
              outEp,
              EscI2Protocol.ENTER_ESCI2_COMMAND,
              EscI2Protocol.ENTER_ESCI2_COMMAND.size,
              COMMAND_TIMEOUT_MS,
            )
            val rx = ByteArray(inEp.maxPacketSize.coerceAtLeast(64))
            connection.bulkTransfer(inEp, rx, rx.size, FSX_REPLY_TIMEOUT_MS)
            drainBulkInLocked(connection, inEp, DRAIN_TIMEOUT_MS)
          }
        }
      }
    }
    throw lastError
      ?: EscI2Exception(
        category = ErrorCategory.ESCI2_PROTOCOL,
        message = "Failed to query DS-70 feeder status",
      )
  }

  private fun drainBulkInLocked(
    connection: UsbDeviceConnection,
    inEp: UsbEndpoint,
    timeoutMs: Int,
  ) {
    val drain = ByteArray(inEp.maxPacketSize.coerceAtLeast(64))
    repeat(2) {
      val n = connection.bulkTransfer(inEp, drain, drain.size, timeoutMs)
      if (n <= 0) return
    }
  }

  private fun sendParametersWithFallback(
    connection: UsbDeviceConnection,
    outEp: UsbEndpoint,
    inEp: UsbEndpoint,
    dpi: ScanDpi,
    colorMode: ScanColorMode,
    pageSize: ScanPageSize,
  ) {
    val jpegPayload =
      EscI2Protocol.buildParametersPayload(dpi, colorMode, pageSize, preferRaw = false)
    try {
      val reply =
        sendCommandWithPayload(
          connection = connection,
          outEp = outEp,
          inEp = inEp,
          command = EscI2Protocol.CMD_PARA,
          payload = jpegPayload,
        )
      EscI2Protocol.checkReplyErrors(reply, EscI2Protocol.CMD_PARA)
    } catch (primaryErr: EscI2Exception) {
      val msg = primaryErr.message
      val shouldRetryRaw =
        msg.contains("parFAIL", ignoreCase = true) ||
          msg.contains("INVD", ignoreCase = true) ||
          msg.contains("NAK", ignoreCase = true)
      if (!shouldRetryRaw) throw primaryErr

      errorLogger.logWarning(
        category = ErrorCategory.ESCI2_PROTOCOL,
        message = "DS-70 rejected JPEG parameters; retrying with RAW raster mode",
        sourceDetail = primaryErr.technicalDetails,
      )
      val rawPayload =
        EscI2Protocol.buildParametersPayload(dpi, colorMode, pageSize, preferRaw = true)
      val rawReply =
        sendCommandWithPayload(
          connection = connection,
          outEp = outEp,
          inEp = inEp,
          command = EscI2Protocol.CMD_PARA,
          payload = rawPayload,
        )
      EscI2Protocol.checkReplyErrors(rawReply, "PARA_RAW")
    }
  }

  /**
   * Matches sane-backends esci2_cmd():
   * - Builds 12-byte header "%4.4sx%07x" with payload.size.
   * - When payload is non-empty, writes header first WITHOUT an intermediate IN read, then writes
   *   the raw payload bytes, then reads the 64-byte DataHeaderBlock (+ any trailing payload).
   */
  private fun sendCommandWithPayload(
    connection: UsbDeviceConnection,
    outEp: UsbEndpoint,
    inEp: UsbEndpoint,
    command: String,
    payload: ByteArray,
    readTimeoutMs: Int = COMMAND_TIMEOUT_MS,
  ): EscI2Protocol.EscI2Reply {
    val header = EscI2Protocol.buildHeader(command, payload.size)
    val cmdLabel = String(header, Charsets.US_ASCII)
    val hdrSent = connection.bulkTransfer(outEp, header, header.size, COMMAND_TIMEOUT_MS)
    if (hdrSent != header.size) {
      throw EscI2Exception(
        category = ErrorCategory.USB_HOST,
        message = "USB bulk write failed sending header '$cmdLabel' (result=$hdrSent)",
        technicalDetails =
          "outEndpoint=0x${outEp.address.toString(16)}, expected=${header.size}, maxPacket=${outEp.maxPacketSize}",
      )
    }

    if (payload.isNotEmpty()) {
      val bodySent = connection.bulkTransfer(outEp, payload, payload.size, COMMAND_TIMEOUT_MS)
      if (bodySent != payload.size) {
        throw EscI2Exception(
          category = ErrorCategory.USB_HOST,
          message = "USB bulk write failed sending '$cmdLabel' payload (result=$bodySent)",
          technicalDetails =
            "outEndpoint=0x${outEp.address.toString(16)}, payloadSize=${payload.size}, maxPacket=${outEp.maxPacketSize}",
        )
      }
    }

    return readEscI2Reply(connection, inEp, cmdLabel, readTimeoutMs)
  }

  private fun sendAndReadReply(
    connection: UsbDeviceConnection,
    outEp: UsbEndpoint,
    inEp: UsbEndpoint,
    command: String,
    payload: ByteArray = ByteArray(0),
    readTimeoutMs: Int = COMMAND_TIMEOUT_MS,
  ): EscI2Protocol.EscI2Reply {
    return sendCommandWithPayload(connection, outEp, inEp, command, payload, readTimeoutMs)
  }

  private fun readEscI2Reply(
    connection: UsbDeviceConnection,
    inEp: UsbEndpoint,
    sentCommandLabel: String,
    readTimeoutMs: Int,
  ): EscI2Protocol.EscI2Reply {
    val chunkSize = inEp.maxPacketSize.coerceAtLeast(4096)
    val firstBuf = ByteArray(chunkSize)
    val firstRead = connection.bulkTransfer(inEp, firstBuf, firstBuf.size, readTimeoutMs)
    if (firstRead <= 0) {
      throw EscI2Exception(
        category = ErrorCategory.ESCI2_PROTOCOL,
        message = "DS-70 timed out or returned no reply to '$sentCommandLabel' (result=$firstRead)",
        technicalDetails =
          "inEndpoint=0x${inEp.address.toString(16)}, timeoutMs=$readTimeoutMs",
      )
    }

    val header = EscI2Protocol.parseHeader(firstBuf, firstRead, sentCommandLabel)
    if (header.rawHeaderAscii == "<JPEG>") {
      return EscI2Protocol.EscI2Reply(
        command = header.command,
        payload = firstBuf.copyOf(firstRead),
        rawHexPreview = header.rawHexPreview,
      )
    }
    if (header.isInlineTokenBlock) {
      return EscI2Protocol.EscI2Reply(
        command = header.command,
        payload = firstBuf.copyOf(firstRead),
        rawHexPreview = header.rawHexPreview,
        headerTokens = EscI2Protocol.extractHeaderTokens(firstBuf, 0, firstRead),
      )
    }
    if (header.rawHeaderAscii == "<ACK>") {
      return EscI2Protocol.EscI2Reply(
        command = header.command,
        payload = ByteArray(0),
        rawHexPreview = header.rawHexPreview,
      )
    }

    val expectedLen = header.payloadLength
    if (expectedLen == 0) {
      val tokens =
        EscI2Protocol.extractHeaderTokens(
          firstBuf,
          EscI2Protocol.HEADER_SIZE,
          firstRead.coerceAtMost(EscI2Protocol.DATA_HEADER_BLOCK_SIZE),
        )
      return EscI2Protocol.EscI2Reply(
        command = header.command,
        payload = ByteArray(0),
        rawHexPreview = header.rawHexPreview,
        headerTokens = tokens,
      )
    }

    val has64ByteHeaderBlock =
      firstRead >= EscI2Protocol.DATA_HEADER_BLOCK_SIZE &&
        EscI2Protocol.startsWithHeaderTokenBlock(
          firstBuf,
          EscI2Protocol.HEADER_SIZE,
          EscI2Protocol.DATA_HEADER_BLOCK_SIZE,
        ) &&
        (expectedLen != (firstRead - EscI2Protocol.HEADER_SIZE) ||
          header.command == EscI2Protocol.CMD_IMG ||
          header.command == EscI2Protocol.CMD_PARA)

    val payloadStart =
      if (has64ByteHeaderBlock) EscI2Protocol.DATA_HEADER_BLOCK_SIZE else EscI2Protocol.HEADER_SIZE
    val headerTokens =
      if (has64ByteHeaderBlock) {
        EscI2Protocol.extractHeaderTokens(
          firstBuf,
          EscI2Protocol.HEADER_SIZE,
          EscI2Protocol.DATA_HEADER_BLOCK_SIZE,
        )
      } else {
        ""
      }

    val bodyStream = ByteArrayOutputStream(expectedLen)
    val initialBodyBytes = (firstRead - payloadStart).coerceAtLeast(0)
    if (initialBodyBytes > 0) {
      val takeCount = initialBodyBytes.coerceAtMost(expectedLen)
      bodyStream.write(firstBuf, payloadStart, takeCount)
    }

    val nextBuf = ByteArray(chunkSize)
    while (bodyStream.size() < expectedLen) {
      val n = connection.bulkTransfer(inEp, nextBuf, nextBuf.size, readTimeoutMs)
      if (n <= 0) {
        throw EscI2Exception(
          category = ErrorCategory.USB_HOST,
          message =
            "USB read truncated for '${header.command}' (got ${bodyStream.size()}/$expectedLen bytes, code=$n)",
          technicalDetails =
            "sentCmd='$sentCommandLabel', header='${header.rawHeaderAscii}', tokens='$headerTokens'",
        )
      }
      val remaining = expectedLen - bodyStream.size()
      bodyStream.write(nextBuf, 0, n.coerceAtMost(remaining))
    }

    return EscI2Protocol.EscI2Reply(
      command = header.command,
      payload = bodyStream.toByteArray(),
      rawHexPreview = header.rawHexPreview,
      headerTokens = headerTokens,
    )
  }

  private fun closeActiveHandle() {
    val conn = activeConnection
    val intf = activeInterface
    if (conn != null) {
      if (intf != null) {
        runCatching { conn.releaseInterface(intf) }
      }
      runCatching { conn.close() }
    }
    activeConnection = null
    activeInterface = null
    bulkInEndpoint = null
    bulkOutEndpoint = null
    connectedDeviceInfo = null
  }

  private fun buildDeviceInfo(device: UsbDevice): UsbDeviceInfo {
    val hasPerm = usbManager?.hasPermission(device) == true
    val epPair = findBulkInterfaceAndEndpoints(device)
    val epSummary =
      if (epPair != null) {
        "IF#${epPair.first.id} IN=0x${epPair.second.address.toString(16)} OUT=0x${epPair.third.address.toString(16)}"
      } else {
        "No Bulk IN/OUT pair"
      }
    val prodName = EpsonUsbIds.modelLabel(device.vendorId, device.productId, device.productName)
    return UsbDeviceInfo(
      deviceKey = "${device.vendorId}:${device.productId}:${device.deviceId}",
      deviceName = device.deviceName,
      vendorId = device.vendorId,
      productId = device.productId,
      manufacturerName = device.manufacturerName?.takeIf { it.isNotBlank() } ?: "Unknown Vendor",
      productName = prodName,
      serialNumber = if (hasPerm) (device.serialNumber ?: "N/A") else "Grant permission",
      interfaceCount = device.interfaceCount,
      hasPermission = hasPerm,
      isEpsonVendor = device.vendorId == EpsonUsbIds.VENDOR_ID_EPSON,
      isDs70Model =
        device.vendorId == EpsonUsbIds.VENDOR_ID_EPSON &&
          device.productId == EpsonUsbIds.PRODUCT_ID_DS70,
      endpointSummary = epSummary,
      usbDevice = device,
    )
  }

  private fun findBulkInterfaceAndEndpoints(
    device: UsbDevice
  ): Triple<UsbInterface, UsbEndpoint, UsbEndpoint>? {
    val candidates = (0 until device.interfaceCount).map { device.getInterface(it) }
    val prioritized =
      candidates.sortedByDescending { intf ->
        when (intf.interfaceClass) {
          UsbConstants.USB_CLASS_VENDOR_SPEC -> 2
          UsbConstants.USB_CLASS_STILL_IMAGE -> 1
          else -> 0
        }
      }

    for (intf in prioritized) {
      var inEp: UsbEndpoint? = null
      var outEp: UsbEndpoint? = null
      for (i in 0 until intf.endpointCount) {
        val ep = intf.getEndpoint(i)
        if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
          if (ep.direction == UsbConstants.USB_DIR_IN && inEp == null) {
            inEp = ep
          } else if (ep.direction == UsbConstants.USB_DIR_OUT && outEp == null) {
            outEp = ep
          }
        }
      }
      if (inEp != null && outEp != null) {
        return Triple(intf, inEp, outEp)
      }
    }
    return null
  }

  @Suppress("DEPRECATION")
  private fun extractUsbDevice(intent: Intent): UsbDevice? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
    } else {
      intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
    }
  }

  companion object {
    const val ACTION_USB_PERMISSION = "com.example.ds70.USB_PERMISSION"
    private const val COMMAND_TIMEOUT_MS = 3_000
    private const val FSX_REPLY_TIMEOUT_MS = 800
    private const val DRAIN_TIMEOUT_MS = 80
    private const val SCAN_READ_TIMEOUT_MS = 12_000
    private const val MAX_SCAN_CHUNKS = 8_192
    private const val MAX_EMPTY_IMG_REPLIES = 16
    private const val PRE_CLOSE_SETTLE_DELAY_MS = 150L
    private const val POST_SCAN_RECONNECT_DELAY_MS = 350L
    private const val NAK_SETTLE_DELAY_MS = 220L
    private const val STATUS_RETRY_ATTEMPTS = 3
  }
}
