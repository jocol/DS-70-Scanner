package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.UsbOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ScanRecordEntity
import com.example.ui.Ds70UiState
import com.example.ui.components.StatusPill
import com.example.usb.Ds70HardwareStatus
import com.example.usb.ScanColorMode
import com.example.usb.ScanDpi
import com.example.usb.ScanOutputFormat
import com.example.usb.ScanPageSize
import com.example.usb.UsbConnectionState
import com.example.usb.UsbDeviceInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScannerScreen(
  uiState: Ds70UiState,
  onRefreshUsb: () -> Unit,
  onRequestPermission: (UsbDeviceInfo) -> Unit,
  onConnectDevice: (UsbDeviceInfo?) -> Unit,
  onDisconnect: () -> Unit,
  onQueryStatus: () -> Unit,
  onScanPage: () -> Unit,
  onRotatePage: (Int) -> Unit,
  onMovePage: (Int, Int) -> Unit,
  onRemovePage: (Int) -> Unit,
  onClearBatch: () -> Unit,
  onSaveBatch: (String) -> Unit,
  onSaveBatchToUri: (String, Uri) -> Unit,
  onStartAppendPdf: (ScanRecordEntity) -> Unit,
  onCancelAppendPdf: () -> Unit,
  onSelectDpi: (ScanDpi) -> Unit,
  onSelectColorMode: (ScanColorMode) -> Unit,
  onSelectPageSize: (ScanPageSize) -> Unit,
  onSelectOutputFormat: (ScanOutputFormat) -> Unit,
  onToggleAutoEnhance: (Boolean) -> Unit,
  onToggleAutoConnect: (Boolean) -> Unit,
  onSelectCustomSaveFolder: (Context, Uri) -> Unit,
  onClearCustomSaveFolder: () -> Unit,
  onOpenErrorLog: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scrollState = rememberScrollState()
  val hasBatchPages = uiState.batchPages.isNotEmpty()
  var documentTitle by remember(hasBatchPages) {
    val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
    mutableStateOf("DS70_Scan_$stamp")
  }

  val saveToCustomUriLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
      if (uri != null) {
        onSaveBatchToUri(documentTitle, uri)
      }
    }

  val chooseFolderLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      if (uri != null) {
        onSelectCustomSaveFolder(context, uri)
      }
    }

  Column(
    modifier = modifier.fillMaxSize().verticalScroll(scrollState).padding(horizontal = 16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Spacer(modifier = Modifier.height(4.dp))

    // Header
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.headlineMedium,
        )
        Text(
          text = stringResource(R.string.scanner_subtitle),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      StatusPill(
        text = "USB ONLY",
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        icon = Icons.Default.Usb,
      )
    }

    // Error alert banner if unresolved errors exist
    AnimatedVisibility(visible = uiState.unresolvedErrorCount > 0) {
      Card(
        modifier = Modifier.fillMaxWidth().testTag("scanner_error_banner"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Default.Warning,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
              text = "${uiState.unresolvedErrorCount} unresolved error(s) recorded",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
          TextButton(onClick = onOpenErrorLog) {
            Text("View Log", color = MaterialTheme.colorScheme.onErrorContainer)
          }
        }
      }
    }

    // USB Hardware Connection Card
    UsbConnectionCard(
      uiState = uiState,
      onRefreshUsb = onRefreshUsb,
      onRequestPermission = onRequestPermission,
      onConnectDevice = onConnectDevice,
      onDisconnect = onDisconnect,
      onQueryStatus = onQueryStatus,
      onToggleAutoConnect = onToggleAutoConnect,
    )

    // Target PDF Append Mode Banner
    uiState.appendTargetPdf?.let { targetPdf ->
      AppendTargetPdfBanner(
        targetPdf = targetPdf,
        pendingNewPages = uiState.batchPages.size,
        onCancel = onCancelAppendPdf,
      )
    }

    // Scan Capture Action Card
    ScanActionCard(
      uiState = uiState,
      onScanPage = onScanPage,
      onConnectDefault = { onConnectDevice(uiState.detectedDevices.firstOrNull()) },
    )

    // Quick option to add pages to the most recently created PDF
    if (uiState.batchPages.isEmpty() && uiState.appendTargetPdf == null) {
      uiState.latestSavedPdf?.let { latestPdf ->
        LatestPdfQuickAppendCard(
          latestPdf = latestPdf,
          onAddPages = { onStartAppendPdf(latestPdf) },
        )
      }
    }

    // Active Multi-Page Scan Batch (if pages scanned)
    if (uiState.batchPages.isNotEmpty()) {
      val isConnected = uiState.usbState is UsbConnectionState.Connected
      val isScanning = uiState.usbState is UsbConnectionState.Scanning
      BatchPreviewCard(
        pages = uiState.batchPages,
        outputFormat = uiState.settings.outputFormat,
        customSaveFolderLabel = uiState.settings.customSaveFolderLabel,
        appendTargetPdf = uiState.appendTargetPdf,
        documentTitle = documentTitle,
        isConnected = isConnected,
        isScanning = isScanning,
        isSaving = uiState.isSavingBatch,
        onTitleChange = { documentTitle = it },
        onAddAnotherPage =
          if (isConnected) onScanPage
          else {
            { onConnectDevice(uiState.detectedDevices.firstOrNull()) }
          },
        onRotatePage = onRotatePage,
        onMovePage = onMovePage,
        onRemovePage = onRemovePage,
        onSwitchToPdf = { onSelectOutputFormat(ScanOutputFormat.PDF) },
        onClearBatch = onClearBatch,
        onSaveBatch = { onSaveBatch(documentTitle) },
        onSaveToCustomLocation = {
          val baseName =
            (uiState.appendTargetPdf?.title ?: documentTitle)
              .trim()
              .replace(Regex("[^A-Za-z0-9._-]"), "_")
              .ifBlank { "DS70_Scan" }
          val ext =
            if (uiState.appendTargetPdf != null) "pdf" else uiState.settings.outputFormat.extension
          saveToCustomUriLauncher.launch("$baseName.$ext")
        },
      )
    }

    // Scan Configuration Card
    ScanSettingsCard(
      uiState = uiState,
      onSelectDpi = onSelectDpi,
      onSelectColorMode = onSelectColorMode,
      onSelectPageSize = onSelectPageSize,
      onSelectOutputFormat = onSelectOutputFormat,
      onToggleAutoEnhance = onToggleAutoEnhance,
      onChooseCustomSaveFolder = { chooseFolderLauncher.launch(null) },
      onClearCustomSaveFolder = onClearCustomSaveFolder,
    )

    Spacer(modifier = Modifier.height(14.dp))
  }
}

