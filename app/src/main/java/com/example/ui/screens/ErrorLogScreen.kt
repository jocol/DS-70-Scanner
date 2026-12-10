package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.ErrorCategory
import com.example.data.local.ErrorLogEntity
import com.example.data.local.ErrorSeverity
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MetricTile
import com.example.ui.components.StatusPill
import com.example.ui.components.rememberFormattedTimestamp

@Composable
fun ErrorLogScreen(
  errors: List<ErrorLogEntity>,
  totalCount: Int,
  unresolvedCount: Int,
  severityFilter: ErrorSeverity?,
  categoryFilter: ErrorCategory?,
  searchQuery: String,
  onSeverityFilterChange: (ErrorSeverity?) -> Unit,
  onCategoryFilterChange: (ErrorCategory?) -> Unit,
  onSearchQueryChange: (String) -> Unit,
  onRunUsbDiagnostic: () -> Unit,
  onToggleResolved: (Long, Boolean) -> Unit,
  onResolveAll: () -> Unit,
  onDeleteError: (Long) -> Unit,
  onClearAllErrors: () -> Unit,
  onExportCsv: (Context, Uri) -> Unit,
  onShowFeedback: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var showClearConfirm by remember { mutableStateOf(false) }

  val exportLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
      if (uri != null) {
        onExportCsv(context, uri)
      }
    }

  Column(modifier = modifier.fillMaxSize().padding(horizontal = 16.dp)) {
    Spacer(modifier = Modifier.height(4.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text("Error & USB Log", style = MaterialTheme.typography.headlineMedium)
        Text(
          text = "Captures USB Host, Permission, ESC/I-2, PDF/Image, Storage & System errors",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Row {
        IconButton(
          onClick = { exportLauncher.launch("ds70_errors_${System.currentTimeMillis()}.csv") },
          enabled = errors.isNotEmpty(),
          modifier = Modifier.testTag("export_errors_button"),
        ) {
          Icon(Icons.Default.FileDownload, contentDescription = "Export error log to CSV")
        }
        IconButton(
          onClick = { showClearConfirm = true },
          enabled = totalCount > 0,
          modifier = Modifier.testTag("clear_errors_button"),
        ) {
          Icon(Icons.Default.DeleteSweep, contentDescription = "Clear all error logs")
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      MetricTile(
        label = "Total Logged",
        value = totalCount.toString(),
        modifier = Modifier.weight(1f),
        accentColor = MaterialTheme.colorScheme.onSurface,
      )
      MetricTile(
        label = "Unresolved",
        value = unresolvedCount.toString(),
        modifier = Modifier.weight(1f),
        accentColor =
          if (unresolvedCount > 0) MaterialTheme.colorScheme.error
          else MaterialTheme.colorScheme.secondary,
      )
      if (unresolvedCount > 0) {
        FilledTonalButton(
          onClick = onResolveAll,
          modifier = Modifier.testTag("resolve_all_errors_button"),
        ) {
          Icon(Icons.Default.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Resolve")
        }
      } else {
        OutlinedButton(
          onClick = onRunUsbDiagnostic,
          modifier = Modifier.testTag("run_usb_check_button"),
        ) {
          Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Check USB")
        }
      }
    }

    Spacer(modifier = Modifier.height(10.dp))

    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchQueryChange,
      placeholder = { Text("Filter logs by error message or USB detail...") },
      leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { onSearchQueryChange("") }) {
            Icon(Icons.Default.Close, contentDescription = "Clear filter")
          }
        }
      },
      singleLine = true,
      modifier = Modifier.fillMaxWidth().testTag("error_log_search_input"),
    )

    Spacer(modifier = Modifier.height(8.dp))

    // Severity filter chips
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = severityFilter == null,
        onClick = { onSeverityFilterChange(null) },
        label = { Text("All Severities") },
      )
      ErrorSeverity.entries.forEach { severity ->
        FilterChip(
          selected = severityFilter == severity,
          onClick = {
            onSeverityFilterChange(if (severityFilter == severity) null else severity)
          },
          label = { Text(severity.label) },
        )
      }
    }

    // Category filter chips
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = categoryFilter == null,
        onClick = { onCategoryFilterChange(null) },
        label = { Text("All Sources") },
      )
      ErrorCategory.entries.forEach { cat ->
        FilterChip(
          selected = categoryFilter == cat,
          onClick = {
            onCategoryFilterChange(if (categoryFilter == cat) null else cat)
          },
          label = { Text(cat.label) },
        )
      }
    }

    Spacer(modifier = Modifier.height(6.dp))

    if (errors.isEmpty()) {
      EmptyStateCard(
        icon = Icons.Default.CheckCircle,
        title = "No errors logged",
        subtitle =
          "Any Epson DS-70 USB Host failures, permission denials, ESC/I-2 timeouts, paper jams, or storage errors are automatically recorded here.",
        actionLabel = "Run USB Host Check",
        actionTag = "empty_run_usb_check_button",
        onAction = onRunUsbDiagnostic,
        modifier = Modifier.padding(top = 8.dp),
      )
    } else {
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        items(errors, key = { it.id }) { errorLog ->
          ErrorLogCard(
            log = errorLog,
            onToggleResolved = { onToggleResolved(errorLog.id, !errorLog.resolved) },
            onCopy = {
              val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
              val text = buildString {
                append("[${errorLog.severity}] [${errorLog.category}] ${errorLog.message}")
                if (errorLog.technicalDetails.isNotBlank()) {
                  append("\n\n").append(errorLog.technicalDetails)
                }
              }
              clipboard.setPrimaryClip(ClipData.newPlainText("DS-70 Error", text))
              onShowFeedback("Copied error report to clipboard")
            },
            onDelete = { onDeleteError(errorLog.id) },
          )
        }
      }
    }
  }

  if (showClearConfirm) {
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      title = { Text("Clear all error logs?") },
      text = { Text("All locally persisted USB and system error entries will be removed.") },
      confirmButton = {
        TextButton(
          onClick = {
            showClearConfirm = false
            onClearAllErrors()
          }
        ) {
          Text("Clear All", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun ErrorLogCard(
  log: ErrorLogEntity,
  onToggleResolved: () -> Unit,
  onCopy: () -> Unit,
  onDelete: () -> Unit,
) {
  var expanded by remember(log.id) { mutableStateOf(false) }

  val (badgeBg, badgeFg, badgeIcon) =
    when (log.severity) {
      ErrorSeverity.CRITICAL.name ->
        Triple(
          MaterialTheme.colorScheme.error,
          MaterialTheme.colorScheme.onError,
          Icons.Default.BugReport,
        )
      ErrorSeverity.ERROR.name ->
        Triple(
          MaterialTheme.colorScheme.errorContainer,
          MaterialTheme.colorScheme.onErrorContainer,
          Icons.Default.Error,
        )
      else ->
        Triple(
          MaterialTheme.colorScheme.tertiaryContainer,
          MaterialTheme.colorScheme.onTertiaryContainer,
          Icons.Default.Warning,
        )
    }

  Card(
    modifier = Modifier.fillMaxWidth().testTag("error_log_item_${log.id}"),
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (log.resolved) MaterialTheme.colorScheme.surfaceContainerLow
          else MaterialTheme.colorScheme.surfaceContainer
      ),
    border =
      BorderStroke(
        1.dp,
        if (log.resolved) MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
        else MaterialTheme.colorScheme.error.copy(alpha = 0.35f),
      ),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        ) {
          StatusPill(
            text = log.severity,
            containerColor = badgeBg,
            contentColor = badgeFg,
            icon = badgeIcon,
          )
          StatusPill(
            text = log.category,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (log.resolved) {
            StatusPill(
              text = "RESOLVED",
              containerColor = MaterialTheme.colorScheme.secondaryContainer,
              contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
          }
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = rememberFormattedTimestamp(log.timestampMs),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Text(
        text = log.message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )

      AnimatedVisibility(visible = expanded && log.technicalDetails.isNotBlank()) {
        Surface(
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.surfaceVariant,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = log.technicalDetails,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(10.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (log.technicalDetails.isNotBlank()) {
          TextButton(onClick = { expanded = !expanded }) {
            Icon(
              imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(if (expanded) "Hide Details" else "View Details")
          }
        } else {
          Spacer(modifier = Modifier.width(1.dp))
        }

        Row {
          IconButton(onClick = onToggleResolved) {
            Icon(
              imageVector = Icons.Default.CheckCircle,
              contentDescription = if (log.resolved) "Mark unresolved" else "Mark resolved",
              tint =
                if (log.resolved) MaterialTheme.colorScheme.secondary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          IconButton(onClick = onCopy) {
            Icon(Icons.Default.ContentCopy, contentDescription = "Copy error details")
          }
          IconButton(onClick = onDelete) {
            Icon(
              Icons.Default.Delete,
              contentDescription = "Delete error entry",
              tint = MaterialTheme.colorScheme.error,
            )
          }
        }
      }
    }
  }
}
