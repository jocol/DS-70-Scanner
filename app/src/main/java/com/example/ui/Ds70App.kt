package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.ui.navigation.AboutRoute
import com.example.ui.navigation.ErrorLogRoute
import com.example.ui.navigation.ScannerRoute
import com.example.ui.navigation.ScansRoute
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.ErrorLogScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.ScansScreen
import kotlinx.coroutines.launch

private data class TopLevelDestination(
  val route: Any,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
  val showErrorBadge: Boolean = false,
)

private val TopLevelDestinations =
  listOf(
    TopLevelDestination(
      route = ScannerRoute,
      labelRes = R.string.nav_scanner,
      selectedIcon = Icons.Filled.DocumentScanner,
      unselectedIcon = Icons.Outlined.DocumentScanner,
      testTag = "nav_scanner",
    ),
    TopLevelDestination(
      route = ScansRoute,
      labelRes = R.string.nav_scans,
      selectedIcon = Icons.Filled.FolderCopy,
      unselectedIcon = Icons.Outlined.FolderCopy,
      testTag = "nav_scans",
    ),
    TopLevelDestination(
      route = ErrorLogRoute,
      labelRes = R.string.nav_logs,
      selectedIcon = Icons.Filled.BugReport,
      unselectedIcon = Icons.Outlined.BugReport,
      testTag = "nav_errors",
      showErrorBadge = true,
    ),
    TopLevelDestination(
      route = AboutRoute,
      labelRes = R.string.nav_about,
      selectedIcon = Icons.Filled.Info,
      unselectedIcon = Icons.Outlined.Info,
      testTag = "nav_about",
    ),
  )

