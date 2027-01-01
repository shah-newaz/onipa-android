package com.onipa.app.presentation.ui.browser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.onipa.app.data.privatefiles.BrowserHistoryEntry
import com.onipa.app.data.privatefiles.BrowserHistoryStore
import com.onipa.app.data.privatefiles.PrivateFilesStore
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URLEncoder
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val DEFAULT_HOME_URL = "about:blank"

@HiltViewModel
class BrowserViewModel @Inject constructor(
    private val historyStore: BrowserHistoryStore,
    private val privateFilesStore: PrivateFilesStore
) : ViewModel() {
    val history: StateFlow<List<BrowserHistoryEntry>> = historyStore.history.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    fun recordVisit(url: String, title: String) {
        viewModelScope.launch { historyStore.recordVisit(url, title) }
    }

    fun deleteHistoryEntry(url: String) {
        viewModelScope.launch { historyStore.deleteEntry(url) }
    }

    fun clearAllHistory() {
        viewModelScope.launch { historyStore.clearAll() }
    }

    suspend fun downloadEncrypted(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
        cookieHeader: String?
    ) = privateFilesStore.downloadAndSave(url, userAgent, contentDisposition, mimeType, cookieHeader)
}

private data class LongPressTarget(
    val url: String,
    val isImage: Boolean
)

private class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    initialUrl: String = DEFAULT_HOME_URL
) {
    var url by mutableStateOf(initialUrl)
    var title by mutableStateOf("New tab")
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var progress by mutableIntStateOf(0)
    var isLoading by mutableStateOf(false)
    var webView: WebView? = null

    fun destroy() {
        webView?.stopLoading()
        (webView?.parent as? ViewGroup)?.removeView(webView)
        webView?.destroy()
        webView = null
    }
}