@Composable
private fun UsbConnectionCard(
  uiState: Ds70UiState,
  onRefreshUsb: () -> Unit,
  onRequestPermission: (UsbDeviceInfo) -> Unit,
  onConnectDevice: (UsbDeviceInfo?) -> Unit,
  onDisconnect: () -> Unit,
  onQueryStatus: () -> Unit,
  onToggleAutoConnect: (Boolean) -> Unit,
) {
  val (pillText, pillBg, pillFg, pillIcon) =
    when (val st = uiState.usbState) {
      is UsbConnectionState.Connected ->
        Quadruple(
          "Connected",
          MaterialTheme.colorScheme.secondaryContainer,
          MaterialTheme.colorScheme.onSecondaryContainer,
          Icons.Default.CheckCircle,
        )
      is UsbConnectionState.Scanning ->
        Quadruple(
          "Scanning",
          MaterialTheme.colorScheme.primaryContainer,
          MaterialTheme.colorScheme.onPrimaryContainer,
          Icons.Default.DocumentScanner,
        )
      is UsbConnectionState.Connecting ->
        Quadruple(
          "Connecting",
          MaterialTheme.colorScheme.primaryContainer,
          MaterialTheme.colorScheme.onPrimaryContainer,
          Icons.Default.Usb,
        )
      is UsbConnectionState.AwaitingPermission ->
        Quadruple(
          "Permission",
          MaterialTheme.colorScheme.tertiaryContainer,
          MaterialTheme.colorScheme.onTertiaryContainer,
          Icons.Default.Warning,
        )
      is UsbConnectionState.Error ->
        Quadruple(
          "Error",
          MaterialTheme.colorScheme.errorContainer,
          MaterialTheme.colorScheme.onErrorContainer,
          Icons.Default.Error,
        )
      UsbConnectionState.Disconnected ->
        Quadruple(
          "Disconnected",
          MaterialTheme.colorScheme.surfaceVariant,
          MaterialTheme.colorScheme.onSurfaceVariant,
          Icons.Default.UsbOff,
        )
    }

  Card(
    modifier = Modifier.fillMaxWidth().testTag("usb_connection_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("USB Scanner Link", style = MaterialTheme.typography.titleMedium)
          Text(
            text =
              if (uiState.isUsbHostSupported) "Android USB Host (OTG) Ready"
              else "USB Host not supported on this hardware",
            style = MaterialTheme.typography.bodySmall,
            color =
              if (uiState.isUsbHostSupported) MaterialTheme.colorScheme.onSurfaceVariant
              else MaterialTheme.colorScheme.error,
          )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          StatusPill(
            text = pillText,
            containerColor = pillBg,
            contentColor = pillFg,
            icon = pillIcon,
          )
          IconButton(
            onClick = onRefreshUsb,
            modifier = Modifier.testTag("refresh_usb_button"),
          ) {
            Icon(Icons.Default.Refresh, contentDescription = "Scan USB bus for Epson DS-70")
          }
        }
      }

      if (uiState.usbState is UsbConnectionState.Error) {
        Surface(
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = uiState.usbState.message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(10.dp),
          )
        }
      }

      when (val st = uiState.usbState) {
        is UsbConnectionState.Connected -> {
          ConnectedDeviceDetails(
            device = st.device,
            status = st.status,
            onQueryStatus = onQueryStatus,
            onDisconnect = onDisconnect,
          )
        }
        is UsbConnectionState.Scanning -> {
          Text(
            text = "${st.device.productName} • ${st.progressLabel}",
            style = MaterialTheme.typography.bodyMedium,
          )
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
          if (st.bytesTransferred > 0) {
            Text(
              text = "${st.bytesTransferred / 1024} KB received over USB bulk IN",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        else -> {
          if (uiState.detectedDevices.isEmpty()) {
            Surface(
              shape = MaterialTheme.shapes.medium,
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Row(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                  )
                  Text(
                    text = "No Epson DS-70 USB Scanner Detected",
                    style = MaterialTheme.typography.titleSmall,
                  )
                }
                Text(
                  text =
                    "1. Connect a USB-C OTG adapter to your Android device.\n" +
                      "2. Plug the Micro-USB cable into the Epson WorkForce DS-70.\n" +
                      "3. Tap Refresh or accept the Android USB permission prompt.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          } else {
            uiState.detectedDevices.forEach { device ->
              DetectedUsbDeviceRow(
                device = device,
                onRequestPermission = { onRequestPermission(device) },
                onConnect = { onConnectDevice(device) },
              )
            }
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Auto-connect on USB attach", style = MaterialTheme.typography.bodyMedium)
          Text(
            text = "Claim Epson DS-70 automatically when plugged in",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = uiState.settings.autoConnectOnAttach,
          onCheckedChange = onToggleAutoConnect,
          modifier = Modifier.testTag("auto_connect_switch"),
        )
      }
    }
  }
}

@Composable
private fun DetectedUsbDeviceRow(
  device: UsbDeviceInfo,
  onRequestPermission: () -> Unit,
  onConnect: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border =
      BorderStroke(
        1.dp,
        if (device.isEpsonVendor) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
        else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = device.productName,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "VID/PID ${device.vidPidLabel} • ${device.endpointSummary}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (device.isDs70Model) {
          StatusPill(
            text = "DS-70",
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
          )
        } else if (device.isEpsonVendor) {
          StatusPill(
            text = "EPSON",
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (!device.hasPermission) {
          FilledTonalButton(
            onClick = onRequestPermission,
            modifier = Modifier.weight(1f).testTag("grant_usb_permission_button"),
          ) {
            Text("Grant USB Permission")
          }
        }
        Button(
          onClick = onConnect,
          modifier = Modifier.weight(1f).testTag("connect_usb_button"),
        ) {
          Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Connect")
        }
      }
    }
  }
}

@Composable
private fun ConnectedDeviceDetails(
  device: UsbDeviceInfo,
  status: Ds70HardwareStatus?,
  onQueryStatus: () -> Unit,
  onDisconnect: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Surface(
      shape = MaterialTheme.shapes.medium,
      color = MaterialTheme.colorScheme.surfaceContainerLow,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(text = device.productName, style = MaterialTheme.typography.titleSmall)
        Text(
          text = "USB ${device.vidPidLabel} • ${device.endpointSummary}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (status != null) {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            StatusPill(
              text = status.firmwareVersion,
              containerColor = MaterialTheme.colorScheme.primaryContainer,
              contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            val paperText =
              when (status.paperLoaded) {
                true -> "Sheet Loaded"
                false -> "Insert Sheet"
                null -> "Feeder Ready"
              }
            StatusPill(
              text = paperText,
              containerColor =
                if (status.paperLoaded == false) MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.secondaryContainer,
              contentColor =
                if (status.paperLoaded == false) MaterialTheme.colorScheme.onTertiaryContainer
                else MaterialTheme.colorScheme.onSecondaryContainer,
            )
            if (status.coverOpen) {
              StatusPill(
                text = "Cover Open",
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
              )
            }
            if (status.paperJam) {
              StatusPill(
                text = "Paper Jam",
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
              )
            }
          }
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilledTonalButton(
        onClick = onQueryStatus,
        modifier = Modifier.weight(1f).testTag("query_ds70_status_button"),
      ) {
        Text("Check Feeder")
      }
      OutlinedButton(
        onClick = onDisconnect,
        modifier = Modifier.weight(1f).testTag("disconnect_usb_button"),
      ) {
        Icon(Icons.Default.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Disconnect")
      }
    }
  }
}

@Composable
private fun ScanActionCard(
  uiState: Ds70UiState,
  onScanPage: () -> Unit,
  onConnectDefault: () -> Unit,
) {
  val isConnected = uiState.usbState is UsbConnectionState.Connected
  val isScanning = uiState.usbState is UsbConnectionState.Scanning

  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Sheet-Fed Capture", style = MaterialTheme.typography.titleMedium)
          Text(
            text =
              "${uiState.settings.dpi.shortLabel} • ${uiState.settings.colorMode.label} • ${uiState.settings.outputFormat.label}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        StatusPill(
          text = "Batch: ${uiState.batchPages.size}",
          containerColor = MaterialTheme.colorScheme.surfaceVariant,
          contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
          icon = Icons.Default.Description,
        )
      }

      Button(
        onClick = if (isConnected) onScanPage else onConnectDefault,
        enabled = !isScanning,
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("scan_page_button"),
      ) {
        Icon(
          imageVector = if (isConnected) Icons.Default.DocumentScanner else Icons.Default.Usb,
          contentDescription = null,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text =
            when {
              isScanning -> "Scanning from DS-70..."
              isConnected -> "Scan Page via DS-70 USB"
              else -> "Connect DS-70 USB Scanner"
            }
        )
      }
    }
  }
}

