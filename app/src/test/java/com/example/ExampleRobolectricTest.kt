package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.example.data.local.Ds70Database
import com.example.data.local.ErrorCategory
import com.example.data.local.ErrorLogEntity
import com.example.data.local.ErrorSeverity
import com.example.data.local.ScanRecordEntity
import com.example.data.local.ScannerSettingsStore
import com.example.data.logging.ErrorLogger
import com.example.usb.EscI2Exception
import com.example.usb.EscI2Protocol
import com.example.usb.ScanColorMode
import com.example.usb.ScanDocumentExporter
import com.example.usb.ScanDpi
import com.example.usb.ScanOutputFormat
import com.example.usb.ScanPageSize
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `app name and no camera permission configured`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("DS-70 Scanner", context.getString(R.string.app_name))

    val pkgInfo =
      context.packageManager.getPackageInfo(
        context.packageName,
        PackageManager.GET_PERMISSIONS,
      )
    val permissions = pkgInfo.requestedPermissions?.toList().orEmpty()
    assertFalse("Camera permission must not be present", permissions.contains(Manifest.permission.CAMERA))
  }

  @Test
  fun `esc i 2 packet framing and status parsing`() {
    assertArrayEquals(byteArrayOf(0x1C, 0x58), EscI2Protocol.ENTER_ESCI2_COMMAND)

    val packet = EscI2Protocol.buildCommandPacket(EscI2Protocol.CMD_STAT)
    assertEquals("STATx0000000", String(packet, Charsets.US_ASCII))

    val payload = "#FWV1.04#PASRDY#END".toByteArray(Charsets.US_ASCII)
    val replyPacket = EscI2Protocol.buildCommandPacket(EscI2Protocol.CMD_STAT, payload)
    assertTrue(String(replyPacket, 0, 12, Charsets.US_ASCII).startsWith("STATx0000013"))
    val reply = EscI2Protocol.parseReplyHeader(replyPacket, replyPacket.size, "STATx0000000")
    val status = EscI2Protocol.parseHardwareStatus(reply)
    assertEquals("1.04", status.firmwareVersion)
    assertEquals(true, status.paperLoaded)
    assertFalse(status.coverOpen)
    assertFalse(status.paperJam)

    val params = EscI2Protocol.buildParametersPayload(ScanDpi.DPI_300, ScanColorMode.COLOR, ScanPageSize.A4)
    val paramsText = String(params, Charsets.US_ASCII)
    assertTrue(paramsText.contains("#RSMi0000300"))
    assertTrue(paramsText.contains("#COLC024"))
    assertTrue(paramsText.contains("#FMTJPG "))

    val paraHeader = String(EscI2Protocol.buildHeader(EscI2Protocol.CMD_PARA, params.size), Charsets.US_ASCII)
    assertEquals(12, paraHeader.length)
    assertTrue(paraHeader.startsWith("PARAx"))
    assertEquals(params.size, paraHeader.substring(5).toInt(16))

    val rawParams = EscI2Protocol.buildParametersPayload(ScanDpi.DPI_300, ScanColorMode.GRAYSCALE, ScanPageSize.LETTER, preferRaw = true)
    assertTrue(String(rawParams, Charsets.US_ASCII).contains("#FMTRAW "))
    assertTrue(String(rawParams, Charsets.US_ASCII).contains("#COLM008"))
  }

  @Test
  fun `esc i 2 parses 64 byte data header block and detects parFAIL or INVD`() {
    val headerBlock = ByteArray(64) { 0 }
    val hdrAscii = "IMG x0000008#psti0001200i0001600#---"
      .toByteArray(Charsets.US_ASCII)
    hdrAscii.copyInto(headerBlock, 0)
    val fakeRaster = byteArrayOf(0x10, 0x20, 0x30, 0x40, 0x50, 0x60, 0x70, 0x7F)
    val packet = headerBlock + fakeRaster

    val reply = EscI2Protocol.parseReplyHeader(packet, packet.size, "IMG x0000000")
    assertEquals(EscI2Protocol.CMD_IMG, reply.command)
    assertArrayEquals(fakeRaster, reply.payload)
    assertEquals(1200 to 1600, EscI2Protocol.parsePageStartDimensions(reply.headerTokens))

    val parFailPacket =
      ByteArray(64) { ' '.code.toByte() }.apply {
        "PARAx0000000#parFAIL#---".toByteArray(Charsets.US_ASCII).copyInto(this, 0)
      }
    val parFailReply = EscI2Protocol.parseReplyHeader(parFailPacket, parFailPacket.size, "PARAx0000040")
    val parFailErr =
      runCatching { EscI2Protocol.checkReplyErrors(parFailReply, "PARAx0000040") }.exceptionOrNull()
    assertTrue(parFailErr is EscI2Exception)
    assertTrue(parFailErr!!.message!!.contains("parFAIL"))

    val invdPacket = "INVDx0000000".toByteArray(Charsets.US_ASCII)
    val invdReply = EscI2Protocol.parseReplyHeader(invdPacket, invdPacket.size, "PARAx0000040")
    val invdErr =
      runCatching { EscI2Protocol.checkReplyErrors(invdReply, "PARAx0000040") }.exceptionOrNull()
    assertTrue(invdErr is EscI2Exception)
    assertTrue(invdErr!!.message!!.contains("INVD"))

    val okStatPacket =
      ByteArray(64) { 0 }.apply {
        "STATx0000000#nrdNONE#PASRDY#---".toByteArray(Charsets.US_ASCII).copyInto(this, 0)
      }
    val okStatReply = EscI2Protocol.parseReplyHeader(okStatPacket, okStatPacket.size, "STATx0000000")
    EscI2Protocol.checkReplyErrors(okStatReply, "STATx0000000")
    val parsedOkStat = EscI2Protocol.parseHardwareStatus(okStatReply)
    assertFalse(parsedOkStat.busy)
    assertEquals(true, parsedOkStat.paperLoaded)
  }

  @Test
  fun `esc i 2 parses inline ERRADF PE block for status and scan errors`() {
    val raw = "#ERRADF PE  ".toByteArray(Charsets.US_ASCII)
    val reply = EscI2Protocol.parseReplyHeader(raw, raw.size, "STATx0000000")
    assertEquals(EscI2Protocol.CMD_TOKEN, reply.command)

    val status = EscI2Protocol.parseHardwareStatus(reply)
    assertEquals(false, status.paperLoaded)

    val thrown =
      runCatching { EscI2Protocol.checkReplyErrors(reply, "STATx0000000") }.exceptionOrNull()
    assertTrue(thrown is EscI2Exception)
    assertTrue(thrown!!.message!!.contains("No paper loaded"))
  }

  @Test(expected = EscI2Exception::class)
  fun `esc i 2 rejects nak response with command context`() {
    val nak = byteArrayOf(EscI2Protocol.BYTE_NAK)
    EscI2Protocol.parseReplyHeader(nak, nak.size, "INFOx0000000")
  }

  @Test
  fun `error logs persist and resolve in Room database`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, Ds70Database::class.java).allowMainThreadQueries().build()
    try {
      val dao = db.errorLogDao()
      val id =
        dao.insert(
          ErrorLogEntity(
            severity = ErrorSeverity.ERROR.name,
            category = ErrorCategory.USB_HOST.name,
            message = "Test USB bulk timeout",
            technicalDetails = "VID=0x04B8, PID=0x016B",
          )
        )
      assertEquals(1, dao.observeUnresolvedCount().first())
      dao.setResolved(id, true)
      assertEquals(0, dao.observeUnresolvedCount().first())
    } finally {
      db.close()
    }
  }

  @Test
  fun `scan records update pdf stats and exporter logs missing pdf append`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, Ds70Database::class.java).allowMainThreadQueries().build()
    try {
      val scanDao = db.scanRecordDao()
      val errorDao = db.errorLogDao()
      val recordId =
        scanDao.insert(
          ScanRecordEntity(
            title = "Invoice_Batch",
            filePath = "/tmp/invoice.pdf",
            thumbnailPath = "/tmp/invoice_thumb.jpg",
            format = ScanOutputFormat.PDF.name,
            mimeType = ScanOutputFormat.PDF.mimeType,
            pageCount = 1,
            dpi = 300,
            colorMode = "Color (24-bit)",
            pageSize = "A4",
            byteSize = 1024L,
            deviceLabel = "Epson WorkForce DS-70",
            timestampMs = 1000L,
          )
        )

      scanDao.updatePdfStats(id = recordId, pageCount = 3, byteSize = 4096L, timestampMs = 2000L)
      val updated = scanDao.observeAll().first().single()
      assertEquals(3, updated.pageCount)
      assertEquals(4096L, updated.byteSize)
      assertEquals(2000L, updated.timestampMs)

      val exporter = ScanDocumentExporter(context, ErrorLogger(errorDao))
      val page = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
      val missingResult =
        exporter.appendPagesToPdf(
          existingPdfPath = "${context.filesDir.absolutePath}/does_not_exist.pdf",
          newPages = listOf(page),
          pageSize = ScanPageSize.A4,
        )
      assertTrue(missingResult.isFailure)
      assertEquals(1, errorDao.observeTotalCount().first())
    } finally {
      db.close()
    }
  }

  @Test
  fun `custom save folder preference and custom uri export work cleanly`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, Ds70Database::class.java).allowMainThreadQueries().build()
    try {
      val store = ScannerSettingsStore(context)
      store.updateSettings {
        it.copy(
          customSaveFolderUri = "content://com.android.externalstorage.documents/tree/primary%3ADocuments",
          customSaveFolderLabel = "Documents",
        )
      }
      val savedSettings = store.settingsFlow.first()
      assertEquals("Documents", savedSettings.customSaveFolderLabel)
      assertTrue(savedSettings.customSaveFolderUri.contains("Documents"))

      val srcFile = File(context.cacheDir, "sample_scan.jpg").apply {
        writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte()))
      }
      val dstFile = File(context.cacheDir, "custom_location_copy.jpg")
      if (dstFile.exists()) dstFile.delete()

      val exporter = ScanDocumentExporter(context, ErrorLogger(db.errorLogDao()))
      val copyResult = exporter.copyFileToUri(srcFile.absolutePath, Uri.fromFile(dstFile))
      assertTrue(copyResult.isSuccess)
      assertTrue(dstFile.exists())
      assertArrayEquals(srcFile.readBytes(), dstFile.readBytes())

      srcFile.delete()
      dstFile.delete()
    } finally {
      db.close()
    }
  }
}
