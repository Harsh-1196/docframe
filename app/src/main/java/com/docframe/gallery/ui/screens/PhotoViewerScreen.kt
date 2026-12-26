package com.docframe.gallery.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import com.docframe.gallery.data.image.SafPhotoThumbnail
import com.docframe.gallery.domain.model.DocumentPhoto
import com.docframe.gallery.ui.components.SharePhotoHelper
import com.docframe.gallery.ui.viewmodel.GalleryViewModel
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun PhotoViewerScreen(
    viewModel: GalleryViewModel,
    initialIndex: Int,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val photos = state.photos
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showChrome by remember { mutableStateOf(true) }
    var pendingSavePhoto by remember { mutableStateOf<DocumentPhoto?>(null) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val legacyWritePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val photo = pendingSavePhoto
        pendingSavePhoto = null
        if (granted && photo != null) {
            viewModel.saveSinglePhoto(photo)
        }
    }

    fun saveWithPermissionCheck(photo: DocumentPhoto) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            viewModel.saveSinglePhoto(photo)
        } else {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                viewModel.saveSinglePhoto(photo)
            } else {
                pendingSavePhoto = photo
                legacyWritePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    if (photos.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "No photo available", color = Color.White)
        }
        return
    }

    val safeStart = initialIndex.coerceIn(0, photos.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeStart, pageCount = { photos.size })
    val currentPhoto = photos[pagerState.currentPage.coerceIn(0, photos.lastIndex)]
    var currentPageZoomed by remember { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage, photos) {
        currentPageZoomed = false
        val imageLoader = SingletonImageLoader.get(context)
        val adjacent = listOf(pagerState.currentPage - 1, pagerState.currentPage + 1)
        for (idx in adjacent) {
            val neighbor = photos.getOrNull(idx) ?: continue
            val parsed = Uri.parse(neighbor.documentUri)
            val data: Any = if (parsed.scheme.equals("file", ignoreCase = true)) {
                File(parsed.path ?: neighbor.documentUri)
            } else {
                parsed
            }
            val thumbKey = SafPhotoThumbnail.cacheKeyFor(neighbor.documentId, neighbor.lastModified)
            val req = ImageRequest.Builder(context)
                .data(data)
                .placeholderMemoryCacheKey(MemoryCache.Key(thumbKey))
                .size(Size(2048, 2048))
                .crossfade(false)
                .build()
            imageLoader.enqueue(req)
        }
    }

    Scaffold(
        containerColor = Color.Black,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !currentPageZoomed,
                key = { page -> photos[page].stableKey },
                modifier = Modifier.fillMaxSize()
            ) { page ->
                ZoomablePhotoPage(
                    photo = photos[page],
                    onToggleChrome = { showChrome = !showChrome },
                    onZoomStateChanged = { zoomed ->
                        if (page == pagerState.currentPage) {
                            currentPageZoomed = zoomed
                        }
                    }
                )
            }

            // Top overlay bar
            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentPhoto.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sizeText = if (currentPhoto.sizeBytes > 0L) {
                            Formatter.formatShortFileSize(context, currentPhoto.sizeBytes)
                        } else {
                            ""
                        }
                        val dateText = if (currentPhoto.lastModified > 0L) {
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                .format(Date(currentPhoto.lastModified))
                        } else {
                            ""
                        }
                        val meta = listOf(currentPhoto.source.label, sizeText, dateText)
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Bottom action bar (Share + Save)
            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { SharePhotoHelper.sharePhoto(context, currentPhoto) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text("Share")
                    }

                    Button(
                        onClick = { saveWithPermissionCheck(currentPhoto) },
                        modifier = Modifier.weight(1f),
                        colors = if (currentPhoto.isSaved) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = Color.White
                            )
                        } else {
                            ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF171C26)
                            )
                        }
                    ) {
                        Icon(
                            imageVector = if (currentPhoto.isSaved) {
                                Icons.Outlined.CheckCircle
                            } else {
                                Icons.Outlined.SaveAlt
                            },
                            contentDescription = null,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text(if (currentPhoto.isSaved) "Saved" else "Save to Gallery")
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomablePhotoPage(
    photo: DocumentPhoto,
    onToggleChrome: () -> Unit,
    onZoomStateChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var scale by remember(photo.stableKey) { mutableFloatStateOf(1f) }
    var offset by remember(photo.stableKey) { mutableStateOf(Offset.Zero) }

    val modelData = remember(photo.documentUri) {
        val parsed = Uri.parse(photo.documentUri)
        if (parsed.scheme.equals("file", ignoreCase = true)) {
            File(parsed.path ?: photo.documentUri)
        } else {
            parsed
        }
    }

    val thumbCacheKey = remember(photo.documentId, photo.lastModified) {
        MemoryCache.Key(SafPhotoThumbnail.cacheKeyFor(photo.documentId, photo.lastModified))
    }

    val imageRequest = remember(modelData, thumbCacheKey) {
        ImageRequest.Builder(context)
            .data(modelData)
            // Instant 0ms thumbnail placeholder while full-res 2048px image decodes
            .placeholderMemoryCacheKey(thumbCacheKey)
            .size(Size(2048, 2048))
            .crossfade(false)
            .build()
    }

    LaunchedEffect(scale) {
        onZoomStateChanged(scale > 1.02f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(photo.stableKey) {
                detectTapGestures(
                    onTap = { onToggleChrome() },
                    onDoubleTap = {
                        if (scale > 1.02f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            }
            .pointerInput(photo.stableKey) {
                // Only consume multi-touch pinch or single-finger pan when zoomed in,
                // so normal 1x horizontal swipes flow naturally to HorizontalPager.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()
                        val pointerCount = event.changes.count { it.pressed }

                        if (pointerCount >= 2 || scale > 1.02f) {
                            val newScale = (scale * zoomChange).coerceIn(1f, 4f)
                            val newOffset = if (newScale <= 1.02f) {
                                Offset.Zero
                            } else {
                                val maxOffsetX = (size.width * (newScale - 1f)) / 2f
                                val maxOffsetY = (size.height * (newScale - 1f)) / 2f
                                Offset(
                                    x = (offset.x + panChange.x).coerceIn(-maxOffsetX, maxOffsetX),
                                    y = (offset.y + panChange.y).coerceIn(-maxOffsetY, maxOffsetY)
                                )
                            }
                            scale = newScale
                            offset = newOffset
                            event.changes.forEach { change ->
                                if (change.positionChanged()) change.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = imageRequest,
            contentDescription = photo.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
        )
    }
}
