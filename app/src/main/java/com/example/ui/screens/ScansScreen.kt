package com.example.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ScanRecordEntity
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.components.rememberFormattedTimestamp
import com.example.usb.ScanOutputFormat
import java.io.File
import java.util.Locale

@Composable
fun ScansScreen(
  scans: List<ScanRecordEntity>,
  searchQuery: String,
  formatFilter: ScanOutputFormat?,
  onSearchQueryChange: (String) -> Unit,
  onFormatFilterChange: (ScanOutputFormat?) -> Unit,
  onUpdateMetadata: (Long, String, String) -> Unit,
  onDeleteScan: (ScanRecordEntity) -> Unit,
  onClearAllScans: () -> Unit,
  onExportScanToUri: (ScanRecordEntity, Uri) -> Unit,
  onBuildShareIntent: (ScanRecordEntity) -> Result<Intent>,
  onAddPagesToPdf: (ScanRecordEntity) -> Unit,
  onShowFeedback: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var showClearConfirm by remember { mutableStateOf(false) }
  var editingScan by remember { mutableStateOf<ScanRecordEntity?>(null) }
  var previewingScan by remember { mutableStateOf<ScanRecordEntity?>(null) }
  var pendingExportScan by remember { mutableStateOf<ScanRecordEntity?>(null) }

  val exportLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
      val target = pendingExportScan
      if (uri != null && target != null) {
        onExportScanToUri(target, uri)
      }
      pendingExportScan = null
    }

  Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    Spacer(modifier = Modifier.height(4.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text("Saved Scans", style = MaterialTheme.typography.headlineMedium)
        Text(
          text = "Local PDF & image documents captured from Epson DS-70",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(
        onClick = { showClearConfirm = true },
        enabled = scans.isNotEmpty(),
        modifier = Modifier.testTag("clear_scans_button"),
      ) {
        Icon(Icons.Default.DeleteSweep, contentDescription = "Clear all saved scans")
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchQueryChange,
      placeholder = { Text("Search document title, notes, or device...") },
      leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { onSearchQueryChange("") }) {
            Icon(Icons.Default.Close, contentDescription = "Clear search")
          }
        }
      },
      singleLine = true,
      modifier = Modifier.fillMaxWidth().testTag("scans_search_input"),
    )

    Spacer(modifier = Modifier.height(8.dp))

    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = formatFilter == null,
        onClick = { onFormatFilterChange(null) },
        label = { Text("All (${scans.size})") },
      )
      ScanOutputFormat.entries.forEach { fmt ->
        FilterChip(
          selected = formatFilter == fmt,
          onClick = { onFormatFilterChange(if (formatFilter == fmt) null else fmt) },
          label = { Text(fmt.label) },
        )
      }
    }

    Spacer(modifier = Modifier.height(8.dp))

    if (scans.isEmpty()) {
      EmptyStateCard(
        icon = Icons.Default.PictureAsPdf,
        title = "No saved documents yet",
        subtitle =
          "Connect your Epson WorkForce DS-70 via USB OTG, scan one or more pages, and save them here as PDF, JPEG, or PNG.",
        modifier = Modifier.padding(top = 12.dp),
      )
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        items(scans, key = { it.id }) { record ->
          SavedScanCard(
            record = record,
            onPreview = { previewingScan = record },
            onShare = {
              onBuildShareIntent(record)
                .onSuccess { intent -> context.startActivity(intent) }
                .onFailure { onShowFeedback("Could not open share sheet — error logged") }
            },
            onExport = {
              pendingExportScan = record
              val ext = record.format.lowercase()
              exportLauncher.launch("${record.title}.$ext")
            },
            onAddPages = { onAddPagesToPdf(record) },
            onEdit = { editingScan = record },
            onDelete = { onDeleteScan(record) },
          )
        }
      }
    }
  }

  editingScan?.let { target ->
    var titleText by remember(target.id) { mutableStateOf(target.title) }
    var notesText by remember(target.id) { mutableStateOf(target.notes) }
    AlertDialog(
      onDismissRequest = { editingScan = null },
      title = { Text("Edit Document Details") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = titleText,
            onValueChange = { titleText = it },
            label = { Text("Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = notesText,
            onValueChange = { notesText = it },
            label = { Text("Notes") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            onUpdateMetadata(target.id, titleText, notesText)
            editingScan = null
          }
        ) {
          Text("Save")
        }
      },
      dismissButton = { TextButton(onClick = { editingScan = null }) { Text("Cancel") } },
    )
  }

  previewingScan?.let { target ->
    val thumbBitmap =
      remember(target.thumbnailPath) {
        val file = File(target.thumbnailPath)
        if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
      }
    AlertDialog(
      onDismissRequest = { previewingScan = null },
      title = { Text(target.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (thumbBitmap != null) {
            Box(
              modifier =
                Modifier.fillMaxWidth()
                  .height(260.dp)
                  .clip(MaterialTheme.shapes.small)
                  .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
              Image(
                bitmap = thumbBitmap.asImageBitmap(),
                contentDescription = "Preview of ${target.title}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
              )
            }
          }
          Text(
            text =
              "${target.format} • ${target.pageCount} page(s) • ${target.dpi} DPI • ${target.colorMode}",
            style = MaterialTheme.typography.labelMedium,
          )
          Text(
            text = "Size: ${formatByteSize(target.byteSize)} • Source: ${target.deviceLabel}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (target.notes.isNotBlank()) {
            Text(text = target.notes, style = MaterialTheme.typography.bodySmall)
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { previewingScan = null }) { Text("Close") }
      },
      dismissButton = {
        if (target.format == ScanOutputFormat.PDF.name) {
          FilledTonalButton(
            onClick = {
              previewingScan = null
              onAddPagesToPdf(target)
            },
            modifier = Modifier.testTag("preview_add_pages_pdf_button"),
          ) {
            Icon(Icons.Default.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Add Pages")
          }
        }
      },
    )
  }

  if (showClearConfirm) {
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      title = { Text("Delete all saved scans?") },
      text = { Text("This removes all locally stored PDF and image scans from this device.") },
      confirmButton = {
        TextButton(
          onClick = {
            showClearConfirm = false
            onClearAllScans()
          }
        ) {
          Text("Delete All", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun SavedScanCard(
  record: ScanRecordEntity,
  onPreview: () -> Unit,
  onShare: () -> Unit,
  onExport: () -> Unit,
  onAddPages: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val thumbBitmap =
    remember(record.thumbnailPath) {
      if (record.thumbnailPath.isNotBlank() && File(record.thumbnailPath).exists()) {
        BitmapFactory.decodeFile(record.thumbnailPath)
      } else {
        null
      }
    }

  Card(
    onClick = onPreview,
    modifier = Modifier.fillMaxWidth().testTag("saved_scan_item_${record.id}"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier =
          Modifier.size(width = 64.dp, height = 84.dp)
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
      ) {
        if (thumbBitmap != null) {
          Image(
            bitmap = thumbBitmap.asImageBitmap(),
            contentDescription = "Thumbnail for ${record.title}",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Icon(
            imageVector = Icons.Default.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
        }
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = record.title,
          style = MaterialTheme.typography.titleSmall,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          StatusPill(
            text = record.format,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
          )
          StatusPill(
            text = "${record.pageCount} pg • ${record.dpi} DPI",
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Text(
          text = "${formatByteSize(record.byteSize)} • ${rememberFormattedTimestamp(record.timestampMs)}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          if (record.format == ScanOutputFormat.PDF.name) {
            IconButton(
              onClick = onAddPages,
              modifier = Modifier.size(36.dp).testTag("add_pages_pdf_button_${record.id}"),
            ) {
              Icon(
                Icons.Default.NoteAdd,
                contentDescription = "Add pages to PDF",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
            }
          }
          IconButton(onClick = onShare, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Share, contentDescription = "Share document", modifier = Modifier.size(18.dp))
          }
          IconButton(onClick = onExport, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.FileDownload, contentDescription = "Export document", modifier = Modifier.size(18.dp))
          }
          IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Edit, contentDescription = "Edit title and notes", modifier = Modifier.size(18.dp))
          }
          IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
            Icon(
              Icons.Default.Delete,
              contentDescription = "Delete document",
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }
  }
}

private fun formatByteSize(bytes: Long): String {
  return when {
    bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576f)
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
  }
}
