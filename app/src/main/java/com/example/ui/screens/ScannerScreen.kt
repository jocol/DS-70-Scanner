package com.example.ui.screens

import android.graphics.Bitmap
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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LinkOff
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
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
  onRemovePage: (Int) -> Unit,
  onClearBatch: () -> Unit,
  onSaveBatch: (String) -> Unit,
  onSelectDpi: (ScanDpi) -> Unit,
  onSelectColorMode: (ScanColorMode) -> Unit,
  onSelectPageSize: (ScanPageSize) -> Unit,
  onSelectOutputFormat: (ScanOutputFormat) -> Unit,
  onToggleAutoEnhance: (Boolean) -> Unit,
  onToggleAutoConnect: (Boolean) -> Unit,
  onOpenErrorLog: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val scrollState = rememberScrollState()
  var documentTitle by remember(uiState.batchPages.size) {
    val stamp = SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(Date())
    mutableStateOf("DS70_Scan_$stamp")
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

    // Scan Capture Action Card
    ScanActionCard(
      uiState = uiState,
      onScanPage = onScanPage,
      onConnectDefault = { onConnectDevice(uiState.detectedDevices.firstOrNull()) },
    )

    // Active Multi-Page Scan Batch (if pages scanned)
    if (uiState.batchPages.isNotEmpty()) {
      BatchPreviewCard(
        pages = uiState.batchPages,
        outputFormat = uiState.settings.outputFormat,
        documentTitle = documentTitle,
        isSaving = uiState.isSavingBatch,
        onTitleChange = { documentTitle = it },
        onRotatePage = onRotatePage,
        onRemovePage = onRemovePage,
        onClearBatch = onClearBatch,
        onSaveBatch = { onSaveBatch(documentTitle) },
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
private fun BatchPreviewCard(
  pages: List<Bitmap>,
  outputFormat: ScanOutputFormat,
  documentTitle: String,
  isSaving: Boolean,
  onTitleChange: (String) -> Unit,
  onRotatePage: (Int) -> Unit,
  onRemovePage: (Int) -> Unit,
  onClearBatch: () -> Unit,
  onSaveBatch: () -> Unit,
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
          text = "Scanned Pages (${pages.size})",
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
            modifier = Modifier.width(150.dp),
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
              }
              Spacer(modifier = Modifier.height(6.dp))
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text("Page ${index + 1}", style = MaterialTheme.typography.labelSmall)
                Row {
                  IconButton(
                    onClick = { onRotatePage(index) },
                    modifier = Modifier.size(32.dp),
                  ) {
                    Icon(
                      Icons.Default.RotateRight,
                      contentDescription = "Rotate page 90 degrees",
                      modifier = Modifier.size(18.dp),
                    )
                  }
                  IconButton(
                    onClick = { onRemovePage(index) },
                    modifier = Modifier.size(32.dp),
                  ) {
                    Icon(
                      Icons.Default.Delete,
                      contentDescription = "Remove page",
                      tint = MaterialTheme.colorScheme.error,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }

      OutlinedTextField(
        value = documentTitle,
        onValueChange = onTitleChange,
        label = { Text("Document Name") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("document_title_input"),
      )

      Button(
        onClick = onSaveBatch,
        enabled = !isSaving,
        modifier = Modifier.fillMaxWidth().testTag("save_document_button"),
      ) {
        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          if (isSaving) "Saving ${outputFormat.label}..."
          else "Save as ${outputFormat.label} (${pages.size} page${if (pages.size == 1) "" else "s"})"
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
