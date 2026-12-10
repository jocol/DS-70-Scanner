package com.example.usb

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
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

data class AppendedPdfResult(
  val documentFile: File,
  val totalPageCount: Int,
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

  suspend fun appendPagesToPdf(
    existingPdfPath: String,
    newPages: List<Bitmap>,
    pageSize: ScanPageSize,
  ): Result<AppendedPdfResult> =
    withContext(Dispatchers.IO) {
      if (newPages.isEmpty()) {
        val msg = "Cannot append to PDF: no scanned pages in batch"
        errorLogger.logWarning(category = ErrorCategory.IMAGE_PDF, message = msg)
        return@withContext Result.failure(IllegalArgumentException(msg))
      }

      val targetFile = File(existingPdfPath)
      if (!targetFile.exists()) {
        val msg = "Original PDF file no longer exists on device"
        errorLogger.logError(
          category = ErrorCategory.STORAGE_IO,
          message = msg,
          sourceDetail = "path=$existingPdfPath",
        )
        return@withContext Result.failure(IllegalStateException(msg))
      }

      val tempFile = File(targetFile.parentFile ?: scansDir, "${targetFile.name}.append.tmp")
      val outPdf = PdfDocument()
      return@withContext try {
        var existingCount = 0
        var lastExistingWidthPt = (pageSize.widthInches * 72f).toInt().coerceAtLeast(200)
        var lastExistingHeightPt = (pageSize.heightInches * 72f).toInt().coerceAtLeast(200)

        ParcelFileDescriptor.open(targetFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
          PdfRenderer(pfd).use { renderer ->
            existingCount = renderer.pageCount
            for (i in 0 until existingCount) {
              renderer.openPage(i).use { srcPage ->
                val widthPt = srcPage.width.coerceAtLeast(72)
                val heightPt = srcPage.height.coerceAtLeast(72)
                lastExistingWidthPt = widthPt
                lastExistingHeightPt = heightPt

                val renderScale =
                  minOf(
                    2.5f,
                    2400f / maxOf(widthPt, heightPt).toFloat(),
                  ).coerceAtLeast(1.0f)
                val bmpW = (widthPt * renderScale).toInt().coerceAtLeast(1)
                val bmpH = (heightPt * renderScale).toInt().coerceAtLeast(1)
                val rendered = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                try {
                  Canvas(rendered).drawColor(Color.WHITE)
                  srcPage.render(
                    rendered,
                    null,
                    null,
                    PdfRenderer.Page.RENDER_MODE_FOR_PRINT,
                  )
                  val outPageInfo = PdfDocument.PageInfo.Builder(widthPt, heightPt, i + 1).create()
                  val outPage = outPdf.startPage(outPageInfo)
                  outPage.canvas.drawBitmap(rendered, null, Rect(0, 0, widthPt, heightPt), null)
                  outPdf.finishPage(outPage)
                } finally {
                  rendered.recycle()
                }
              }
            }
          }
        }

        val appendWidthPt =
          if (pageSize == ScanPageSize.AUTO && existingCount > 0) {
            lastExistingWidthPt
          } else {
            (pageSize.widthInches * 72f).toInt().coerceAtLeast(200)
          }
        val appendHeightPt =
          if (pageSize == ScanPageSize.AUTO && existingCount > 0) {
            lastExistingHeightPt
          } else {
            (pageSize.heightInches * 72f).toInt().coerceAtLeast(200)
          }

        newPages.forEachIndexed { idx, bitmap ->
          drawBitmapPdfPage(
            pdf = outPdf,
            bitmap = bitmap,
            pageWidthPt = appendWidthPt,
            pageHeightPt = appendHeightPt,
            pageNumber = existingCount + idx + 1,
          )
        }

        FileOutputStream(tempFile).use { out -> outPdf.writeTo(out) }
        outPdf.close()

        if (!tempFile.exists() || tempFile.length() == 0L) {
          throw IllegalStateException("Generated merged PDF was empty")
        }
        if (targetFile.exists() && !targetFile.delete()) {
          tempFile.copyTo(targetFile, overwrite = true)
          tempFile.delete()
        } else if (!tempFile.renameTo(targetFile)) {
          tempFile.copyTo(targetFile, overwrite = true)
          tempFile.delete()
        }

        Result.success(
          AppendedPdfResult(
            documentFile = targetFile,
            totalPageCount = existingCount + newPages.size,
            byteSize = targetFile.length(),
          )
        )
      } catch (t: Throwable) {
        runCatching { outPdf.close() }
        runCatching { if (tempFile.exists()) tempFile.delete() }
        errorLogger.logError(
          category = ErrorCategory.IMAGE_PDF,
          message = "Failed to append ${newPages.size} page(s) to PDF: ${t.message ?: t::class.simpleName}",
          throwable = t,
          sourceDetail = "target=$existingPdfPath, newPages=${newPages.size}",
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

  fun resolveTreeFolderLabel(treeUri: Uri): String {
    return runCatching {
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        context.contentResolver
          .query(
            docUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
          )
          ?.use { cursor ->
            if (cursor.moveToFirst()) {
              cursor.getString(0)?.takeIf { it.isNotBlank() }
            } else {
              null
            }
          }
          ?: treeDocId.substringAfter(':', treeDocId).ifBlank { treeUri.lastPathSegment ?: "Selected Folder" }
      }
      .getOrElse { treeUri.lastPathSegment ?: "Selected Folder" }
  }

  suspend fun copyFileToTreeFolder(
    sourcePath: String,
    treeUriString: String,
    fileName: String,
    mimeType: String,
  ): Result<Uri> =
    withContext(Dispatchers.IO) {
      return@withContext try {
        val src = File(sourcePath)
        if (!src.exists()) {
          throw IllegalStateException("Local scan file no longer exists: $sourcePath")
        }
        val treeUri = Uri.parse(treeUriString)
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)

        var existingChildUri: Uri? = null
        runCatching {
          context.contentResolver
            .query(
              childrenUri,
              arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
              ),
              null,
              null,
              null,
            )
            ?.use { cursor ->
              while (cursor.moveToNext()) {
                val docId = cursor.getString(0)
                val name = cursor.getString(1)
                if (name == fileName && !docId.isNullOrBlank()) {
                  existingChildUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                  break
                }
              }
            }
        }

        val targetDocUri =
          existingChildUri
            ?: DocumentsContract.createDocument(
              context.contentResolver,
              parentDocUri,
              mimeType,
              fileName,
            )
            ?: throw IllegalStateException("Could not create '$fileName' inside selected folder")

        val stream =
          if (existingChildUri != null) {
            runCatching { context.contentResolver.openOutputStream(targetDocUri, "wt") }.getOrNull()
              ?: context.contentResolver.openOutputStream(targetDocUri)
          } else {
            context.contentResolver.openOutputStream(targetDocUri)
          }

        stream?.use { out ->
          src.inputStream().use { input -> input.copyTo(out) }
          out.flush()
        } ?: throw IllegalStateException("ContentResolver returned null OutputStream for folder file")

        Result.success(targetDocUri)
      } catch (t: Throwable) {
        errorLogger.logError(
          category = ErrorCategory.STORAGE_IO,
          message = "Failed to save scan to custom folder: ${t.message ?: t::class.simpleName}",
          throwable = t,
          sourceDetail = "tree=$treeUriString, file=$fileName",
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
        drawBitmapPdfPage(
          pdf = pdf,
          bitmap = bitmap,
          pageWidthPt = pageWidthPt,
          pageHeightPt = pageHeightPt,
          pageNumber = index + 1,
        )
      }
      FileOutputStream(destFile).use { out -> pdf.writeTo(out) }
    } finally {
      pdf.close()
    }
  }

  private fun drawBitmapPdfPage(
    pdf: PdfDocument,
    bitmap: Bitmap,
    pageWidthPt: Int,
    pageHeightPt: Int,
    pageNumber: Int,
  ) {
    val pageInfo = PdfDocument.PageInfo.Builder(pageWidthPt, pageHeightPt, pageNumber).create()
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

  private fun createThumbnail(source: Bitmap, maxWidth: Int): Bitmap {
    if (source.width <= maxWidth) return source
    val ratio = maxWidth.toFloat() / source.width.toFloat()
    val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(source, maxWidth, targetH, true)
  }
}
