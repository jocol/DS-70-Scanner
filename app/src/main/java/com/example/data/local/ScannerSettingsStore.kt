package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.usb.ScanColorMode
import com.example.usb.ScanDpi
import com.example.usb.ScanOutputFormat
import com.example.usb.ScanPageSize
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ds70_prefs")

data class ScannerSettings(
  val dpi: ScanDpi = ScanDpi.DPI_300,
  val colorMode: ScanColorMode = ScanColorMode.COLOR,
  val pageSize: ScanPageSize = ScanPageSize.AUTO,
  val outputFormat: ScanOutputFormat = ScanOutputFormat.PDF,
  val autoEnhance: Boolean = true,
  val autoConnectOnAttach: Boolean = true,
  val customSaveFolderUri: String = "",
  val customSaveFolderLabel: String = "",
)

class ScannerSettingsStore(private val context: Context) {

  private object Keys {
    val DPI = stringPreferencesKey("scan_dpi")
    val COLOR_MODE = stringPreferencesKey("scan_color_mode")
    val PAGE_SIZE = stringPreferencesKey("scan_page_size")
    val OUTPUT_FORMAT = stringPreferencesKey("scan_output_format")
    val AUTO_ENHANCE = booleanPreferencesKey("auto_enhance")
    val AUTO_CONNECT = booleanPreferencesKey("auto_connect_on_attach")
    val CUSTOM_SAVE_FOLDER_URI = stringPreferencesKey("custom_save_folder_uri")
    val CUSTOM_SAVE_FOLDER_LABEL = stringPreferencesKey("custom_save_folder_label")
  }

  val settingsFlow: Flow<ScannerSettings> =
    context.dataStore.data
      .catch { exception ->
        if (exception is IOException) {
          emit(emptyPreferences())
        } else {
          throw exception
        }
      }
      .map { prefs ->
        ScannerSettings(
          dpi = enumValueOrDefault(prefs[Keys.DPI], ScanDpi.DPI_300),
          colorMode = enumValueOrDefault(prefs[Keys.COLOR_MODE], ScanColorMode.COLOR),
          pageSize = enumValueOrDefault(prefs[Keys.PAGE_SIZE], ScanPageSize.AUTO),
          outputFormat = enumValueOrDefault(prefs[Keys.OUTPUT_FORMAT], ScanOutputFormat.PDF),
          autoEnhance = prefs[Keys.AUTO_ENHANCE] ?: true,
          autoConnectOnAttach = prefs[Keys.AUTO_CONNECT] ?: true,
          customSaveFolderUri = prefs[Keys.CUSTOM_SAVE_FOLDER_URI].orEmpty(),
          customSaveFolderLabel = prefs[Keys.CUSTOM_SAVE_FOLDER_LABEL].orEmpty(),
        )
      }

  suspend fun updateSettings(transform: (ScannerSettings) -> ScannerSettings) {
    context.dataStore.edit { prefs ->
      val current =
        ScannerSettings(
          dpi = enumValueOrDefault(prefs[Keys.DPI], ScanDpi.DPI_300),
          colorMode = enumValueOrDefault(prefs[Keys.COLOR_MODE], ScanColorMode.COLOR),
          pageSize = enumValueOrDefault(prefs[Keys.PAGE_SIZE], ScanPageSize.AUTO),
          outputFormat = enumValueOrDefault(prefs[Keys.OUTPUT_FORMAT], ScanOutputFormat.PDF),
          autoEnhance = prefs[Keys.AUTO_ENHANCE] ?: true,
          autoConnectOnAttach = prefs[Keys.AUTO_CONNECT] ?: true,
          customSaveFolderUri = prefs[Keys.CUSTOM_SAVE_FOLDER_URI].orEmpty(),
          customSaveFolderLabel = prefs[Keys.CUSTOM_SAVE_FOLDER_LABEL].orEmpty(),
        )
      val next = transform(current)
      prefs[Keys.DPI] = next.dpi.name
      prefs[Keys.COLOR_MODE] = next.colorMode.name
      prefs[Keys.PAGE_SIZE] = next.pageSize.name
      prefs[Keys.OUTPUT_FORMAT] = next.outputFormat.name
      prefs[Keys.AUTO_ENHANCE] = next.autoEnhance
      prefs[Keys.AUTO_CONNECT] = next.autoConnectOnAttach
      prefs[Keys.CUSTOM_SAVE_FOLDER_URI] = next.customSaveFolderUri
      prefs[Keys.CUSTOM_SAVE_FOLDER_LABEL] = next.customSaveFolderLabel
    }
  }

  private inline fun <reified T : Enum<T>> enumValueOrDefault(raw: String?, default: T): T {
    if (raw == null) return default
    return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
  }
}