@Composable
fun Ds70App(viewModel: Ds70ViewModel) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val scans by viewModel.filteredScans.collectAsStateWithLifecycle()
  val scansSearchQuery by viewModel.scansSearchQuery.collectAsStateWithLifecycle()
  val scansFormatFilter by viewModel.scansFormatFilter.collectAsStateWithLifecycle()
  val errors by viewModel.filteredErrors.collectAsStateWithLifecycle()
  val severityFilter by viewModel.errorSeverityFilter.collectAsStateWithLifecycle()
  val categoryFilter by viewModel.errorCategoryFilter.collectAsStateWithLifecycle()
  val errorSearchQuery by viewModel.errorSearchQuery.collectAsStateWithLifecycle()

  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentDestination = backStackEntry?.destination
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  LaunchedEffect(Unit) {
    viewModel.snackbarMessages.collect { msg -> snackbarHostState.showSnackbar(msg) }
  }

  fun navigateTopLevel(route: Any) {
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavRail = maxWidth >= 700.dp

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      bottomBar = {
        if (!useNavRail) {
          NavigationBar {
            TopLevelDestinations.forEach { dest ->
              val selected =
                when (dest.route) {
                  is ScannerRoute -> currentDestination?.hasRoute<ScannerRoute>() == true
                  is ScansRoute -> currentDestination?.hasRoute<ScansRoute>() == true
                  is ErrorLogRoute -> currentDestination?.hasRoute<ErrorLogRoute>() == true
                  is AboutRoute -> currentDestination?.hasRoute<AboutRoute>() == true
                  else -> false
                }
              NavigationBarItem(
                selected = selected,
                onClick = { navigateTopLevel(dest.route) },
                modifier = Modifier.testTag(dest.testTag),
                icon = {
                  NavIconWithBadge(
                    icon = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    label = stringResource(dest.labelRes),
                    badgeCount = if (dest.showErrorBadge) uiState.unresolvedErrorCount else 0,
                  )
                },
                label = { Text(stringResource(dest.labelRes)) },
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (useNavRail) {
          NavigationRail(modifier = Modifier.fillMaxHeight()) {
            TopLevelDestinations.forEach { dest ->
              val selected =
                when (dest.route) {
                  is ScannerRoute -> currentDestination?.hasRoute<ScannerRoute>() == true
                  is ScansRoute -> currentDestination?.hasRoute<ScansRoute>() == true
                  is ErrorLogRoute -> currentDestination?.hasRoute<ErrorLogRoute>() == true
                  is AboutRoute -> currentDestination?.hasRoute<AboutRoute>() == true
                  else -> false
                }
              NavigationRailItem(
                selected = selected,
                onClick = { navigateTopLevel(dest.route) },
                modifier = Modifier.testTag(dest.testTag),
                icon = {
                  NavIconWithBadge(
                    icon = if (selected) dest.selectedIcon else dest.unselectedIcon,
                    label = stringResource(dest.labelRes),
                    badgeCount = if (dest.showErrorBadge) uiState.unresolvedErrorCount else 0,
                  )
                },
                label = { Text(stringResource(dest.labelRes)) },
              )
            }
          }
        }

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
          NavHost(
            navController = navController,
            startDestination = ScannerRoute,
            modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
          ) {
            composable<ScannerRoute> {
              ScannerScreen(
                uiState = uiState,
                onRefreshUsb = viewModel::refreshUsbDevices,
                onRequestPermission = viewModel::requestUsbPermission,
                onConnectDevice = viewModel::connectUsbDevice,
                onDisconnect = viewModel::disconnectUsb,
                onQueryStatus = viewModel::queryHardwareStatus,
                onScanPage = viewModel::scanPageFromDs70,
                onRotatePage = viewModel::rotateBatchPage,
                onMovePage = viewModel::moveBatchPage,
                onRemovePage = viewModel::removeBatchPage,
                onClearBatch = viewModel::clearBatchPages,
                onSaveBatch = viewModel::saveBatchAsDocument,
                onSaveBatchToUri = viewModel::saveBatchAsDocumentToUri,
                onStartAppendPdf = viewModel::startAddingPagesToPdf,
                onCancelAppendPdf = viewModel::cancelAppendTargetPdf,
                onSelectDpi = viewModel::updateDpi,
                onSelectColorMode = viewModel::updateColorMode,
                onSelectPageSize = viewModel::updatePageSize,
                onSelectOutputFormat = viewModel::updateOutputFormat,
                onToggleAutoEnhance = viewModel::updateAutoEnhance,
                onToggleAutoConnect = viewModel::updateAutoConnect,
                onSelectCustomSaveFolder = viewModel::setCustomSaveFolder,
                onClearCustomSaveFolder = viewModel::clearCustomSaveFolder,
                onOpenErrorLog = { navigateTopLevel(ErrorLogRoute) },
              )
            }

            composable<ScansRoute> {
              ScansScreen(
                scans = scans,
                searchQuery = scansSearchQuery,
                formatFilter = scansFormatFilter,
                onSearchQueryChange = viewModel::setScansSearchQuery,
                onFormatFilterChange = viewModel::setScansFormatFilter,
                onUpdateMetadata = viewModel::updateScanMetadata,
                onDeleteScan = viewModel::deleteScan,
                onClearAllScans = viewModel::clearAllScans,
                onExportScanToUri = viewModel::exportScanToUri,
                onBuildShareIntent = viewModel::buildShareIntent,
                onAddPagesToPdf = { record ->
                  viewModel.startAddingPagesToPdf(record)
                  navigateTopLevel(ScannerRoute)
                },
                onShowFeedback = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
              )
            }

            composable<ErrorLogRoute> {
              ErrorLogScreen(
                errors = errors,
                totalCount = uiState.totalErrorCount,
                unresolvedCount = uiState.unresolvedErrorCount,
                severityFilter = severityFilter,
                categoryFilter = categoryFilter,
                searchQuery = errorSearchQuery,
                onSeverityFilterChange = viewModel::setErrorSeverityFilter,
                onCategoryFilterChange = viewModel::setErrorCategoryFilter,
                onSearchQueryChange = viewModel::setErrorSearchQuery,
                onRunUsbDiagnostic = viewModel::runUsbDiagnostics,
                onToggleResolved = viewModel::setErrorResolved,
                onResolveAll = viewModel::resolveAllErrors,
                onDeleteError = viewModel::deleteError,
                onClearAllErrors = viewModel::clearAllErrors,
                onExportCsv = viewModel::exportErrorsToUri,
                onShowFeedback = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
              )
            }

            composable<AboutRoute> {
              AboutScreen(
                uiState = uiState,
                onRunUsbDiagnostics = viewModel::runUsbDiagnostics,
                onOpenErrorLog = { navigateTopLevel(ErrorLogRoute) },
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun NavIconWithBadge(icon: ImageVector, label: String, badgeCount: Int) {
  BadgedBox(
    badge = {
      if (badgeCount > 0) {
        Badge { Text(if (badgeCount > 99) "99+" else badgeCount.toString()) }
      }
    }
  ) {
    Icon(imageVector = icon, contentDescription = label)
  }
}
