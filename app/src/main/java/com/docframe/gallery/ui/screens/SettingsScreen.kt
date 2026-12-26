package com.docframe.gallery.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.docframe.gallery.R
import com.docframe.gallery.data.saf.SafConstants
import com.docframe.gallery.domain.model.ConnectionStatus
import com.docframe.gallery.domain.model.FolderConnection
import com.docframe.gallery.domain.model.PhotoSource
import com.docframe.gallery.domain.model.SyncMode
import com.docframe.gallery.ui.components.OemPickerGuideDialog
import com.docframe.gallery.ui.components.SyncModeCard
import com.docframe.gallery.ui.components.WhatsAppAutoDownloadTipCard
import com.docframe.gallery.ui.viewmodel.SettingsViewModel
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingSource by remember { mutableStateOf(PhotoSource.STANDARD) }
    var guideSource by remember { mutableStateOf<PhotoSource?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshCacheSize()
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.connectFolder(pendingSource, uri)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    fun launchPicker(source: PhotoSource) {
        pendingSource = source
        folderPickerLauncher.launch(SafConstants.createOpenDocumentTreeIntent(source))
    }

    guideSource?.let { source ->
        OemPickerGuideDialog(
            source = source,
            onDismiss = { guideSource = null },
            onOpenPicker = { launchPicker(source) }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Settings") }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionHeader("Connected Folders")

            for (source in listOf(PhotoSource.STANDARD, PhotoSource.BUSINESS)) {
                val connection = state.folderStates[source] ?: FolderConnection(source)
                FolderSettingsRow(
                    connection = connection,
                    onConnect = { launchPicker(source) },
                    onDisconnect = { viewModel.disconnectFolder(source) },
                    onHelp = { guideSource = source }
                )
            }

            if (state.preferences.hasConnectedRealFolder) {
                val lastScan = state.preferences.lastScanTimestamp
                OutlinedButton(
                    onClick = viewModel::triggerManualSync,
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Sync,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(18.dp)
                    )
                    Text(
                        if (lastScan > 0L) {
                            "Scan Now (last: ${
                                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(lastScan))
                            })"
                        } else {
                            "Scan Folders Now"
                        }
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            SectionHeader("Background Sync Mode")

            SyncModeCard(
                mode = SyncMode.AUTO_SAVE,
                badge = "Hands-free",
                selected = state.preferences.syncMode == SyncMode.AUTO_SAVE,
                onSelect = { viewModel.setSyncMode(SyncMode.AUTO_SAVE) }
            )

            SyncModeCard(
                mode = SyncMode.QUICK_SAVE_NOTIFICATION,
                selected = state.preferences.syncMode == SyncMode.QUICK_SAVE_NOTIFICATION,
                onSelect = {
                    viewModel.setSyncMode(SyncMode.QUICK_SAVE_NOTIFICATION)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            notificationPermissionLauncher.launch(
                                Manifest.permission.POST_NOTIFICATIONS
                            )
                        }
                    }
                }
            )

            SyncModeCard(
                mode = SyncMode.MANUAL,
                selected = state.preferences.syncMode == SyncMode.MANUAL,
                onSelect = { viewModel.setSyncMode(SyncMode.MANUAL) }
            )

            WhatsAppAutoDownloadTipCard()

            Spacer(Modifier.height(4.dp))
            SectionHeader("Storage & Demo")

            // Thumbnail cache row
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Thumbnail cache",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = Formatter.formatShortFileSize(context, state.cacheSizeBytes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = viewModel::clearThumbnailCache,
                        enabled = !state.isBusy
                    ) {
                        Text("Clear Cache")
                    }
                }
            }

            // Sample Demo Photos toggle
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Collections,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sample Demo Photos",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Include bundled sample images to preview gallery & saving.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.preferences.demoModeEnabled,
                        onCheckedChange = viewModel::toggleDemoMode,
                        enabled = !state.isBusy
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            SectionHeader("About & Privacy")

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenPrivacyPolicy),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PrivacyTip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Privacy Policy",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "100% on-device • Zero servers • No tracking",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = "Export album: Pictures/DocPhotoGallery\n${stringResource(R.string.disclaimer_short)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun FolderSettingsRow(
    connection: FolderConnection,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onHelp: () -> Unit
) {
    val statusText = when (connection.status) {
        ConnectionStatus.CONNECTED -> "Connected (read-only)"
        ConnectionStatus.PERMISSION_REVOKED -> "Permission revoked — reconnect"
        ConnectionStatus.NOT_CONNECTED -> "Not connected"
    }
    val statusColor = when (connection.status) {
        ConnectionStatus.CONNECTED -> MaterialTheme.colorScheme.tertiary
        ConnectionStatus.PERMISSION_REVOKED -> MaterialTheme.colorScheme.error
        ConnectionStatus.NOT_CONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = statusColor
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = connection.source.label,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor
                    )
                }
                IconButton(onClick = onHelp) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.HelpOutline,
                        contentDescription = "Picker path guide",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (connection.status != ConnectionStatus.NOT_CONNECTED) {
                    TextButton(onClick = onDisconnect) {
                        Text("Disconnect", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onConnect) {
                    Text(
                        when (connection.status) {
                            ConnectionStatus.NOT_CONNECTED -> "Connect"
                            ConnectionStatus.PERMISSION_REVOKED -> "Reconnect"
                            ConnectionStatus.CONNECTED -> "Change Folder"
                        }
                    )
                }
            }
        }
    }
}
