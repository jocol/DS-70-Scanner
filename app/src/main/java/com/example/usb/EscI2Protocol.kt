package com.example.usb

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.data.local.ErrorCategory
import java.util.Locale
import kotlin.math.roundToInt

class EscI2Exception(
  val category: ErrorCategory,
  override val message: String,
  val technicalDetails: String = "",
  cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Implements Epson ESC/I-2 (Epson Scanner Control Interface v2) command framing and response
 * parsing matching Epson DS-70 / sane-epsonds wire protocol:
 * - Mode switch: FS X (0x1C 0x58) -> expects ACK (0x06)
 * - 12-byte ASCII command headers: "<4-char CMD>x<7-digit lowercase hex len>" (e.g. "INFOx0000000")
 * - Responses: either 12-byte ASCII header "<CMD>x<7-hex-len>" + <len> payload bytes, OR an inline
 *   '#'-prefixed status/error block such as "#ERRADF PE  ".
 */
object EscI2Protocol {

  const val HEADER_SIZE = 12
  const val DATA_HEADER_BLOCK_SIZE = 64
  const val BYTE_ACK: Byte = 0x06
  const val BYTE_NAK: Byte = 0x15

  /** FS X (0x1C 0x58) enters ESC/I-2 mode from legacy ESC/I mode. */
  val ENTER_ESCI2_COMMAND: ByteArray = byteArrayOf(0x1C, 0x58)

  const val CMD_INFO = "INFO"
  const val CMD_STAT = "STAT"
  const val CMD_CAPA = "CAPA"
  const val CMD_PARA = "PARA"
  const val CMD_TRDT = "TRDT"
  const val CMD_IMG = "IMG "
  const val CMD_FIN = "FIN "
  const val CMD_CAN = "CAN "
  const val CMD_INVD = "INVD"
  const val CMD_UNKN = "UNKN"
  const val CMD_TOKEN = "#TOK"

  /**
   * Formats the standard 12-byte ESC/I-2 ASCII header: "%4.4sx%07x"
   * Example: "INFOx0000000", "STATx0000000", "PARAx0000046", "IMG x0000000".
   */
  fun buildHeader(command: String, payloadLength: Int = 0): ByteArray {
    require(command.length == 4) { "ESC/I-2 command must be exactly 4 ASCII characters" }
    val safeLen = payloadLength.coerceAtLeast(0)
    val header = String.format(Locale.US, "%s%c%07x", command, 'x', safeLen)
    return header.toByteArray(Charsets.US_ASCII)
  }

  fun buildCommandPacket(command: String, payload: ByteArray = ByteArray(0)): ByteArray {
    val header = buildHeader(command, payload.size)
    if (payload.isEmpty()) return header
    return header + payload
  }

  fun buildParametersPayload(
    dpi: ScanDpi,
    colorMode: ScanColorMode,
    pageSize: ScanPageSize,
    preferRaw: Boolean = false,
  ): ByteArray {
    val widthPx = (pageSize.widthInches * dpi.dpi).roundToInt().coerceAtLeast(100)
    val heightPx = (pageSize.heightInches * dpi.dpi).roundToInt().coerceAtLeast(100)
    val formatTags = if (preferRaw) "#FMTRAW " else "#FMTJPG #JPGd090"
    // Standard ESC/I-2 parameter tags with 7-digit decimal integer formatting (i%07d)
    val paramString =
      String.format(
        Locale.US,
        "#ADF#COL%s%s#RSMi%07d#RSSi%07d#ACQi%07di%07di%07di%07d",
        colorMode.escParam,
        formatTags,
        dpi.dpi,
        dpi.dpi,
        0,
        0,
        widthPx,
        heightPx,
      )
    return paramString.toByteArray(Charsets.US_ASCII)
  }

  data class EscI2Header(
    val command: String,
    val payloadLength: Int,
    val rawHeaderAscii: String,
    val rawHexPreview: String,
    val isInlineTokenBlock: Boolean = false,
  )

  data class EscI2Reply(
    val command: String,
    val payload: ByteArray,
    val rawHexPreview: String,
    val headerTokens: String = "",
  ) {
    val asciiPayload: String
      get() = String(payload, Charsets.US_ASCII)
  }

  fun startsWithHeaderTokenBlock(buffer: ByteArray, offset: Int, endOffset: Int): Boolean {
    if (offset < 0 || endOffset > buffer.size || endOffset - offset < 4) return false
    val first = buffer[offset]
    if (first == 0.toByte()) {
      for (i in offset until endOffset) {
        if (buffer[i] != 0.toByte()) return false
      }
      return true
    }
    if (first != '#'.code.toByte()) return false
    val tag = String(buffer, offset, 4, Charsets.US_ASCII).lowercase(Locale.US)
    return tag == "#pst" ||
      tag == "#pen" ||
      tag == "#err" ||
      tag == "#par" ||
      tag == "#nrd" ||
      tag == "#atn" ||
      tag == "#---" ||
      tag == "#eof" ||
      tag == "#eoi" ||
      tag == "#ack"
  }

  fun extractHeaderTokens(buffer: ByteArray, startOffset: Int, endOffset: Int): String {
    if (startOffset < 0 || startOffset >= endOffset || endOffset > buffer.size) return ""
    return buildString {
      for (i in startOffset until endOffset) {
        val c = buffer[i].toInt() and 0xFF
        if (c == 0) break
        append(if (c in 32..126) c.toChar() else ' ')
      }
    }.trim()
  }

  fun parseHeader(packet: ByteArray, length: Int, sentCommand: String = ""): EscI2Header {
    val hexPreview = toHexPreview(packet, length.coerceAtMost(48))
    if (length <= 0) {
      throw EscI2Exception(
        category = ErrorCategory.ESCI2_PROTOCOL,
        message = "DS-70 returned an empty USB bulk packet",
        technicalDetails = "sentCmd='$sentCommand', bytesRead=$length",
      )
    }

    if (packet[0] == BYTE_NAK) {
      throw EscI2Exception(
        category = ErrorCategory.ESCI2_PROTOCOL,
        message = "DS-70 rejected '$sentCommand' with NAK (0x15)",
        technicalDetails = "sentCmd='$sentCommand', bytesRead=$length, rxHex=$hexPreview",
      )
    }

    if (packet[0] == BYTE_ACK && length == 1) {
      return EscI2Header(
        command = "ACK ",
        payloadLength = 0,
        rawHeaderAscii = "<ACK>",
        rawHexPreview = hexPreview,
      )
    }

    // Inline '#'-prefixed status/error blocks returned directly (e.g. "#ERRADF PE  ", "#EOF", "#NRD")
    if (packet[0] == '#'.code.toByte()) {
      return EscI2Header(
        command = CMD_TOKEN,
        payloadLength = 0,
        rawHeaderAscii = toPrintableAscii(packet, length.coerceAtMost(48)),
        rawHexPreview = hexPreview,
        isInlineTokenBlock = true,
      )
    }

    // Standard ESC/I-2 12-byte ASCII header: "<4-char CMD>x<7-hex-digits>"
    if (length >= HEADER_SIZE && packet[4] == 'x'.code.toByte()) {
      val cmd = String(packet, 0, 4, Charsets.US_ASCII)
      val lenField = String(packet, 5, 7, Charsets.US_ASCII).trimEnd('#', '\u0000', ' ')
      val payloadLen =
        lenField.toIntOrNull(16)
          ?: throw EscI2Exception(
            category = ErrorCategory.ESCI2_PROTOCOL,
            message = "Invalid ESC/I-2 payload length '$lenField' for '$cmd'",
            technicalDetails =
              "sentCmd='$sentCommand', header='${String(packet, 0, HEADER_SIZE, Charsets.US_ASCII)}', rxHex=$hexPreview",
          )
      return EscI2Header(
        command = cmd,
        payloadLength = payloadLen.coerceAtLeast(0),
        rawHeaderAscii = String(packet, 0, HEADER_SIZE, Charsets.US_ASCII),
        rawHexPreview = hexPreview,
      )
    }

    // Raw JPEG SOI stream (0xFF 0xD8)
    if (length >= 2 && packet[0] == 0xFF.toByte() && packet[1] == 0xD8.toByte()) {
      return EscI2Header(
        command = CMD_IMG,
        payloadLength = length,
        rawHeaderAscii = "<JPEG>",
        rawHexPreview = hexPreview,
      )
    }

    val asciiPreview = toPrintableAscii(packet, length.coerceAtMost(48))
    throw EscI2Exception(
      category = ErrorCategory.ESCI2_PROTOCOL,
      message = "Unrecognized ESC/I-2 response header for '$sentCommand'",
      technicalDetails =
        "sentCmd='$sentCommand', bytesRead=$length, rxAscii='$asciiPreview', rxHex=$hexPreview",
    )
  }

  fun parseReplyHeader(packet: ByteArray, length: Int, sentCommand: String = ""): EscI2Reply {
    val header = parseHeader(packet, length, sentCommand)
    if (header.rawHeaderAscii == "<JPEG>") {
      return EscI2Reply(
        command = header.command,
        payload = packet.copyOf(length),
        rawHexPreview = header.rawHexPreview,
      )
    }
    if (header.isInlineTokenBlock) {
      val tokens = extractHeaderTokens(packet, 0, length)
      return EscI2Reply(
        command = header.command,
        payload = packet.copyOf(length),
        rawHexPreview = header.rawHexPreview,
        headerTokens = tokens,
      )
    }
    if (header.rawHeaderAscii == "<ACK>") {
      return EscI2Reply(
        command = header.command,
        payload = ByteArray(0),
        rawHexPreview = header.rawHexPreview,
      )
    }

    val expectedLen = header.payloadLength
    if (expectedLen == 0) {
      val tokens = extractHeaderTokens(packet, HEADER_SIZE, length.coerceAtMost(DATA_HEADER_BLOCK_SIZE))
      return EscI2Reply(
        command = header.command,
        payload = ByteArray(0),
        rawHexPreview = header.rawHexPreview,
        headerTokens = tokens,
      )
    }

    val has64ByteHeaderBlock =
      length >= DATA_HEADER_BLOCK_SIZE &&
        startsWithHeaderTokenBlock(packet, HEADER_SIZE, DATA_HEADER_BLOCK_SIZE) &&
        (expectedLen != (length - HEADER_SIZE) ||
          header.command == CMD_IMG ||
          header.command == CMD_PARA)

    val payloadStart = if (has64ByteHeaderBlock) DATA_HEADER_BLOCK_SIZE else HEADER_SIZE
    val headerTokens =
      if (has64ByteHeaderBlock) {
        extractHeaderTokens(packet, HEADER_SIZE, DATA_HEADER_BLOCK_SIZE)
      } else {
        ""
      }
    val available = (length - payloadStart).coerceAtLeast(0)
    val copyLen = expectedLen.coerceAtMost(available)
    val payload =
      if (copyLen > 0) packet.copyOfRange(payloadStart, payloadStart + copyLen) else ByteArray(0)
    return EscI2Reply(
      command = header.command,
      payload = payload,
      rawHexPreview = header.rawHexPreview,
      headerTokens = headerTokens,
    )
  }

  fun checkReplyErrors(reply: EscI2Reply, sentCommand: String) {
    if (reply.command == CMD_INVD) {
      throw EscI2Exception(
        category = ErrorCategory.ESCI2_PROTOCOL,
        message = "DS-70 rejected '$sentCommand' as invalid (INVD)",
        technicalDetails =
          "sentCmd='$sentCommand', tokens='${reply.headerTokens}', rxHex=${reply.rawHexPreview}",
      )
    }
    if (reply.command == CMD_UNKN) {
      throw EscI2Exception(
        category = ErrorCategory.ESCI2_PROTOCOL,
        message = "DS-70 does not recognize command '$sentCommand' (UNKN)",
        technicalDetails =
          "sentCmd='$sentCommand', tokens='${reply.headerTokens}', rxHex=${reply.rawHexPreview}",
      )
    }

    val combinedStatus =
      buildString {
        append(reply.headerTokens)
        if (reply.command != CMD_IMG && reply.payload.isNotEmpty()) {
          append(' ')
          append(reply.asciiPayload.take(512))
        }
      }.trim()
    val upper = combinedStatus.uppercase(Locale.US)

    if (upper.contains("PARFAIL")) {
      throw EscI2Exception(
        category = ErrorCategory.ESCI2_PROTOCOL,
        message = "DS-70 rejected scan parameters (parFAIL)",
        technicalDetails =
          "sentCmd='$sentCommand', rxCmd='${reply.command}', body='$combinedStatus', rxHex=${reply.rawHexPreview}",
      )
    }
    if (HAS_ACTIVE_NRD_REGEX.containsMatchIn(upper)) {
      throw EscI2Exception(
        category = ErrorCategory.ESCI2_PROTOCOL,
        message = "DS-70 is not ready (warming up or busy)",
        technicalDetails =
          "sentCmd='$sentCommand', rxCmd='${reply.command}', body='$combinedStatus'",
      )
    }
    if (upper.contains("ATNCAN") || upper.contains("#CANCEL")) {
      throw EscI2Exception(
        category = ErrorCategory.ESCI2_PROTOCOL,
        message = "Scan cancelled by DS-70 feeder or hardware button",
        technicalDetails =
          "sentCmd='$sentCommand', rxCmd='${reply.command}', body='$combinedStatus'",
      )
    }
    if (!HAS_ACTIVE_ERR_REGEX.containsMatchIn(upper)) return

    val reason =
      when {
        upper.contains("PE") || upper.contains("NO_PAPER") ->
          "No paper loaded in DS-70 feeder. Insert a sheet face-up and tap Scan again."
        upper.contains("PJ") || upper.contains("JAM") ->
          "Paper jam reported by DS-70. Clear the feed path and retry."
        upper.contains("OPN") -> "DS-70 upper cover is open. Close cover firmly before scanning."
        upper.contains("DFED") -> "Double feed detected by DS-70."
        upper.contains("BSY") || upper.contains("BUSY") -> "DS-70 is busy processing another operation."
        upper.contains("PTH") -> "Paper path error reported by DS-70."
        else -> "DS-70 returned device error: $combinedStatus"
      }
    throw EscI2Exception(
      category = ErrorCategory.ESCI2_PROTOCOL,
      message = reason,
      technicalDetails =
        "sentCmd='$sentCommand', rxCmd='${reply.command}', body='$combinedStatus', rxHex=${reply.rawHexPreview}",
    )
  }

  fun parsePageStartDimensions(headerTokens: String): Pair<Int, Int>? {
    if (!headerTokens.contains("#pst", ignoreCase = true)) return null
    val match =
      Regex("#pst[a-z]?i(\\d{7})i(\\d{7})", RegexOption.IGNORE_CASE).find(headerTokens)
        ?: return null
    val width = match.groupValues[1].toIntOrNull()?.takeIf { it in 16..16384 } ?: return null
    val height = match.groupValues[2].toIntOrNull()?.takeIf { it in 16..32768 } ?: return null
    return width to height
  }

  fun parseHardwareStatus(reply: EscI2Reply): Ds70HardwareStatus {
    val body =
      buildString {
        append(reply.headerTokens)
        if (reply.payload.isNotEmpty()) {
          append(' ')
          append(reply.asciiPayload.take(512))
        }
      }.trim()
    val upper = body.uppercase(Locale.US)
    val fwMatch =
      Regex("#?(?:FWV|VER)([A-Za-z0-9._-]+)", RegexOption.IGNORE_CASE)
        .find(body)
        ?.groupValues
        ?.getOrNull(1)
        ?: Regex("#PRD([A-Za-z0-9 _-]+)", RegexOption.IGNORE_CASE)
          .find(body)
          ?.groupValues
          ?.getOrNull(1)
          ?.trim()

    val isActiveErr = HAS_ACTIVE_ERR_REGEX.containsMatchIn(upper)
    val isPaperEmptyToken =
      upper.contains("#PASNONE") ||
        upper.contains("#PE1") ||
        upper.contains("NO_PAPER") ||
        (isActiveErr && upper.contains("PE"))
    val paperLoaded =
      when {
        upper.contains("#PASRDY") || upper.contains("#PE0") || upper.contains("#DOCRDY") -> true
        isPaperEmptyToken -> false
        else -> null
      }
    val coverOpen = upper.contains("#OPN") || upper.contains("OPN") || upper.contains("COVER_OPEN")
    val paperJam =
      upper.contains("#JAM") ||
        upper.contains("JAM") ||
        (isActiveErr && upper.contains("PJ"))
    val busy =
      upper.contains("#BSY") ||
        HAS_ACTIVE_NRD_REGEX.containsMatchIn(upper) ||
        upper.contains("BUSY")

    return Ds70HardwareStatus(
      firmwareVersion = fwMatch ?: "ESC/I-2 Ready",
      paperLoaded = paperLoaded,
      coverOpen = coverOpen,
      paperJam = paperJam,
      busy = busy,
      rawStatusHex = reply.rawHexPreview,
    )
  }

  private val HAS_ACTIVE_NRD_REGEX = Regex("#NRD(?!NONE|#)", RegexOption.IGNORE_CASE)
  private val HAS_ACTIVE_ERR_REGEX = Regex("#ERR(?!NONE|#)", RegexOption.IGNORE_CASE)

  fun decodeScanBytesToBitmap(
    imageBytes: ByteArray,
    dpi: ScanDpi,
    colorMode: ScanColorMode,
    pageSize: ScanPageSize,
    autoEnhance: Boolean,
    overrideWidthPx: Int? = null,
    overrideHeightPx: Int? = null,
  ): Bitmap {
    if (imageBytes.isEmpty()) {
      throw EscI2Exception(
        category = ErrorCategory.IMAGE_PDF,
        message = "Scanner completed transfer with 0 image bytes",
      )
    }

    val decoded = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
    if (decoded != null) {
      return if (autoEnhance) enhanceDocumentContrast(decoded) else decoded
    }

    val widthPx = overrideWidthPx?.takeIf { it > 0 }
      ?: (pageSize.widthInches * dpi.dpi).roundToInt().coerceAtLeast(1)
    val bytesPerPixel =
      when (colorMode) {
        ScanColorMode.COLOR -> 3
        ScanColorMode.GRAYSCALE -> 1
        ScanColorMode.MONOCHROME -> 1
      }
    val rowBytes =
      if (colorMode == ScanColorMode.MONOCHROME) (widthPx + 7) / 8 else widthPx * bytesPerPixel
    val availableRows = (imageBytes.size / rowBytes).coerceAtLeast(1)
    val heightPx = overrideHeightPx?.takeIf { it in 1..availableRows } ?: availableRows
    if (imageBytes.size < rowBytes) {
      throw EscI2Exception(
        category = ErrorCategory.IMAGE_PDF,
        message = "Unable to decode DS-70 image stream (${imageBytes.size} bytes)",
        technicalDetails =
          "headerHex=${toHexPreview(imageBytes, 24)}, expectedMinRowBytes=$rowBytes",
      )
    }

    val pixels = IntArray(widthPx * heightPx)
    var offset = 0
    for (y in 0 until heightPx) {
      when (colorMode) {
        ScanColorMode.COLOR -> {
          for (x in 0 until widthPx) {
            val r = imageBytes[offset].toInt() and 0xFF
            val g = imageBytes[offset + 1].toInt() and 0xFF
            val b = imageBytes[offset + 2].toInt() and 0xFF
            pixels[y * widthPx + x] = Color.rgb(r, g, b)
            offset += 3
          }
        }
        ScanColorMode.GRAYSCALE -> {
          for (x in 0 until widthPx) {
            val v = imageBytes[offset++].toInt() and 0xFF
            pixels[y * widthPx + x] = Color.rgb(v, v, v)
          }
        }
        ScanColorMode.MONOCHROME -> {
          for (x in 0 until widthPx) {
            val byteVal = imageBytes[offset + (x / 8)].toInt() and 0xFF
            val bit = (byteVal shr (7 - (x % 8))) and 1
            val v = if (bit == 1) 0 else 255
            pixels[y * widthPx + x] = Color.rgb(v, v, v)
          }
          offset += rowBytes
        }
      }
    }

    val rawBitmap = Bitmap.createBitmap(pixels, widthPx, heightPx, Bitmap.Config.ARGB_8888)
    return if (autoEnhance) enhanceDocumentContrast(rawBitmap) else rawBitmap
  }

  fun enhanceDocumentContrast(source: Bitmap): Bitmap {
    val width = source.width
    val height = source.height
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    for (i in pixels.indices) {
      val c = pixels[i]
      val r = clampChannel(((Color.red(c) - 128) * 1.15f + 132f).roundToInt())
      val g = clampChannel(((Color.green(c) - 128) * 1.15f + 132f).roundToInt())
      val b = clampChannel(((Color.blue(c) - 128) * 1.15f + 132f).roundToInt())
      pixels[i] = Color.rgb(r, g, b)
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
  }

  fun toHexPreview(bytes: ByteArray, maxBytes: Int = 32): String {
    val limit = bytes.size.coerceAtMost(maxBytes)
    if (limit <= 0) return ""
    return (0 until limit).joinToString(" ") { idx ->
      (bytes[idx].toInt() and 0xFF).toString(16).uppercase().padStart(2, '0')
    }
  }

  fun toPrintableAscii(bytes: ByteArray, maxBytes: Int = 48): String {
    val limit = bytes.size.coerceAtMost(maxBytes)
    if (limit <= 0) return ""
    return buildString(limit) {
      for (i in 0 until limit) {
        val c = bytes[i].toInt() and 0xFF
        append(if (c in 32..126) c.toChar() else '.')
      }
    }
  }

  private fun clampChannel(value: Int): Int = value.coerceIn(0, 255)
}