@Composable
private fun AppendTargetPdfBanner(
  targetPdf: ScanRecordEntity,
  pendingNewPages: Int,
  onCancel: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("append_target_pdf_banner"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Default.PictureAsPdf,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSecondaryContainer,
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Adding Pages to Existing PDF",
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        Text(
          text =
            "${targetPdf.title} • ${targetPdf.pageCount} existing page(s)" +
              if (pendingNewPages > 0) " + $pendingNewPages new" else "",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSecondaryContainer,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(
        onClick = onCancel,
        modifier = Modifier.testTag("cancel_append_pdf_button"),
      ) {
        Icon(
          imageVector = Icons.Default.Close,
          contentDescription = "Cancel adding pages to PDF",
          tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
      }
    }
  }
}

@Composable
private fun LatestPdfQuickAppendCard(
  latestPdf: ScanRecordEntity,
  onAddPages: () -> Unit,
) {
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    modifier = Modifier.fillMaxWidth().testTag("latest_pdf_quick_append_card"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.Default.PictureAsPdf,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(22.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = "Last Created PDF: ${latestPdf.title}",
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${latestPdf.pageCount} page${if (latestPdf.pageCount == 1) "" else "s"} • Add more scanned sheets",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      FilledTonalButton(
        onClick = onAddPages,
        modifier = Modifier.testTag("quick_add_pages_latest_pdf_button"),
      ) {
        Icon(Icons.Default.NoteAdd, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Add Pages")
      }
    }
  }
}

@Composable
private fun BatchPreviewCard(
  pages: List<Bitmap>,
  outputFormat: ScanOutputFormat,
  customSaveFolderLabel: String,
  appendTargetPdf: ScanRecordEntity?,
  documentTitle: String,
  isConnected: Boolean,
  isScanning: Boolean,
  isSaving: Boolean,
  onTitleChange: (String) -> Unit,
  onAddAnotherPage: () -> Unit,
  onRotatePage: (Int) -> Unit,
  onMovePage: (Int, Int) -> Unit,
  onRemovePage: (Int) -> Unit,
  onSwitchToPdf: () -> Unit,
  onClearBatch: () -> Unit,
  onSaveBatch: () -> Unit,
  onSaveToCustomLocation: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("batch_preview_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text =
            if (appendTargetPdf != null) "Pages to Append (${pages.size})"
            else "Scanned Pages (${pages.size})",
          style = MaterialTheme.typography.titleMedium,
        )
        TextButton(onClick = onClearBatch) {
          Text("Discard All", color = MaterialTheme.colorScheme.error)
        }
      }

      LazyRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 2.dp),
      ) {
        itemsIndexed(pages) { index, bitmap ->
          Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.width(208.dp),
          ) {
            Column(modifier = Modifier.padding(8.dp)) {
              Box(
                modifier =
                  Modifier.fillMaxWidth()
                    .height(175.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
              ) {
                Image(
                  bitmap = bitmap.asImageBitmap(),
                  contentDescription = "Scanned page ${index + 1}",
                  contentScale = ContentScale.Fit,
                  modifier = Modifier.fillMaxSize(),
                )
                Surface(
                  shape = MaterialTheme.shapes.small,
                  color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                  modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                ) {
                  Text(
                    text = "Pg ${index + 1}/${pages.size}",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
              Spacer(modifier = Modifier.height(4.dp))
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                if (pages.size > 1) {
                  IconButton(
                    onClick = { onMovePage(index, index - 1) },
                    enabled = index > 0,
                    modifier = Modifier.size(48.dp).testTag("move_page_left_$index"),
                  ) {
                    Icon(
                      Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                      contentDescription = "Move page earlier",
                      modifier = Modifier.size(20.dp),
                    )
                  }
                  IconButton(
                    onClick = { onMovePage(index, index + 1) },
                    enabled = index < pages.lastIndex,
                    modifier = Modifier.size(48.dp).testTag("move_page_right_$index"),
                  ) {
                    Icon(
                      Icons.AutoMirrored.Filled.KeyboardArrowRight,
                      contentDescription = "Move page later",
                      modifier = Modifier.size(20.dp),
                    )
                  }
                }
                IconButton(
                  onClick = { onRotatePage(index) },
                  modifier = Modifier.size(48.dp).testTag("rotate_page_$index"),
                ) {
                  Icon(
                    Icons.Default.RotateRight,
                    contentDescription = "Rotate page 90 degrees",
                    modifier = Modifier.size(20.dp),
                  )
                }
                IconButton(
                  onClick = { onRemovePage(index) },
                  modifier = Modifier.size(48.dp).testTag("remove_page_$index"),
                ) {
                  Icon(
                    Icons.Default.Delete,
                    contentDescription = "Remove page",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
            }
          }
        }
      }

      if (appendTargetPdf == null && pages.size > 1 && outputFormat != ScanOutputFormat.PDF) {
        Surface(
          shape = MaterialTheme.shapes.small,
          color = MaterialTheme.colorScheme.tertiaryContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "${outputFormat.label} saves only Page 1. Switch to PDF to save all ${pages.size} pages.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onTertiaryContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = onSwitchToPdf,
              modifier = Modifier.testTag("switch_to_pdf_button"),
            ) {
              Text("Use PDF")
            }
          }
        }
      }

      if (appendTargetPdf == null) {
        OutlinedTextField(
          value = documentTitle,
          onValueChange = onTitleChange,
          label = { Text("Document Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("document_title_input"),
        )
      }

      FilledTonalButton(
        onClick = onAddAnotherPage,
        enabled = !isScanning && !isSaving,
        modifier = Modifier.fillMaxWidth().testTag("add_next_page_button"),
      ) {
        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          when {
            isScanning -> "Scanning next page..."
            isConnected -> "Add Another Page via DS-70"
            else -> "Connect DS-70 to Add Next Page"
          }
        )
      }

      Button(
        onClick = onSaveBatch,
        enabled = !isSaving && !isScanning,
        modifier = Modifier.fillMaxWidth().testTag("save_document_button"),
      ) {
        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text =
            when {
              isSaving && appendTargetPdf != null -> "Merging into PDF..."
              isSaving -> "Saving ${outputFormat.label}..."
              appendTargetPdf != null ->
                "Add ${pages.size} Page${if (pages.size == 1) "" else "s"} to '${appendTargetPdf.title}'"
              customSaveFolderLabel.isNotBlank() ->
                "Save ${outputFormat.label} to '$customSaveFolderLabel' (${pages.size} pg)"
              else ->
                "Save as ${outputFormat.label} (${pages.size} page${if (pages.size == 1) "" else "s"})"
            },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      OutlinedButton(
        onClick = onSaveToCustomLocation,
        enabled = !isSaving && !isScanning,
        modifier = Modifier.fillMaxWidth().testTag("save_to_custom_location_button"),
      ) {
        Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text =
            if (appendTargetPdf != null) "Save Updated PDF to Custom Location..."
            else "Save to Custom Location...",
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun ScanSettingsCard(
  uiState: Ds70UiState,
  onSelectDpi: (ScanDpi) -> Unit,
  onSelectColorMode: (ScanColorMode) -> Unit,
  onSelectPageSize: (ScanPageSize) -> Unit,
  onSelectOutputFormat: (ScanOutputFormat) -> Unit,
  onToggleAutoEnhance: (Boolean) -> Unit,
  onChooseCustomSaveFolder: () -> Unit,
  onClearCustomSaveFolder: () -> Unit,
) {
  val settings = uiState.settings
  Card(
    modifier = Modifier.fillMaxWidth().testTag("scan_settings_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text("DS-70 Scan Settings", style = MaterialTheme.typography.titleMedium)

      SettingChipRow(
        label = "Resolution",
        items = ScanDpi.entries,
        selected = settings.dpi,
        itemLabel = { it.shortLabel },
        onSelect = onSelectDpi,
      )

      SettingChipRow(
        label = "Color Mode",
        items = ScanColorMode.entries,
        selected = settings.colorMode,
        itemLabel = { it.label },
        onSelect = onSelectColorMode,
      )

      SettingChipRow(
        label = "Paper Size",
        items = ScanPageSize.entries,
        selected = settings.pageSize,
        itemLabel = { it.label },
        onSelect = onSelectPageSize,
      )

      SettingChipRow(
        label = "Output Format",
        items = ScanOutputFormat.entries,
        selected = settings.outputFormat,
        itemLabel = { it.label },
        onSelect = onSelectOutputFormat,
      )

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Default.FolderOpen,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Column {
            Text("Default Save Location", style = MaterialTheme.typography.bodyMedium)
            Text(
              text =
                if (settings.customSaveFolderLabel.isNotBlank())
                  "App Library + ${settings.customSaveFolderLabel}"
                else "App Library only (tap Choose Folder for custom directory)",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          if (settings.customSaveFolderUri.isNotBlank()) {
            IconButton(
              onClick = onClearCustomSaveFolder,
              modifier = Modifier.size(48.dp).testTag("clear_save_folder_button"),
            ) {
              Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Reset save location to App Library only",
              )
            }
          }
          FilledTonalButton(
            onClick = onChooseCustomSaveFolder,
            modifier = Modifier.testTag("choose_save_folder_button"),
          ) {
            Text(if (settings.customSaveFolderUri.isNotBlank()) "Change" else "Choose Folder")
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Default.AutoFixHigh,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Column {
            Text("Enhance Document Contrast", style = MaterialTheme.typography.bodyMedium)
            Text(
              text = "Sharpen text and brighten paper background",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Switch(
          checked = settings.autoEnhance,
          onCheckedChange = onToggleAutoEnhance,
          modifier = Modifier.testTag("auto_enhance_switch"),
        )
      }
    }
  }
}

@Composable
private fun <T> SettingChipRow(
  label: String,
  items: List<T>,
  selected: T,
  itemLabel: (T) -> String,
  onSelect: (T) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      items.forEach { item ->
        FilterChip(
          selected = item == selected,
          onClick = { onSelect(item) },
          label = { Text(itemLabel(item)) },
        )
      }
    }
  }
}

private data class Quadruple<A, B, C, D>(
  val first: A,
  val second: B,
  val third: C,
  val fourth: D,
)
