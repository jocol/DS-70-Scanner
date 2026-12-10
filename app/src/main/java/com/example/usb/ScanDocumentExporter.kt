package com.example.usb

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.data.local.ErrorCategory
import com.example.data.logging.ErrorLogger
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ExportedScanFiles(
  val documentFile: File,
  val thumbnailFile: File?,
  val byteSize: Long,
)

class ScanDocumentExporter(
  private val context: Context,
  private val errorLogger: ErrorLogger,
) {
  private val scansDir: File
    get() = File(context.filesDir, "scans").apply { if (!exists()) mkdirs() }

  suspend fun saveBatchToLocalFiles(
    pages: List<Bitmap>,
    title: String,
    format: ScanOutputFormat,
    pageSize: ScanPageSize,
  ): Result<ExportedScanFiles> =
    withContext(Dispatchers.IO) {
      if (pages.isEmpty()) {
        val msg = "Cannot save document: no scanned pages in batch"
        errorLogger.logWarning(category = ErrorCategory.IMAGE_PDF, message = msg)
        return@withContext Result.failure(IllegalArgumentException(msg))
      }

      return@withContext try {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeName =
          title.trim().replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "DS70_Scan_$stamp" }
        val docFile = File(scansDir, "${safeName}_$stamp.${format.extension}")
        val thumbFile = File(scansDir, "${safeName}_${stamp}_thumb.jpg")

        when (format) {
          ScanOutputFormat.PDF -> writePdf(pages, pageSize, docFile)
          ScanOutputFormat.JPEG -> {
            FileOutputStream(docFile).use { out ->
              pages.first().compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
          }
          ScanOutputFormat.PNG -> {
            FileOutputStream(docFile).use { out ->
              pages.first().compress(Bitmap.CompressFormat.PNG, 100, out)
            }
          }
        }

        // Write lightweight preview thumbnail from page 1
        FileOutputStream(thumbFile).use { out ->
          val thumb = createThumbnail(pages.first(), 480)
          thumb.compress(Bitmap.CompressFormat.JPEG, 82, out)
          if (thumb !== pages.first()) thumb.recycle()
        }

        Result.success(
          ExportedScanFiles(
            documentFile = docFile,
            thumbnailFile = thumbFile,
            byteSize = docFile.length(),
          )
        )
      } catch (t: Throwable) {
        errorLogger.logError(
          category = ErrorCategory.IMAGE_PDF,
          message = "Failed to encode ${format.label} document: ${t.message ?: t::class.simpleName}",
          throwable = t,
          sourceDetail = "pages=${pages.size}, format=${format.name}",
        )
        Result.failure(t)
      }
    }

  suspend fun copyFileToUri(sourcePath: String, targetUri: Uri): Result<Unit> =
    withContext(Dispatchers.IO) {
      return@withContext try {
        val src = File(sourcePath)
        if (!src.exists()) {
          throw IllegalStateException("Local scan file no longer exists: $sourcePath")
        }
        context.contentResolver.openOutputStream(targetUri)?.use { out ->
          src.inputStream().use { input -> input.copyTo(out) }
          out.flush()
        } ?: throw IllegalStateException("ContentResolver returned null OutputStream")
        Result.success(Unit)
      } catch (t: Throwable) {
        errorLogger.logError(
          category = ErrorCategory.STORAGE_IO,
          message = "Failed to export scanned document: ${t.message ?: t::class.simpleName}",
          throwable = t,
          sourceDetail = "src=$sourcePath, target=$targetUri",
        )
        Result.failure(t)
      }
    }

  fun createShareIntent(filePath: String, mimeType: String, title: String): Result<Intent> {
    return try {
      val file = File(filePath)
      if (!file.exists()) {
        throw IllegalStateException("File missing for share: $filePath")
      }
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
      val intent =
        Intent(Intent.ACTION_SEND).apply {
          type = mimeType
          putExtra(Intent.EXTRA_STREAM, uri)
          putExtra(Intent.EXTRA_SUBJECT, title)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      Result.success(Intent.createChooser(intent, "Share DS-70 Scan"))
    } catch (t: Throwable) {
      errorLogger.logError(
        category = ErrorCategory.STORAGE_IO,
        message = "Failed to share scan file: ${t.message ?: t::class.simpleName}",
        throwable = t,
        sourceDetail = "filePath=$filePath",
      )
      Result.failure(t)
    }
  }

  fun loadPreviewBitmap(path: String): Bitmap? {
    val file = File(path)
    if (!file.exists()) return null
    return BitmapFactory.decodeFile(file.absolutePath)
  }

  fun deleteFiles(vararg paths: String) {
    for (p in paths) {
      if (p.isNotBlank()) {
        runCatching { File(p).delete() }
      }
    }
  }

  fun rotateBitmap90(source: Bitmap): Bitmap {
    val matrix = Matrix().apply { postRotate(90f) }
    return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
  }

  private fun writePdf(pages: List<Bitmap>, pageSize: ScanPageSize, destFile: File) {
    val pdf = PdfDocument()
    try {
      // Standard PDF point resolution: 72 points per inch
      val pageWidthPt = (pageSize.widthInches * 72f).toInt().coerceAtLeast(200)
      val pageHeightPt = (pageSize.heightInches * 72f).toInt().coerceAtLeast(200)

      pages.forEachIndexed { index, bitmap ->
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, index + 1).create()
        val page = pdf.startPage(pageInfo)
        val scale =
          minOf(
            pageWidthPt.toFloat() / bitmap.width.toFloat(),
            pageHeightPt.toFloat() / bitmap.height.toFloat(),
          )
        val drawW = (bitmap.width * scale).toInt()
        val drawH = (bitmap.height * scale).toInt()
        val left = (pageWidthPt - drawW) / 2
        val top = (pageHeightPt - drawH) / 2
        page.canvas.drawBitmap(bitmap, null, Rect(left, top, left + drawW, top + drawH), null)
        pdf.finishPage(page)
      }
      FileOutputStream(destFile).use { out -> pdf.writeTo(out) }
    } finally {
      pdf.close()
    }
  }

  private fun createThumbnail(source: Bitmap, maxWidth: Int): Bitmap {
    if (source.width <= maxWidth) return source
    val ratio = maxWidth.toFloat() / source.width.toFloat()
    val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(source, maxWidth, targetH, true)
  }
}
