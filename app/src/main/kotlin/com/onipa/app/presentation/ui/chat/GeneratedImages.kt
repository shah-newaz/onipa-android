package com.onipa.app.presentation.ui.chat

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.onipa.app.R
import com.onipa.app.data.database.entity.GeneratedImage
import com.onipa.app.data.database.entity.GeneratedImageStatus
import com.onipa.app.data.image.GeneratedImageBitmaps
import com.onipa.app.data.image.GeneratedImageStore
import java.io.File
import kotlinx.coroutines.launch

private const val MAX_CHAT_IMAGE_PIXELS = 1440
private const val DOUBLE_TAP_ZOOM = 3f
private const val MIN_MAX_ZOOM = 4f

private sealed interface ImageLoad {
    data object Loading : ImageLoad
    data object Failed : ImageLoad
    data class Ready(val bitmap: Bitmap) : ImageLoad
}

private fun Bitmap?.toImageLoad(): ImageLoad = this?.let(ImageLoad::Ready) ?: ImageLoad.Failed

@Composable
internal fun GeneratedImageList(
    images: List<GeneratedImage>,
    isStreaming: Boolean,
    modifier: Modifier = Modifier
) {
    if (images.isEmpty()) return
    Column(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        images.forEach { image ->
            key(image.id) {
                when (image.status) {
                    GeneratedImageStatus.READY -> ReadyImage(image)

                    GeneratedImageStatus.GENERATING ->
                        if (isStreaming) {
                            ImagePlaceholder(stringResource(R.string.generated_image_in_progress), isLoading = true)
                        } else {
                            // The reply was stopped or cut off before the image arrived.
                            ImagePlaceholder(stringResource(R.string.generated_image_unfinished))
                        }

                    GeneratedImageStatus.FAILED -> ImagePlaceholder(stringResource(R.string.generated_image_failed))

                    GeneratedImageStatus.UNREADABLE -> ImagePlaceholder(stringResource(R.string.generated_image_unreadable))
                }
            }
        }
    }
}

@Composable
private fun ReadyImage(image: GeneratedImage) {
    val context = LocalContext.current
    val file = remember(image.fileName) { GeneratedImageStore(context).file(image.fileName) }
    val targetWidth = LocalWindowInfo.current.containerSize.width.coerceIn(1, MAX_CHAT_IMAGE_PIXELS)
    val load by produceState(
        initialValue = GeneratedImageBitmaps.cached(file, targetWidth)?.let(ImageLoad::Ready) ?: ImageLoad.Loading,
        file,
        targetWidth
    ) {
        value = GeneratedImageBitmaps.loadForChat(file, targetWidth).toImageLoad()
    }
    var isViewerOpen by rememberSaveable(image.fileName) { mutableStateOf(false) }

    if (load is ImageLoad.Failed) {
        ImagePlaceholder(stringResource(R.string.generated_image_unreadable))
        return
    }
    Box(
        modifier = Modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            // The size is known up front, so the chat does not jump when the picture appears.
            .aspectRatio((image.width.toFloat() / image.height.coerceAtLeast(1)).coerceIn(0.5f, 4f))
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        when (val current = load) {
            is ImageLoad.Ready -> Image(
                bitmap = remember(current.bitmap) { current.bitmap.asImageBitmap() },
                contentDescription = stringResource(R.string.generated_image),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        onClickLabel = stringResource(R.string.generated_image_open),
                        role = Role.Button
                    ) { isViewerOpen = true }
            )

            else -> CircularProgressIndicator(modifier = Modifier.size(32.dp))
        }
        DownloadButton(image.fileName, Modifier.align(Alignment.BottomEnd).padding(8.dp))
    }

    if (isViewerOpen) {
        GeneratedImageViewer(
            file = file,
            preview = (load as? ImageLoad.Ready)?.bitmap,
            onDismiss = { isViewerOpen = false }
        )
    }
}

