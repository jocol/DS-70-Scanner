package com.example.usb

import android.hardware.usb.UsbDevice

object EpsonUsbIds {
  const val VENDOR_ID_EPSON = 0x04B8 // 1208
  const val PRODUCT_ID_DS70 = 0x016B // 363

  val KNOWN_MODELS: Map<Int, String> =
    mapOf(
      0x016B to "Epson WorkForce DS-70",
      0x016A to "Epson WorkForce ES-50",
      0x016C to "Epson WorkForce ES-60W",
      0x016D to "Epson WorkForce DS-80W",
      0x015D to "Epson WorkForce DS-30",
      0x015E to "Epson WorkForce DS-40",
      0x015F to "Epson WorkForce DS-310",
    )

  fun modelLabel(vendorId: Int, productId: Int, rawProductName: String?): String {
    if (vendorId == VENDOR_ID_EPSON) {
      KNOWN_MODELS[productId]?.let { return it }
      if (!rawProductName.isNullOrBlank()) return rawProductName.trim()
      return "Epson USB Scanner (PID 0x${productId.toString(16).uppercase().padStart(4, '0')})"
    }
    if (!rawProductName.isNullOrBlank()) return rawProductName.trim()
    return "USB Device ${formatHexId(vendorId)}:${formatHexId(productId)}"
  }

  fun formatHexId(id: Int): String = "0x${id.toString(16).uppercase().padStart(4, '0')}"
}

enum class ScanDpi(val dpi: Int, val shortLabel: String, val label: String) {
  DPI_150(150, "150 DPI", "150 DPI (Fast Draft)"),
  DPI_300(300, "300 DPI", "300 DPI (Standard Document)"),
  DPI_600(600, "600 DPI", "600 DPI (High Detail)"),
}

enum class ScanColorMode(val label: String, val escParam: String, val bitsPerPixel: Int) {
  COLOR("24-bit Color", "C024", 24),
  GRAYSCALE("8-bit Grayscale", "M008", 8),
  MONOCHROME("1-bit B&W", "M001", 1),
}

enum class ScanPageSize(
  val label: String,
  val widthInches: Float,
  val heightInches: Float,
) {
  AUTO("Auto Detect", 8.5f, 11.0f),
  LETTER("Letter (8.5 × 11\")", 8.5f, 11.0f),
  A4("A4 (210 × 297 mm)", 8.27f, 11.69f),
  LEGAL("Legal (8.5 × 14\")", 8.5f, 14.0f),
  RECEIPT("Receipt (3.15 × 14\")", 3.15f, 14.0f),
}

enum class ScanOutputFormat(val label: String, val extension: String, val mimeType: String) {
  PDF("PDF", "pdf", "application/pdf"),
  JPEG("JPEG", "jpg", "image/jpeg"),
  PNG("PNG", "png", "image/png"),
}

data class UsbDeviceInfo(
  val deviceKey: String,
  val deviceName: String,
  val vendorId: Int,
  val productId: Int,
  val manufacturerName: String,
  val productName: String,
  val serialNumber: String,
  val interfaceCount: Int,
  val hasPermission: Boolean,
  val isEpsonVendor: Boolean,
  val isDs70Model: Boolean,
  val endpointSummary: String,
  val usbDevice: UsbDevice? = null,
) {
  val vidPidLabel: String
    get() = "${EpsonUsbIds.formatHexId(vendorId)}:${EpsonUsbIds.formatHexId(productId)}"
}

data class Ds70HardwareStatus(
  val firmwareVersion: String = "Unknown",
  val paperLoaded: Boolean? = null,
  val coverOpen: Boolean = false,
  val paperJam: Boolean = false,
  val busy: Boolean = false,
  val usbSpeedLabel: String = "USB 2.0 Bulk",
  val rawStatusHex: String = "",
)

sealed class UsbConnectionState {
  data object Disconnected : UsbConnectionState()

  data class AwaitingPermission(val device: UsbDeviceInfo) : UsbConnectionState()

  data class Connecting(val device: UsbDeviceInfo) : UsbConnectionState()

  data class Connected(val device: UsbDeviceInfo, val status: Ds70HardwareStatus?) :
    UsbConnectionState()

  data class Scanning(
    val device: UsbDeviceInfo,
    val progressLabel: String,
    val bytesTransferred: Long,
  ) : UsbConnectionState()

  data class Error(val message: String, val device: UsbDeviceInfo? = null) : UsbConnectionState()
}
