package com.onipa.app.presentation.ui.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.onipa.app.data.privatefiles.PrivateFileEntry
import com.onipa.app.data.privatefiles.PrivateFilesStore
import com.onipa.app.data.privatefiles.formatFileSize
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class PrivateFilesViewModel @Inject constructor(
    private val store: PrivateFilesStore
) : ViewModel() {
    val files: StateFlow<List<PrivateFileEntry>> = store.files

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { store.refresh() }
    }

    fun deletePermanently(id: String) {
        viewModelScope.launch { store.deletePermanently(id) }
    }

    fun deleteAll() {
        viewModelScope.launch { store.deleteAll() }
    }

    suspend fun loadThumbnail(entry: PrivateFileEntry): Bitmap? = withContext(Dispatchers.IO) {
        if (entry.isImage) {
            val bytes = store.decryptToBytes(entry.id) ?: return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val maxDim = 256
            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            return@withContext BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }
        if (entry.isVideo) {
            val temp = store.decryptToTempFile(entry) ?: return@withContext null
            val retriever = MediaMetadataRetriever()
            return@withContext runCatching {
                retriever.setDataSource(temp.absolutePath)
                retriever.getFrameAtTime(0)
            }.getOrNull().also {
                runCatching { retriever.release() }
            }
        }
        null
    }

    suspend fun exportTempForAttach(entry: PrivateFileEntry): File? = store.decryptToTempFile(entry)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivateFilesScreen(
    onBackAction: () -> Unit,
    viewModel: PrivateFilesViewModel = hiltViewModel()
) {
    val files by viewModel.files.collectAsStateWithLifecycle()
    var isGridView by remember { mutableStateOf(false) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var fileToDelete by remember { mutableStateOf<PrivateFileEntry?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.refresh() }

    BackHandler(enabled = selectedFolder != null) {
        selectedFolder = null
    }

    val currentFolderFiles = remember(files, selectedFolder) {
        selectedFolder?.let { folder ->
            files.filter { it.folder.ifBlank { PrivateFileEntry.DOWNLOADED_FOLDER } == folder }
        }.orEmpty()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(selectedFolder ?: "File Manager") },
                navigationIcon = {
                    IconButton(onClick = {
                        if (selectedFolder != null) {
                            selectedFolder = null
                        } else {
                            onBackAction()
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (selectedFolder != null) {
                        IconButton(onClick = { isGridView = !isGridView }) {
                            Icon(
                                if (isGridView) Icons.Outlined.ViewList else Icons.Outlined.GridView,
                                contentDescription = if (isGridView) "List view" else "Grid view"
                            )
                        }
                    }
                    if (files.isNotEmpty()) {
                        IconButton(onClick = { confirmDeleteAll = true }) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = "Delete all")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (selectedFolder == null) {
            PrivateFoldersView(
                files = files,
                onFolderClick = { selectedFolder = it },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        } else {
            PrivateFilesContent(
                files = currentFolderFiles,
                isGridView = isGridView,
                viewModel = viewModel,
                onFileClick = null,
                onDeleteClick = { fileToDelete = it },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }
    }

    fileToDelete?.let { entry ->
        DeletePermanentDialog(
            title = "Delete permanently?",
            message = "\"${entry.fileName}\" will be permanently deleted from Onipa's private storage. There is no trash.",
            onConfirm = {
                viewModel.deletePermanently(entry.id)
                fileToDelete = null
            },
            onDismiss = { fileToDelete = null }
        )
    }

    if (confirmDeleteAll) {
        DeletePermanentDialog(
            title = "Delete all files permanently?",
            message = "All encrypted private files will be permanently deleted. There is no trash.",
            onConfirm = {
                viewModel.deleteAll()
                selectedFolder = null
                confirmDeleteAll = false
            },
            onDismiss = { confirmDeleteAll = false }
        )
    }
}

@Composable
fun PrivateFilesPickerSheetContent(
    onPickFilePath: (String) -> Unit,
    onBrowseSystemFiles: () -> Unit,
    onDismiss: () -> Unit,
    viewModel: PrivateFilesViewModel = hiltViewModel()
) {
    val files by viewModel.files.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var isGridView by remember { mutableStateOf(false) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var fileToDelete by remember { mutableStateOf<PrivateFileEntry?>(null) }

    LaunchedEffect(Unit) { viewModel.refresh() }

    val currentFolderFiles = remember(files, selectedFolder) {
        selectedFolder?.let { folder ->
            files.filter { it.folder.ifBlank { PrivateFileEntry.DOWNLOADED_FOLDER } == folder }
        }.orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectedFolder != null) {
                    IconButton(onClick = { selectedFolder = null }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to folders")
                    }
                }
                Text(selectedFolder ?: "Onipa Private Files", style = MaterialTheme.typography.titleLarge)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selectedFolder != null) {
                    IconButton(onClick = { isGridView = !isGridView }) {
                        Icon(
                            if (isGridView) Icons.Outlined.ViewList else Icons.Outlined.GridView,
                            contentDescription = if (isGridView) "List view" else "Grid view"
                        )
                    }
                }
                TextButton(onClick = {
                    onDismiss()
                    onBrowseSystemFiles()
                }) {
                    Text("Browse system")
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        if (selectedFolder == null) {
            PrivateFoldersView(
                files = files,
                onFolderClick = { selectedFolder = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
            )
        } else {
            PrivateFilesContent(
                files = currentFolderFiles,
                isGridView = isGridView,
                viewModel = viewModel,
                onFileClick = { entry ->
                    scope.launch {
                        val tempFile = viewModel.exportTempForAttach(entry)
                        if (tempFile != null) {
                            onPickFilePath(tempFile.absolutePath)
                            onDismiss()
                        }
                    }
                },
                onDeleteClick = { fileToDelete = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
            )
        }
    }

    fileToDelete?.let { entry ->
        DeletePermanentDialog(
            title = "Delete permanently?",
            message = "\"${entry.fileName}\" will be permanently deleted. There is no trash.",
            onConfirm = {
                viewModel.deletePermanently(entry.id)
                fileToDelete = null
            },
            onDismiss = { fileToDelete = null }
        )
    }
}

@Composable
private fun PrivateFoldersView(
    files: List<PrivateFileEntry>,
    onFolderClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val downloadedCount = remember(files) {
        files.count { it.folder.ifBlank { PrivateFileEntry.DOWNLOADED_FOLDER } == PrivateFileEntry.DOWNLOADED_FOLDER }
    }
    val outputCount = remember(files) {
        files.count { it.folder == PrivateFileEntry.OUTPUT_FOLDER }
    }
    val folders = listOf(
        Triple(PrivateFileEntry.DOWNLOADED_FOLDER, "Browser & manual downloads", downloadedCount),
        Triple(PrivateFileEntry.OUTPUT_FOLDER, "Images, videos & files from models", outputCount)
    )
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 8.dp)
    ) {
        items(folders, key = { it.first }) { (name, subtitle, count) ->
            ListItem(
                headlineContent = { Text(name) },
                supportingContent = { Text("$subtitle · $count ${if (count == 1) "file" else "files"}") },
                leadingContent = {
                    Icon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                },
                modifier = Modifier.clickable { onFolderClick(name) }
            )
        }
    }
}

@Composable
private fun PrivateFilesContent(
    files: List<PrivateFileEntry>,
    isGridView: Boolean,
    viewModel: PrivateFilesViewModel,
    onFileClick: ((PrivateFileEntry) -> Unit)?,
    onDeleteClick: (PrivateFileEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    if (files.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Outlined.InsertDriveFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "No private files yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Downloads from Onipa's browser are encrypted and stored here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp)
                )
            }
        }
        return
    }

    if (!isGridView) {
        LazyColumn(modifier = modifier) {
            items(files, key = { it.id }) { entry ->
                ListItem(
                    leadingContent = {
                        FilePreviewBox(
                            entry = entry,
                            viewModel = viewModel,
                            modifier = Modifier.size(44.dp)
                        )
                    },
                    headlineContent = {
                        Text(entry.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    supportingContent = {
                        val date = DateFormat.getDateInstance(DateFormat.SHORT).format(Date(entry.createdAt))
                        Text(
                            "${formatFileSize(entry.sizeBytes)} · $date",
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    trailingContent = {
                        IconButton(onClick = { onDeleteClick(entry) }) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete permanently")
                        }
                    },
                    modifier = Modifier.then(
                        if (onFileClick != null) Modifier.clickable { onFileClick(entry) } else Modifier
                    )
                )
            }
        }
    } else {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = modifier,
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(files, key = { it.id }) { entry ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (onFileClick != null) Modifier.clickable { onFileClick(entry) } else Modifier)
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        FilePreviewBox(
                            entry = entry,
                            viewModel = viewModel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1.25f)
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    entry.fileName,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    formatFileSize(entry.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onDeleteClick(entry) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Delete,
                                    contentDescription = "Delete permanently",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilePreviewBox(
    entry: PrivateFileEntry,
    viewModel: PrivateFilesViewModel,
    modifier: Modifier = Modifier
) {
    var thumbnail by remember(entry.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(entry.id) {
        if (entry.isImage || entry.isVideo) {
            thumbnail = viewModel.loadThumbnail(entry)
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        val bmp = thumbnail
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = entry.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = fileTypeIcon(entry),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

private fun fileTypeIcon(entry: PrivateFileEntry): ImageVector {
    val mime = entry.mimeType.lowercase()
    val name = entry.fileName.lowercase()
    return when {
        entry.isImage -> Icons.Outlined.Image
        mime.contains("pdf") || name.endsWith(".pdf") -> Icons.Outlined.PictureAsPdf
        mime.startsWith("video/") -> Icons.Outlined.VideoFile
        mime.startsWith("audio/") -> Icons.Outlined.AudioFile
        mime.contains("zip") || mime.contains("tar") || mime.contains("gzip") ||
            name.endsWith(".zip") || name.endsWith(".7z") || name.endsWith(".tar") -> Icons.Outlined.FolderZip
        mime.contains("json") || mime.contains("xml") || mime.contains("javascript") ||
            name.endsWith(".kt") || name.endsWith(".py") || name.endsWith(".rs") ||
            name.endsWith(".js") || name.endsWith(".ts") || name.endsWith(".html") -> Icons.Outlined.Code
        mime.startsWith("text/") || name.endsWith(".md") || name.endsWith(".txt") -> Icons.Outlined.Description
        else -> Icons.Outlined.InsertDriveFile
    }
}

@Composable
private fun DeletePermanentDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete permanently")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
