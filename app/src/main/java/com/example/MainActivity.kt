package com.example

import android.content.Intent
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.Ds70App
import com.example.ui.Ds70ViewModel
import com.example.ui.theme.Ds70ScannerTheme

class MainActivity : ComponentActivity() {

  private val viewModel: Ds70ViewModel by viewModels {
    val app = application as Ds70Application
    Ds70ViewModel.Factory(app.repository, app.usbManager, app.exporter)
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val app = application as Ds70Application
    app.usbManager.register()
    handleUsbAttachIntent(intent)
    setContent { Ds70ScannerTheme { Ds70App(viewModel = viewModel) } }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleUsbAttachIntent(intent)
  }

  override fun onDestroy() {
    super.onDestroy()
    (application as Ds70Application).usbManager.unregister()
  }

  private fun handleUsbAttachIntent(intent: Intent?) {
    if (intent?.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
      viewModel.onUsbDeviceAttachedFromIntent()
    }
  }
}