private fun normalizeBrowserUrl(raw: String): String {
    val trimmed = raw.trim()
    return when {
        trimmed.isEmpty() -> DEFAULT_HOME_URL
        trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) -> trimmed
        trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
        else -> "https://duckduckgo.com/?q=${URLEncoder.encode(trimmed, "UTF-8")}"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    onBackAction: () -> Unit,
    viewModel: BrowserViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val history by viewModel.history.collectAsStateWithLifecycle()

    val tabs = remember { mutableStateListOf(BrowserTab()) }
    var activeTabId by remember { mutableStateOf(tabs.first().id) }
    val activeTab = tabs.find { it.id == activeTabId } ?: tabs.first()

    var addressText by remember { mutableStateOf(if (activeTab.url == DEFAULT_HOME_URL) "" else activeTab.url) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showTabsSheet by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var longPressTarget by remember { mutableStateOf<LongPressTarget?>(null) }

    LaunchedEffect(activeTab.id) {
        addressText = if (activeTab.url == DEFAULT_HOME_URL) "" else activeTab.url
    }

    fun navigateActive(raw: String) {
        val targetUrl = normalizeBrowserUrl(raw)
        addressText = if (targetUrl == DEFAULT_HOME_URL) "" else targetUrl
        activeTab.url = targetUrl
        activeTab.webView?.loadUrl(targetUrl)
        focusManager.clearFocus()
    }

    fun openNewTab(url: String = DEFAULT_HOME_URL) {
        val newTab = BrowserTab(initialUrl = normalizeBrowserUrl(url))
        tabs.add(newTab)
        activeTabId = newTab.id
        addressText = if (newTab.url == DEFAULT_HOME_URL) "" else newTab.url
    }

    fun closeTab(tab: BrowserTab) {
        val idx = tabs.indexOfFirst { it.id == tab.id }
        if (idx < 0) return
        tab.destroy()
        tabs.removeAt(idx)
        if (tabs.isEmpty()) {
            val fresh = BrowserTab()
            tabs.add(fresh)
            activeTabId = fresh.id
            addressText = ""
        } else if (activeTabId == tab.id) {
            val next = tabs[idx.coerceAtMost(tabs.lastIndex)]
            activeTabId = next.id
            addressText = if (next.url == DEFAULT_HOME_URL) "" else next.url
        }
    }

    fun closeAllTabs() {
        tabs.forEach { it.destroy() }
        tabs.clear()
        val fresh = BrowserTab()
        tabs.add(fresh)
        activeTabId = fresh.id
        addressText = ""
    }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "Copied URL", Toast.LENGTH_SHORT).show()
    }

    fun saveEncryptedUrl(url: String, mimeHint: String? = null) {
        val cookies = CookieManager.getInstance().getCookie(url)
        val userAgent = activeTab.webView?.settings?.userAgentString
        Toast.makeText(context, "Saving encrypted to private storage...", Toast.LENGTH_SHORT).show()
        scope.launch {
            val result = viewModel.downloadEncrypted(
                url = url,
                userAgent = userAgent,
                contentDisposition = null,
                mimeType = mimeHint,
                cookieHeader = cookies
            )
            result.onSuccess { entry ->
                Toast.makeText(context, "Saved encrypted: ${entry.fileName}", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, err.message ?: "Download failed", Toast.LENGTH_LONG).show()
            }
        }
    }

    BackHandler(enabled = activeTab.canGoBack) {
        activeTab.webView?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            tabs.forEach { it.destroy() }
            tabs.clear()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = onBackAction, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close browser")
                        }
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = "Private isolated session",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Box(modifier = Modifier.weight(1f)) {
                                    if (addressText.isEmpty()) {
                                        Text(
                                            text = "Search or enter URL",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    BasicTextField(
                                        value = addressText,
                                        onValueChange = { addressText = it },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                        keyboardActions = KeyboardActions(onGo = { navigateActive(addressText) }),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { activeTab.webView?.reload() }, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Reload")
                        }
                    }
                    if (activeTab.isLoading && activeTab.progress in 1..99) {
                        LinearProgressIndicator(
                            progress = { activeTab.progress / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 2.dp
            ) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            enabled = activeTab.canGoBack,
                            onClick = { activeTab.webView?.goBack() }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        IconButton(
                            enabled = activeTab.canGoForward,
                            onClick = { activeTab.webView?.goForward() }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward")
                        }
                        IconButton(onClick = { showTabsSheet = true }) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.size(22.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = if (tabs.size > 99) "99+" else tabs.size.toString(),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { showHistorySheet = true }) {
                            Icon(Icons.Outlined.History, contentDescription = "History")
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            key(activeTab.id) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        activeTab.webView?.also { existing ->
                            (existing.parent as? ViewGroup)?.removeView(existing)
                        } ?: WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                allowFileAccess = false
                                allowContentAccess = false
                                setSupportMultipleWindows(false)
                                builtInZoomControls = true
                                displayZoomControls = false
                                loadWithOverviewMode = true
                                useWideViewPort = true
                            }
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)

                            setOnLongClickListener {
                                val result = hitTestResult
                                val extra = result.extra?.takeIf { it.isNotBlank() } ?: return@setOnLongClickListener false
                                when (result.type) {
                                    WebView.HitTestResult.IMAGE_TYPE,
                                    WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                                        longPressTarget = LongPressTarget(url = extra, isImage = true)
                                        true
                                    }
                                    WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                                        longPressTarget = LongPressTarget(url = extra, isImage = false)
                                        true
                                    }
                                    else -> false
                                }
                            }

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val scheme = request?.url?.scheme?.lowercase() ?: return true
                                    return scheme != "http" && scheme != "https"
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    activeTab.isLoading = true
                                    if (!url.isNullOrBlank()) {
                                        activeTab.url = url
                                        if (activeTab.id == activeTabId) {
                                            addressText = if (url == DEFAULT_HOME_URL) "" else url
                                        }
                                    }
                                    activeTab.canGoBack = view?.canGoBack() == true
                                    activeTab.canGoForward = view?.canGoForward() == true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    activeTab.isLoading = false
                                    activeTab.progress = 100
                                    activeTab.canGoBack = view?.canGoBack() == true
                                    activeTab.canGoForward = view?.canGoForward() == true
                                    if (!url.isNullOrBlank()) {
                                        activeTab.url = url
                                        if (activeTab.id == activeTabId) {
                                            addressText = if (url == DEFAULT_HOME_URL) "" else url
                                        }
                                        val pageTitle = if (url == DEFAULT_HOME_URL) {
                                            "New tab"
                                        } else {
                                            view?.title.orEmpty().ifBlank { url }
                                        }
                                        activeTab.title = pageTitle
                                        viewModel.recordVisit(url, pageTitle)
                                    }
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    activeTab.progress = newProgress
                                    activeTab.isLoading = newProgress < 100
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    if (!title.isNullOrBlank()) activeTab.title = title
                                }
                            }

                            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                                val cookies = CookieManager.getInstance().getCookie(url)
                                Toast.makeText(ctx, "Downloading to private storage...", Toast.LENGTH_SHORT).show()
                                scope.launch {
                                    val result = viewModel.downloadEncrypted(
                                        url = url,
                                        userAgent = userAgent,
                                        contentDisposition = contentDisposition,
                                        mimeType = mimeType,
                                        cookieHeader = cookies
                                    )
                                    result.onSuccess { entry ->
                                        Toast.makeText(ctx, "Saved encrypted: ${entry.fileName}", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        Toast.makeText(ctx, err.message ?: "Download failed", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }

                            loadUrl(activeTab.url)
                            activeTab.webView = this
                        }
                    }
                )
            }
        }
    }

    if (showTabsSheet) {
        ModalBottomSheet(onDismissRequest = { showTabsSheet = false }) {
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
                    Text(
                        text = "Private Tabs (${tabs.size})",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Row {
                        TextButton(onClick = {
                            closeAllTabs()
                            showTabsSheet = false
                        }) {
                            Text("Close all")
                        }
                        TextButton(onClick = {
                            openNewTab()
                            showTabsSheet = false
                        }) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(" New tab", modifier = Modifier.padding(start = 2.dp))
                        }
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(tabs, key = { it.id }) { tab ->
                        val isActive = tab.id == activeTabId
                        ListItem(
                            colors = ListItemDefaults.colors(
                                containerColor = if (isActive) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            ),
                            headlineContent = {
                                Text(tab.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            supportingContent = {
                                Text(tab.url, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            trailingContent = {
                                IconButton(onClick = { closeTab(tab) }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Close tab")
                                }
                            },
                            modifier = Modifier.clickable {
                                activeTabId = tab.id
                                addressText = tab.url
                                showTabsSheet = false
                            }
                        )
                    }
                }
            }
        }
    }

    longPressTarget?.let { target ->
        ModalBottomSheet(onDismissRequest = { longPressTarget = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = if (target.isImage) "Image" else "Link",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
                Text(
                    text = target.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.OpenInBrowser, contentDescription = null) },
                    headlineContent = { Text(if (target.isImage) "Open image" else "Open link") },
                    modifier = Modifier.clickable {
                        longPressTarget = null
                        navigateActive(target.url)
                    }
                )
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.OpenInNew, contentDescription = null) },
                    headlineContent = { Text("Open in new private tab") },
                    modifier = Modifier.clickable {
                        longPressTarget = null
                        openNewTab(target.url)
                    }
                )
                if (target.isImage) {
                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.Download, contentDescription = null) },
                        headlineContent = { Text("Save image (encrypted)") },
                        modifier = Modifier.clickable {
                            longPressTarget = null
                            saveEncryptedUrl(target.url, mimeHint = "image/*")
                        }
                    )
                }
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                    headlineContent = { Text(if (target.isImage) "Copy image URL" else "Copy link URL") },
                    modifier = Modifier.clickable {
                        longPressTarget = null
                        copyToClipboard("URL", target.url)
                    }
                )
            }
        }
    }

    if (showHistorySheet) {
        ModalBottomSheet(onDismissRequest = { showHistorySheet = false }) {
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
                    Text(
                        text = "Browsing History",
                        style = MaterialTheme.typography.titleLarge
                    )
                    TextButton(onClick = { showClearConfirm = true }) {
                        Icon(
                            Icons.Outlined.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(" Clear all", modifier = Modifier.padding(start = 4.dp))
                    }
                }
                if (history.isEmpty()) {
                    Text(
                        text = "No browsing history yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(history, key = { it.url }) { entry ->
                            ListItem(
                                headlineContent = {
                                    Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                supportingContent = {
                                    Text(
                                        "${entry.url}\n${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(entry.visitedAt))}",
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                },
                                trailingContent = {
                                    IconButton(onClick = { viewModel.deleteHistoryEntry(entry.url) }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Delete entry")
                                    }
                                },
                                modifier = Modifier.clickable {
                                    showHistorySheet = false
                                    navigateActive(entry.url)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear browsing data?") },
            text = {
                Text("This permanently deletes Onipa's browsing history, cookies, site storage, and cache. This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearAllHistory()
                        tabs.forEach { tab ->
                            tab.webView?.clearHistory()
                            tab.webView?.clearCache(true)
                            tab.canGoBack = false
                            tab.canGoForward = false
                        }
                        CookieManager.getInstance().removeAllCookies(null)
                        CookieManager.getInstance().flush()
                        WebStorage.getInstance().deleteAllData()
                        showClearConfirm = false
                        showHistorySheet = false
                        Toast.makeText(context, "Browsing data cleared", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Clear permanently")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
