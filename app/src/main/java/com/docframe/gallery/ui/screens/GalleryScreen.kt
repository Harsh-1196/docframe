package com.docframe.gallery.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import com.docframe.gallery.data.image.SafPhotoThumbnail
import com.docframe.gallery.data.saf.SafConstants
import com.docframe.gallery.domain.model.DocumentPhoto
import com.docframe.gallery.domain.model.PhotoSource
import com.docframe.gallery.domain.model.SaveStatusFilter
import com.docframe.gallery.domain.model.SourceFilter
import com.docframe.gallery.ui.viewmodel.GalleryViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

private val TileShape = RoundedCornerShape(8.dp)
private val BadgeShape = RoundedCornerShape(5.dp)
private val SavedOverlayColor = Color(0xFF1E6A63)
private val BadgeOverlayColor = Color.Black.copy(alpha = 0.62f)
private val UnselectedCheckBgColor = Color.Black.copy(alpha = 0.45f)
private const val PREFETCH_AHEAD_COUNT = 12
private const val PREFETCH_IDLE_DELAY_MS = 150L
private const val TILE_MAX_PX = 256

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    viewModel: GalleryViewModel,
    onOpenPhoto: (index: Int) -> Unit,
    onOpenSettings: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingReconnectSource by remember { mutableStateOf(PhotoSource.STANDARD) }
    var pendingLegacySaveAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(Unit) {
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
            viewModel.connectFolder(pendingReconnectSource, uri)
        }
    }

    val legacyWritePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingLegacySaveAction
        pendingLegacySaveAction = null
        if (granted) {
            action?.invoke()
        }
    }

    fun runWithStoragePermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            action()
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                action()
            } else {
                pendingLegacySaveAction = action
                legacyWritePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    fun launchFolderPicker(source: PhotoSource) {
        pendingReconnectSource = source
        folderPickerLauncher.launch(SafConstants.createOpenDocumentTreeIntent(source))
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (state.isMultiSelectActive) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    navigationIcon = {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Outlined.Close, contentDescription = "Cancel selection")
                        }
                    },
                    title = {
                        Text(
                            text = "${state.selectedKeys.size} selected",
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    actions = {
                        IconButton(onClick = viewModel::selectAllVisible) {
                            Icon(Icons.Outlined.SelectAll, contentDescription = "Select all")
                        }
                        IconButton(onClick = { runWithStoragePermission(viewModel::saveSelected) }) {
                            Icon(Icons.Outlined.SaveAlt, contentDescription = "Save selected")
                        }
                    }
                )
            } else {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    title = {
                        Column {
                            Text(
                                text = "DocFrame",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${state.allCount} photos • ${state.unsavedCount} unsaved",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.refreshFolders(silentIfNoFolders = false) },
                            enabled = !state.isScanning
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Scan folders")
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            val export = state.exportProgress
            if (export.isRunning) {
                ExtendedFloatingActionButton(
                    onClick = {},
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    },
                    text = {
                        Text("Saving ${export.completed} / ${export.total}")
                    }
                )
            } else if (state.isMultiSelectActive) {
                ExtendedFloatingActionButton(
                    onClick = { runWithStoragePermission(viewModel::saveSelected) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Outlined.SaveAlt, contentDescription = null) },
                    text = { Text("Save Selected (${state.selectedKeys.size})") }
                )
            } else if (state.unsavedCount > 0) {
                ExtendedFloatingActionButton(
                    onClick = { runWithStoragePermission(viewModel::saveAllUnsaved) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Outlined.SaveAlt, contentDescription = null) },
                    text = { Text("Save All Unsaved (${state.unsavedCount})") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedVisibility(visible = state.isScanning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Revoked permission recovery banner
            state.revokedSources.forEach { revokedSource ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = "${revokedSource.label} access was revoked.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { launchFolderPicker(revokedSource) }) {
                            Text("Reconnect Folder")
                        }
                    }
                }
            }

            // Demo Mode banner
            if (state.demoModeEnabled) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Collections,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Viewing Sample Photos (Demo Mode)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::disableDemoMode) {
                            Text("Exit")
                        }
                    }
                }
            }

            // Filter rows (Save status + Source)
            if (state.allCount > 0 || state.hasAnyConnectedFolder) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SaveStatusFilter.entries.forEach { filter ->
                            val count = when (filter) {
                                SaveStatusFilter.ALL -> state.allCount
                                SaveStatusFilter.UNSAVED -> state.unsavedCount
                                SaveStatusFilter.SAVED -> state.savedCount
                            }
                            FilterChip(
                                selected = state.statusFilter == filter,
                                onClick = { viewModel.setStatusFilter(filter) },
                                label = { Text("${filter.label} ($count)") }
                            )
                        }
                    }

                    val showSourceFilters =
                        state.folderStates[PhotoSource.BUSINESS]?.isConnected == true ||
                            state.allPhotos.any { it.source == PhotoSource.BUSINESS }

                    LaunchedEffect(showSourceFilters) {
                        if (!showSourceFilters && state.sourceFilter != SourceFilter.ALL) {
                            viewModel.setSourceFilter(SourceFilter.ALL)
                        }
                    }

                    if (showSourceFilters) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SourceFilter.entries.forEach { filter ->
                                FilterChip(
                                    selected = state.sourceFilter == filter,
                                    onClick = { viewModel.setSourceFilter(filter) },
                                    label = { Text(filter.label) }
                                )
                            }
                        }
                    }
                }
            }

            if (state.photos.isEmpty()) {
                EmptyGalleryState(
                    hasConnectedFolder = state.hasAnyConnectedFolder,
                    hasAnyPhotos = state.allCount > 0,
                    onConnectFolder = { launchFolderPicker(PhotoSource.STANDARD) },
                    onTryDemoPhotos = viewModel::enableDemoMode,
                    onResetFilters = {
                        viewModel.setStatusFilter(SaveStatusFilter.ALL)
                        viewModel.setSourceFilter(SourceFilter.ALL)
                    }
                )
            } else {
                val gridState = rememberLazyGridState()
                val imageLoader = remember(context) { SingletonImageLoader.get(context) }
                val configuration = LocalConfiguration.current
                val density = LocalDensity.current
                val tilePx = remember(configuration.screenWidthDp, density) {
                    val cols = (configuration.screenWidthDp / 112).coerceAtLeast(3)
                    val approxPx = with(density) { (configuration.screenWidthDp.dp / cols).roundToPx() }
                    approxPx.coerceIn(144, TILE_MAX_PX)
                }

                // Scroll-aware cancellable prefetcher:
                // Never competes with visible tiles during active scrolling; cancels stale prefetches immediately.
                LaunchedEffect(gridState, state.photos, tilePx) {
                    val photosSnapshot = state.photos
                    val activePrefetches = mutableListOf<Disposable>()
                    try {
                        snapshotFlow {
                            val visible = gridState.layoutInfo.visibleItemsInfo
                            val range = if (visible.isEmpty()) 0 to -1
                            else visible.first().index to visible.last().index
                            gridState.isScrollInProgress to range
                        }
                            .distinctUntilChanged()
                            .collectLatest { (isScrolling, range) ->
                                // Cancel any stale off-screen prefetches immediately
                                activePrefetches.forEach { it.dispose() }
                                activePrefetches.clear()

                                val lastVisible = range.second
                                if (isScrolling || lastVisible < 0 || photosSnapshot.isEmpty()) {
                                    return@collectLatest
                                }

                                // Wait briefly until scrolling has truly settled
                                delay(PREFETCH_IDLE_DELAY_MS)

                                val memCache = imageLoader.memoryCache
                                val startAhead = (lastVisible + 1).coerceAtLeast(0)
                                val endAhead = (lastVisible + PREFETCH_AHEAD_COUNT)
                                    .coerceAtMost(photosSnapshot.lastIndex)

                                for (i in startAhead..endAhead) {
                                    val p = photosSnapshot[i]
                                    val key = SafPhotoThumbnail.cacheKeyFor(p.documentId, p.lastModified)
                                    if (memCache?.get(MemoryCache.Key(key)) != null) continue

                                    val prefetchRequest = ImageRequest.Builder(context)
                                        .data(
                                            SafPhotoThumbnail(
                                                documentUri = p.documentUri,
                                                documentId = p.documentId,
                                                lastModified = p.lastModified,
                                                supportsThumbnail = p.supportsThumbnail,
                                                mimeType = p.mimeType
                                            )
                                        )
                                        .memoryCacheKey(key)
                                        .diskCacheKey(key)
                                        .size(Size(tilePx, tilePx))
                                        .crossfade(false)
                                        .build()
                                    activePrefetches.add(imageLoader.enqueue(prefetchRequest))
                                }
                            }
                    } finally {
                        activePrefetches.forEach { it.dispose() }
                        activePrefetches.clear()
                    }
                }

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(
                        start = 8.dp,
                        end = 8.dp,
                        top = 4.dp,
                        bottom = 96.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = state.photos,
                        key = { _, photo -> photo.stableKey },
                        contentType = { _, _ -> "photo_tile" }
                    ) { index, photo ->
                        val isSelected = photo.stableKey in state.selectedKeys
                        val onTileClick = remember(photo.stableKey, index, state.isMultiSelectActive) {
                            {
                                if (state.isMultiSelectActive) {
                                    viewModel.toggleSelection(photo.stableKey)
                                } else {
                                    onOpenPhoto(index)
                                }
                            }
                        }
                        val onTileLongClick = remember(photo.stableKey) {
                            { viewModel.toggleSelection(photo.stableKey) }
                        }
                        PhotoGridTile(
                            photo = photo,
                            tilePx = tilePx,
                            isSelected = isSelected,
                            isMultiSelectActive = state.isMultiSelectActive,
                            onClick = onTileClick,
                            onLongClick = onTileLongClick
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoGridTile(
    photo: DocumentPhoto,
    tilePx: Int,
    isSelected: Boolean,
    isMultiSelectActive: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val thumbKey = remember(photo.documentId, photo.lastModified) {
        SafPhotoThumbnail.cacheKeyFor(photo.documentId, photo.lastModified)
    }
    val request = remember(photo.documentUri, thumbKey, photo.supportsThumbnail, tilePx) {
        ImageRequest.Builder(context)
            .data(
                SafPhotoThumbnail(
                    documentUri = photo.documentUri,
                    documentId = photo.documentId,
                    lastModified = photo.lastModified,
                    supportsThumbnail = photo.supportsThumbnail,
                    mimeType = photo.mimeType
                )
            )
            .memoryCacheKey(thumbKey)
            .diskCacheKey(thumbKey)
            .size(Size(tilePx, tilePx))
            .crossfade(false)
            .build()
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(TileShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(
                if (isSelected) {
                    Modifier.border(
                        width = 3.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = TileShape
                    )
                } else {
                    Modifier
                }
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        AsyncImage(
            model = request,
            contentDescription = photo.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
            )
        }

        // Lightweight badge Box (avoids nested Surface/LocalContentColor overhead per tile)
        if (photo.source != PhotoSource.STANDARD) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .background(BadgeOverlayColor, BadgeShape)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = if (photo.source == PhotoSource.BUSINESS) "BIZ" else "DEMO",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White
                )
            }
        }

        // Saved indicator (bottom-right)
        if (photo.isSaved) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(SavedOverlayColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "Saved to Gallery",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        // Selection checkmark overlay (top-right)
        if (isMultiSelectActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else UnselectedCheckBgColor
                    )
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyGalleryState(
    hasConnectedFolder: Boolean,
    hasAnyPhotos: Boolean,
    onConnectFolder: () -> Unit,
    onTryDemoPhotos: () -> Unit,
    onResetFilters: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(30.dp)
                )
            }

            if (hasAnyPhotos) {
                Text(
                    text = "No photos match these filters",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                TextButton(onClick = onResetFilters) {
                    Text("Show all photos")
                }
            } else if (hasConnectedFolder) {
                Text(
                    text = "No document photos found yet",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Photos sent as Documents will appear here automatically once downloaded.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                OutlinedButton(onClick = onTryDemoPhotos) {
                    Text("Try with Sample Photos")
                }
            } else {
                Text(
                    text = "Connect a Documents folder to start",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Or test the full gallery, zoom viewer, and save flow right away with sample photos.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Button(onClick = onConnectFolder) {
                    Text("Connect Folder")
                }
                OutlinedButton(onClick = onTryDemoPhotos) {
                    Text("Try with Sample Photos")
                }
            }
        }
    }
}