@Composable
private fun ImagePlaceholder(message: String, isLoading: Boolean = false) {
    Column(
        modifier = Modifier
            .widthIn(max = 480.dp)
            .fillMaxWidth()
            .then(if (isLoading) Modifier.aspectRatio(1f) else Modifier)
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(32.dp))
        } else {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_image),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun DownloadButton(fileName: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSaving by remember { mutableStateOf(false) }
    OverlayButton(
        icon = ImageVector.vectorResource(R.drawable.ic_download),
        label = stringResource(R.string.generated_image_download),
        enabled = !isSaving,
        modifier = modifier
    ) {
        isSaving = true
        scope.launch {
            val isSaved = GeneratedImageStore(context).saveToGallery(fileName)
            isSaving = false
            val message = if (isSaved) {
                context.getString(R.string.generated_image_saved, GeneratedImageStore.GALLERY_FOLDER)
            } else {
                context.getString(R.string.generated_image_save_failed)
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}

/** Sits on top of arbitrary pictures, hence the fixed dark backing instead of theme colours. */
@Composable
private fun OverlayButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(48.dp),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = Color.Black.copy(alpha = 0.6f),
            contentColor = Color.White,
            disabledContainerColor = Color.Black.copy(alpha = 0.6f),
            disabledContentColor = Color.White.copy(alpha = 0.5f)
        )
    ) {
        Icon(imageVector = icon, contentDescription = label)
    }
}

@Composable
internal fun GeneratedImageViewer(
    file: File,
    preview: Bitmap?,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler(onBack = onDismiss)
        val view = LocalView.current
        LaunchedEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        val load by produceState<ImageLoad>(ImageLoad.Loading, file) {
            value = GeneratedImageBitmaps.loadFullSize(file).toImageLoad()
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            val bitmap = (load as? ImageLoad.Ready)?.bitmap ?: preview
            if (bitmap != null) {
                ZoomableImage(bitmap)
            } else if (load is ImageLoad.Failed) {
                Text(stringResource(R.string.generated_image_unreadable), color = Color.White)
            }
            if (load is ImageLoad.Loading) CircularProgressIndicator(color = Color.White)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OverlayButton(Icons.Rounded.Close, stringResource(R.string.close), onClick = onDismiss)
                DownloadButton(file.name)
            }
        }
    }
}

@Composable
internal fun FullScreenBitmapViewer(
    bitmap: Bitmap,
    contentDescription: String = stringResource(R.string.generated_image),
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler(onBack = onDismiss)
        val view = LocalView.current
        LaunchedEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            ZoomableImage(bitmap)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.Start
            ) {
                OverlayButton(Icons.Rounded.Close, stringResource(R.string.close), onClick = onDismiss)
            }
        }
    }
}

@Composable
private fun ZoomableImage(bitmap: Bitmap) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var container by remember { mutableStateOf(Size.Zero) }
    val imageSize = Size(bitmap.width.toFloat(), bitmap.height.toFloat())

    fun zoomTo(target: Float, anchor: Offset, pan: Offset = Offset.Zero) {
        val next = target.coerceIn(1f, maxZoom(container, imageSize))
        val fromCenter = anchor - Offset(container.width / 2, container.height / 2)
        val moved = fromCenter - (fromCenter - offset) * (next / scale) + pan
        offset = clampOffset(moved, next, container, imageSize)
        scale = next
    }

    Image(
        bitmap = remember(bitmap) { bitmap.asImageBitmap() },
        contentDescription = stringResource(R.string.generated_image),
        contentScale = ContentScale.Fit,
        filterQuality = FilterQuality.High,
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged {
                container = it.toSize()
                offset = clampOffset(offset, scale, container, imageSize)
            }
            // Keyed on the image: its size changes when the full-size one replaces the preview.
            .pointerInput(bitmap) {
                detectTransformGestures { centroid, pan, zoom, _ -> zoomTo(scale * zoom, centroid, pan) }
            }
            .pointerInput(bitmap) {
                detectTapGestures(onDoubleTap = { tap -> zoomTo(if (scale > 1f) 1f else DOUBLE_TAP_ZOOM, tap) })
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            }
    )
}

private fun fitRatio(container: Size, image: Size): Float = minOf(container.width / image.width, container.height / image.height)

/** Always far enough to see each pixel of the original at twice its size. */
internal fun maxZoom(container: Size, image: Size): Float {
    val fit = fitRatio(container, image)
    return if (fit > 0f) maxOf(MIN_MAX_ZOOM, 2f / fit) else MIN_MAX_ZOOM
}

/** Keeps the picture's edges from being dragged past the edges of the screen. */
internal fun clampOffset(offset: Offset, scale: Float, container: Size, image: Size): Offset {
    val fit = fitRatio(container, image)
    val maxX = ((image.width * fit * scale - container.width) / 2).coerceAtLeast(0f)
    val maxY = ((image.height * fit * scale - container.height) / 2).coerceAtLeast(0f)
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}
