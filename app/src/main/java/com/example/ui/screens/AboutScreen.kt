package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ui.Ds70UiState
import com.example.ui.components.MetricTile
import com.example.usb.UsbConnectionState

@Composable
fun AboutScreen(
  uiState: Ds70UiState,
  onRunUsbDiagnostics: () -> Unit,
  onOpenErrorLog: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val scrollState = rememberScrollState()
  val connectedLabel =
    when (val st = uiState.usbState) {
      is UsbConnectionState.Connected -> "${st.device.productName} (${st.device.vidPidLabel})"
      is UsbConnectionState.Scanning -> "${st.device.productName} (Scanning)"
      else -> "Not connected"
    }

  Column(
    modifier = modifier.fillMaxSize().verticalScroll(scrollState).padding(horizontal = 16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Spacer(modifier = Modifier.height(4.dp))

    Text(
      text = stringResource(R.string.about_title),
      style = MaterialTheme.typography.headlineMedium,
    )

    // Hero Banner Card with generated DS-70 illustration
    Card(
      modifier = Modifier.fillMaxWidth(),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    ) {
      Box(modifier = Modifier.fillMaxWidth().height(190.dp).clip(MaterialTheme.shapes.medium)) {
        Image(
          painter = painterResource(id = R.drawable.img_ds70_banner_1796872073229),
          contentDescription = "Epson WorkForce DS-70 portable USB document scanner",
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier =
            Modifier.fillMaxSize()
              .background(
                Brush.verticalGradient(
                  colors =
                    listOf(
                      Color.Transparent,
                      Color.Black.copy(alpha = 0.35f),
                      Color.Black.copy(alpha = 0.85f),
                    )
                )
              )
        )
        Column(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
          Text(
            text = "Epson WorkForce DS-70 USB Utility",
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
          )
          Text(
            text = "Android USB Host (OTG) • ESC/I-2 Sheet-Fed Capture • No Camera",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.85f),
          )
        }
      }
    }

    // Application & Build Identity
    InfoSectionCard(icon = Icons.Default.Memory, title = "Application & Build Info") {
      InfoKeyValueRow("Application", stringResource(R.string.app_name))
      InfoKeyValueRow("Version", "${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
      InfoKeyValueRow("Package ID", BuildConfig.APPLICATION_ID)
      InfoKeyValueRow("Capture Mode", "USB Host Only (Camera Disabled)")
      InfoKeyValueRow(
        "USB Host Feature",
        if (uiState.isUsbHostSupported) "Supported" else "Not Supported",
      )
      InfoKeyValueRow("Active Scanner", connectedLabel)
    }

    // Hardware & Protocol Spec
    InfoSectionCard(
      icon = Icons.Default.DocumentScanner,
      title = "Epson DS-70 Hardware Specifications",
    ) {
      InfoKeyValueRow("Target Device", "Epson WorkForce DS-70 (Simplex Sheet-Fed)")
      InfoKeyValueRow("USB Identifiers", "VID 0x04B8 (Seiko Epson) • PID 0x016B")
      InfoKeyValueRow("Transport / Protocol", "USB 2.0 Bulk IN/OUT • ESC/I-2 Commands")
      InfoKeyValueRow("Optical Sensor", "Color CIS • 150 / 300 / 600 DPI")
      InfoKeyValueRow("Output Formats", "Multi-Page PDF, JPEG, PNG")
    }

    // Local Storage & Error Diagnostics
    InfoSectionCard(icon = Icons.Default.Storage, title = "Local Storage & Error Telemetry") {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        MetricTile(
          label = "Saved Scans",
          value = uiState.totalScanCount.toString(),
          modifier = Modifier.weight(1f),
        )
        MetricTile(
          label = "Logged Errors",
          value = uiState.totalErrorCount.toString(),
          modifier = Modifier.weight(1f),
          accentColor =
            if (uiState.unresolvedErrorCount > 0) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.secondary,
        )
      }
      Spacer(modifier = Modifier.height(4.dp))
      InfoKeyValueRow("Database Engine", "Room SQLite (ds70_scanner.db)")
      InfoKeyValueRow("Preferences Engine", "Jetpack DataStore (ds70_prefs)")
      InfoKeyValueRow("Document Folder", "App Private Files (/files/scans/)")
      Spacer(modifier = Modifier.height(8.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = onRunUsbDiagnostics,
          modifier = Modifier.weight(1f).testTag("about_usb_diagnostic_button"),
        ) {
          Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("USB Check")
        }
        Button(
          onClick = onOpenErrorLog,
          modifier = Modifier.weight(1f).testTag("about_open_error_log_button"),
        ) {
          Text("Open Error Log")
        }
      }
    }

    // Privacy Note
    InfoSectionCard(icon = Icons.Default.Security, title = "On-Device Privacy & Permissions") {
      Text(
        text = stringResource(R.string.about_privacy_note),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    Spacer(modifier = Modifier.height(12.dp))
  }
}

@Composable
private fun InfoSectionCard(
  icon: ImageVector,
  title: String,
  content: @Composable () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text = title, style = MaterialTheme.typography.titleMedium)
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
      content()
    }
  }
}

@Composable
private fun InfoKeyValueRow(key: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.Top,
  ) {
    Text(
      text = key,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.weight(0.42f),
    )
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(0.58f),
    )
  }
}
