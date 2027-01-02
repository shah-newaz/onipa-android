package com.onipa.app.presentation.ui.chat

import android.Manifest
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.onipa.app.data.datastore.PromptHistoryState
import com.onipa.app.presentation.ui.files.PrivateFilesPickerSheetContent
import com.onipa.app.presentation.ui.setting.PromptHistoryViewModel
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider.getUriForFile
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.onipa.app.R
import com.onipa.app.data.database.entity.ACTIVE_REVISION_LATEST
import com.onipa.app.data.database.entity.AgentRun
import com.onipa.app.data.database.entity.AgentRunStatus
import com.onipa.app.data.database.entity.MessageV2
import com.onipa.app.data.database.entity.PlatformV2
import com.onipa.app.data.database.entity.ToolEvent
import com.onipa.app.data.database.entity.effectiveContent
import com.onipa.app.data.database.entity.effectiveRunId
import com.onipa.app.data.database.entity.effectiveThoughts
import com.onipa.app.data.database.entity.effectiveTimeline
import com.onipa.app.data.model.ThinkingEffortControlState
import com.onipa.app.data.model.thinkingEffortControlState
import com.onipa.app.util.isAssistantErrorMessage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    chatViewModel: ChatViewModel = hiltViewModel(),
    onBackAction: () -> Unit,
    onNavigateToLocalModels: () -> Unit = {}
) {
    val containerSize = LocalWindowInfo.current.containerSize
    val screenWidthDp = with(LocalDensity.current) { containerSize.width.toDp() }
    val focusManager = LocalFocusManager.current
    val clipboardManager = LocalClipboard.current
    val systemChatMargin = 32.dp
    val maximumUserChatBubbleWidth = (screenWidthDp - systemChatMargin) * 0.8F
    val maximumOpponentChatBubbleWidth = screenWidthDp - systemChatMargin
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    val chatRoom by chatViewModel.chatRoom.collectAsStateWithLifecycle()
    val groupedMessages by chatViewModel.groupedMessages.collectAsStateWithLifecycle()
    val listState = rememberChatListState(groupedMessages.userMessages.size)
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    var isFollowingBottom by remember { mutableStateOf(true) }
    val agentRunsById by chatViewModel.agentRunsById.collectAsStateWithLifecycle()
    val runNoticesById by chatViewModel.runNoticesById.collectAsStateWithLifecycle()
    val toolEventsByRun by chatViewModel.toolEventsByRun.collectAsStateWithLifecycle()
    val indexStates by chatViewModel.indexStates.collectAsStateWithLifecycle()
    val loadingStates by chatViewModel.loadingStates.collectAsStateWithLifecycle()
    val isChatTitleDialogOpen by chatViewModel.isChatTitleDialogOpen.collectAsStateWithLifecycle()
    val isChatModelDialogOpen by chatViewModel.isChatModelDialogOpen.collectAsStateWithLifecycle()
    val chatContextState by chatViewModel.chatContextState.collectAsStateWithLifecycle()
    val isContextBusy by chatViewModel.isContextBusy.collectAsStateWithLifecycle()
    var isContextPlatformPickerOpen by rememberSaveable { mutableStateOf(false) }
    var isPlatformPickerOpen by rememberSaveable { mutableStateOf(false) }
    var pendingMessageDelete by remember { mutableStateOf<PendingMessageDelete?>(null) }
    val enabledPlatformsInChat by chatViewModel.enabledPlatformsInChatState.collectAsStateWithLifecycle()
    val messageEditSession by chatViewModel.messageEditSession.collectAsStateWithLifecycle()
    val isSelectTextSheetOpen by chatViewModel.isSelectTextSheetOpen.collectAsStateWithLifecycle()
    val selectedAttachments by chatViewModel.selectedAttachments.collectAsStateWithLifecycle()
    val attachmentNotice by chatViewModel.attachmentNotice.collectAsStateWithLifecycle()
    val emptyChatPlatformSwitchNotice by chatViewModel.emptyChatPlatformSwitchNotice.collectAsStateWithLifecycle()
    val needsLocalNetworkAccess by chatViewModel.needsLocalNetworkAccess.collectAsStateWithLifecycle()
    val appEnabledPlatforms by chatViewModel.enabledPlatformsInApp.collectAsStateWithLifecycle()
    val appAllPlatforms by chatViewModel.platformsInApp.collectAsStateWithLifecycle()
    val chatPlatformModels by chatViewModel.chatPlatformModels.collectAsStateWithLifecycle()
    val downloadedLocalModels by chatViewModel.downloadedLocalModels.collectAsStateWithLifecycle()
    val enabledPlatformLookup = remember(appEnabledPlatforms, appAllPlatforms) {
        appAllPlatforms.associateBy { it.uid } + appEnabledPlatforms.associateBy { it.uid }
    }
    val canUseChat = (enabledPlatformsInChat.toSet() - appEnabledPlatforms.map { it.uid }.toSet()).isEmpty()
    val isIdle = loadingStates.all { it == ChatViewModel.LoadingState.Idle } && !isContextBusy
    val context = LocalContext.current
    val lastMessageIndex = groupedMessages.userMessages.lastIndex
    var requestedNotificationPermission by rememberSaveable { mutableStateOf(false) }
    var sendAfterNotificationPermission by rememberSaveable { mutableStateOf(false) }
    var sendAfterLocalNetworkPermission by rememberSaveable { mutableStateOf(false) }
    val localNetworkPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && sendAfterLocalNetworkPermission) {
            chatViewModel.askQuestion()
            focusManager.clearFocus()
        } else if (!granted) {
            Toast.makeText(context, R.string.local_network_permission_required, Toast.LENGTH_SHORT).show()
        }
        sendAfterLocalNetworkPermission = false
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        requestedNotificationPermission = true
        if (sendAfterNotificationPermission) {
            if (needsLocalNetworkAccess &&
                Build.VERSION.SDK_INT >= 37 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
            ) {
                sendAfterLocalNetworkPermission = true
                localNetworkPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
            } else {
                chatViewModel.askQuestion()
                focusManager.clearFocus()
            }
        }
        sendAfterNotificationPermission = false
    }

    val scope = rememberCoroutineScope()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        chatViewModel.refreshLocalNetworkRequirement()
    }

    LaunchedEffect(isUserDragging, listState.isScrollInProgress, listState.canScrollForward, listState.lastScrolledBackward) {
        isFollowingBottom = nextFollowBottom(
            isFollowing = isFollowingBottom,
            isUserScrolling = isUserDragging || listState.isScrollInProgress,
            isScrollingAway = listState.lastScrolledBackward,
            canScrollForward = listState.canScrollForward
        )
    }

    LaunchedEffect(lastMessageIndex) {
        isFollowingBottom = true
    }

    ChatBottomAutoScroller(
        listState = listState,
        isEnabled = shouldAutoScrollToBottom(
            isFollowing = isFollowingBottom,
            isUserDragging = isUserDragging,
            isScrollInProgress = listState.isScrollInProgress,
            isScrollingAway = listState.lastScrolledBackward
        )
    )

    LaunchedEffect(attachmentNotice) {
        attachmentNotice?.let { notice ->
            Toast.makeText(context, notice, Toast.LENGTH_SHORT).show()
            chatViewModel.consumeAttachmentNotice()
        }
    }

    Scaffold(
        modifier = Modifier
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { focusManager.clearFocus() },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            ChatTopBar(
                chatRoom.title,
                chatRoom.id > 0,
                enabledPlatformsInChat.isNotEmpty(),
                isIdle && appEnabledPlatforms.isNotEmpty(),
                onBackAction,
                scrollBehavior,
                chatViewModel::openChatTitleDialog,
                chatViewModel::openChatModelDialog,
                onExportChatItemClick = { exportChat(context, chatViewModel) },
                onChatContextItemClick = {
                    val selected = enabledPlatformsInChat
                    if (selected.size == 1) {
                        chatViewModel.openChatContextSettings(selected.single())
                    } else {
                        isContextPlatformPickerOpen = true
                    }
                },
                onChatPlatformItemClick = { isPlatformPickerOpen = true },
                foldResponses = chatRoom.foldResponses,
                foldOldOnly = chatRoom.foldOldOnly,
                onFoldResponsesChanged = { checked ->
                    chatViewModel.updateResponseFoldSettings(
                        foldResponses = checked,
                        foldOldOnly = if (checked) false else chatRoom.foldOldOnly
                    )
                },
                onFoldOldOnlyChanged = { checked ->
                    chatViewModel.updateResponseFoldSettings(
                        foldResponses = if (checked) false else chatRoom.foldResponses,
                        foldOldOnly = checked
                    )
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding()
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState
                ) {
                    itemsIndexed(
                        items = groupedMessages.userMessages,
                        key = { index, message -> chatMessagePairKey(message, index) }
                    ) { index, message ->
                        ChatMessagePair(
                            messageIndex = index,
                            message = message,
                            assistantMessages = groupedMessages.assistantMessages.getOrNull(index) ?: emptyList(),
                            agentRunsById = agentRunsById,
                            runNoticesById = runNoticesById,
                            toolEventsByRun = toolEventsByRun,
                            platformIndexState = indexStates.getOrElse(index) { 0 },
                            loadingStates = loadingStates,
                            enabledPlatformsInChat = enabledPlatformsInChat,
                            enabledPlatformLookup = enabledPlatformLookup,
                            canUseChat = canUseChat,
                            isIdle = isIdle,
                            isActiveMessage = index == lastMessageIndex,
                            shouldFold = shouldFoldMessage(
                                foldResponses = chatRoom.foldResponses,
                                foldOldOnly = chatRoom.foldOldOnly,
                                isLatestMessage = index == lastMessageIndex
                            ),
                            maximumUserChatBubbleWidth = maximumUserChatBubbleWidth,
                            maximumOpponentChatBubbleWidth = maximumOpponentChatBubbleWidth,
                            onEditQuestion = chatViewModel::openUserMessageEditDialog,
                            onEditAssistant = chatViewModel::openAssistantMessageEditDialog,
                            onDeleteQuestion = { turnIndex, hasResponse ->
                                pendingMessageDelete = PendingMessageDelete.UserTurn(
                                    turnIndex = turnIndex,
                                    hasResponse = hasResponse
                                )
                            },
                            onDeleteAssistant = { turnIndex, platformIndex ->
                                pendingMessageDelete = PendingMessageDelete.AssistantResponse(
                                    turnIndex = turnIndex,
                                    platformIndex = platformIndex
                                )
                            },
                            onCopyText = { copiedText ->
                                scope.launch {
                                    clipboardManager.setClipEntry(ClipEntry(ClipData.newPlainText(copiedText, copiedText)))
                                }
                            },
                            onPlatformClick = chatViewModel::updateChatPlatformIndex,
                            onSelectText = chatViewModel::openSelectTextSheet,
                            onRetry = chatViewModel::retryChat,
                            onShowPreviousRevision = chatViewModel::showPreviousAssistantRevision,
                            onShowNextRevision = chatViewModel::showNextAssistantRevision
                        )
                    }
                    if (groupedMessages.userMessages.isEmpty() && !emptyChatPlatformSwitchNotice.isNullOrBlank()) {
                        item(key = "empty-chat-platform-switch-notice") {
                            PlatformSwitchNoticeRow(text = emptyChatPlatformSwitchNotice.orEmpty())
                        }
                    }
                    if (groupedMessages.userMessages.isNotEmpty()) {
                        item(key = "chat-bottom-anchor") {
                            Spacer(Modifier.size(1.dp))
                        }
                    }
                }

                if (!isFollowingBottom && listState.canScrollForward) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 16.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        ScrollToBottomButton {
                            scope.launch {
                                listState.animateScrollToLatestChatMessage()
                                isFollowingBottom = true
                            }
                        }
                    }
                }
            }

            val promptHistoryViewModel: PromptHistoryViewModel = hiltViewModel()
            val promptHistoryState by promptHistoryViewModel.state.collectAsStateWithLifecycle()
            val effortPlatforms = enabledPlatformsInChat.mapNotNull { uid ->
                appAllPlatforms.find { it.uid == uid }?.let { platform ->
                    resolvePlatformModel(platform, chatPlatformModels)
                }
            }
            ChatInputBox(
                inputState = chatViewModel.question,
                chatEnabled = canUseChat,
                sendButtonEnabled = isIdle,
                isRunning = !isIdle,
                thinkingEffortState = if (chatRoom.id < 0) {
                    null
                } else {
                    thinkingEffortControlState(effortPlatforms, chatRoom.thinkingEffort)
                },
                onThinkingEffortSelected = chatViewModel::updateThinkingEffort,
                promptHistoryState = promptHistoryState,
                selectedAttachments = selectedAttachments,
                onFileSelected = { filePath -> chatViewModel.addSelectedFile(filePath) },
                onFileRemoved = { filePath -> chatViewModel.removeSelectedFile(filePath) },
                onCancelButtonClick = chatViewModel::cancelActiveRuns
            ) {
                val sentText = chatViewModel.question.text.toString()
                if (!requestedNotificationPermission &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    sendAfterNotificationPermission = true
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else if (needsLocalNetworkAccess &&
                    Build.VERSION.SDK_INT >= 37 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
                ) {
                    sendAfterLocalNetworkPermission = true
                    localNetworkPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                } else {
                    if (sentText.isNotBlank()) {
                        promptHistoryViewModel.recordSent(sentText)
                    }
                    chatViewModel.askQuestion()
                    focusManager.clearFocus()
                }
            }
        }

        if (isChatTitleDialogOpen) {
            ChatTitleDialog(
                initialTitle = chatRoom.title,
                onDefaultTitleMode = chatViewModel::generateDefaultChatTitle,
                onConfirmRequest = { title -> chatViewModel.updateChatTitle(title) },
                onDismissRequest = chatViewModel::closeChatTitleDialog
            )
        }

        if (isPlatformPickerOpen) {
            ChatPlatformPickerDialog(
                platforms = appEnabledPlatforms,
                selectedPlatformUids = enabledPlatformsInChat,
                onConfirm = { selected ->
                    isPlatformPickerOpen = false
                    chatViewModel.switchChatPlatforms(selected)
                },
                onDismiss = { isPlatformPickerOpen = false }
            )
        }

        if (isContextPlatformPickerOpen) {
            ChatContextPlatformPicker(
                platforms = appAllPlatforms.filter { it.uid in enabledPlatformsInChat },
                onSelect = { uid ->
                    isContextPlatformPickerOpen = false
                    chatViewModel.openChatContextSettings(uid)
                },
                onDismiss = { isContextPlatformPickerOpen = false }
            )
        }
        chatContextState?.let { state ->
            ChatContextDialog(
                platformName = state.platform.name,
                model = state.settings.model,
                contextWindowTokens = state.settings.overrideContextWindowTokens,
                detectedContextWindowTokens = state.settings.detectedContextWindowTokens,
                resumableReplies = state.settings.resumableReplies,
                supportsResumableReplies = state.settings.supportsResumableReplies,
                canCompact = chatRoom.id > 0 && isIdle && state.settings.canCompact,
                maxContextWindowTokens = state.settings.detectedContextWindowTokens.takeIf {
                    state.platform.compatibleType == com.onipa.app.data.model.ClientType.LITERT_LM
                },
                onConfirm = chatViewModel::saveChatContextSettings,
                onDismiss = chatViewModel::closeChatContextSettings
            )
        }
        if (isChatModelDialogOpen) {
            val platformNames = enabledPlatformsInChat.associateWith { uid ->
                appAllPlatforms.find { it.uid == uid }?.name ?: stringResource(R.string.unknown)
            }
            ChatModelDialog(
                platformOrder = enabledPlatformsInChat,
                initialModels = chatPlatformModels,
                platformNames = platformNames,
                platformClientTypes = appAllPlatforms.associate { it.uid to it.compatibleType },
                downloadedLocalModels = downloadedLocalModels,
                onNavigateToLocalModels = onNavigateToLocalModels,
                onDismissRequest = chatViewModel::closeChatModelDialog,
                onConfirmRequest = { models ->
                    chatViewModel.updateChatPlatformModels(models)
                    chatViewModel.closeChatModelDialog()
                }
            )
        }

        messageEditSession?.let { session ->
            when (session.role) {
                ChatViewModel.MessageEditRole.USER -> {
                    UserMessageEditDialog(
                        initialQuestion = session.message,
                        attachments = session.attachments,
                        onFileSelected = chatViewModel::addMessageEditFile,
                        onCopyFailed = chatViewModel::notifyAttachmentCopyFailed,
                        onFileRemoved = chatViewModel::removeMessageEditFile,
                        onDismissRequest = chatViewModel::discardMessageEditDialog,
                        onConfirmRequest = { question ->
                            if (chatViewModel.saveUserMessageEdit(question, session.attachments)) {
                                chatViewModel.finishMessageEditDialog()
                            }
                        }
                    )
                }

                ChatViewModel.MessageEditRole.ASSISTANT -> {
                    AssistantMessageEditDialog(
                        initialMessage = session.message,
                        attachments = session.attachments,
                        onFileSelected = chatViewModel::addMessageEditFile,
                        onCopyFailed = chatViewModel::notifyAttachmentCopyFailed,
                        onFileRemoved = chatViewModel::removeMessageEditFile,
                        onDismissRequest = chatViewModel::discardMessageEditDialog,
                        onConfirmRequest = { message, thoughts ->
                            if (chatViewModel.saveAssistantMessageEdit(message, thoughts, session.attachments)) {
                                chatViewModel.finishMessageEditDialog()
                            }
                        }
                    )
                }
            }
        }

        if (isSelectTextSheetOpen) {
            val selectedText by chatViewModel.selectedText.collectAsStateWithLifecycle()
            ModalBottomSheet(onDismissRequest = chatViewModel::closeSelectTextSheet) {
                SelectableMessageText(
                    text = selectedText,
                    modifier = Modifier.padding(24.dp)
                )
            }
        }

        pendingMessageDelete?.let { pending ->
            when (pending) {
                is PendingMessageDelete.UserTurn -> {
                    DeleteMessageConfirmationDialog(
                        title = stringResource(R.string.delete_message),
                        message = stringResource(
                            if (pending.hasResponse) {
                                R.string.delete_message_and_response_confirmation
                            } else {
                                R.string.delete_message_confirmation
                            }
                        ),
                        onDismissRequest = { pendingMessageDelete = null },
                        onConfirmRequest = {
                            pendingMessageDelete = null
                            chatViewModel.deleteUserMessage(pending.turnIndex)
                        }
                    )
                }

                is PendingMessageDelete.AssistantResponse -> {
                    DeleteMessageConfirmationDialog(
                        title = stringResource(R.string.delete_response),
                        message = stringResource(R.string.delete_response_confirmation),
                        onDismissRequest = { pendingMessageDelete = null },
                        onConfirmRequest = {
                            pendingMessageDelete = null
                            chatViewModel.deleteAssistantMessage(pending.turnIndex, pending.platformIndex)
                        }
                    )
                }
            }
        }
    }
}

private sealed interface PendingMessageDelete {
    data class UserTurn(val turnIndex: Int, val hasResponse: Boolean) : PendingMessageDelete
    data class AssistantResponse(val turnIndex: Int, val platformIndex: Int) : PendingMessageDelete
}

@Composable
private fun ChatMessagePair(
    messageIndex: Int,
    message: MessageV2,
    assistantMessages: List<MessageV2>,
    agentRunsById: Map<String, AgentRun>,
    runNoticesById: Map<String, List<ChatRunNotice>>,
    toolEventsByRun: Map<String, List<ToolEvent>>,
    platformIndexState: Int,
    loadingStates: List<ChatViewModel.LoadingState>,
    enabledPlatformsInChat: List<String>,
    enabledPlatformLookup: Map<String, PlatformV2>,
    canUseChat: Boolean,
    isIdle: Boolean,
    isActiveMessage: Boolean,
    shouldFold: Boolean = true,
    maximumUserChatBubbleWidth: Dp,
    maximumOpponentChatBubbleWidth: Dp,
    onEditQuestion: (MessageV2) -> Unit,
    onEditAssistant: (Int, Int) -> Unit,
    onDeleteQuestion: (Int, Boolean) -> Unit,
    onDeleteAssistant: (Int, Int) -> Unit,
    onCopyText: (String) -> Unit,
    onPlatformClick: (Int, Int) -> Unit,
    onSelectText: (String) -> Unit,
    onRetry: (Int, Int) -> Unit,
    onShowPreviousRevision: (Int, Int) -> Unit,
    onShowNextRevision: (Int, Int) -> Unit
) {
    val isAnyPlatformLoading = shouldShowReplyLoadingIndicator(
        isActiveMessage = isActiveMessage,
        loadingStates = loadingStates
    )
    val switchNotices = assistantMessages
        .filter { it.platformType == PLATFORM_SWITCH_NOTICE_TYPE && it.effectiveContent().isNotBlank() }
        .map { it.effectiveContent() }
    val visibleSlots = assistantMessages.indices.filter { slotIndex ->
        val candidate = assistantMessages[slotIndex]
        if (candidate.platformType == PLATFORM_SWITCH_NOTICE_TYPE) return@filter false
        val candidateRunId = candidate.effectiveRunId()
        val candidateHasContent = hasAssistantMessageContent(
            message = candidate,
            agentRun = candidateRunId?.let(agentRunsById::get),
            runNotices = candidateRunId?.let(runNoticesById::get).orEmpty(),
            toolEvents = candidateRunId?.let(toolEventsByRun::get).orEmpty()
        )
        val candidateIsLoading = isActiveMessage &&
            loadingStates.getOrElse(slotIndex) { ChatViewModel.LoadingState.Idle } == ChatViewModel.LoadingState.Loading
        candidateHasContent || candidateIsLoading
    }.ifEmpty {
        enabledPlatformsInChat.indices.filter {
            it in assistantMessages.indices && assistantMessages[it].platformType != PLATFORM_SWITCH_NOTICE_TYPE
        }
    }
    val effectivePlatformIndex = if (platformIndexState in visibleSlots) {
        platformIndexState
    } else {
        visibleSlots.firstOrNull() ?: platformIndexState
    }
    val selectedAssistantMessage = assistantMessages.getOrNull(effectivePlatformIndex)
    val assistantContent = selectedAssistantMessage?.effectiveContent() ?: ""
    val assistantThoughts = selectedAssistantMessage?.effectiveThoughts() ?: ""
    val assistantTimeline = selectedAssistantMessage?.effectiveTimeline().orEmpty()
    val selectedRunId = selectedAssistantMessage?.effectiveRunId()
    val agentRun = selectedRunId?.let(agentRunsById::get)
    val toolEvents = selectedRunId?.let(toolEventsByRun::get).orEmpty()
    val canShowPreviousRevision = selectedAssistantMessage?.let { assistantMessage ->
        assistantMessage.revisions.isNotEmpty() &&
            assistantMessage.activeRevisionIndex < assistantMessage.revisions.lastIndex
    } ?: false
    val canShowNextRevision = selectedAssistantMessage?.let { assistantMessage ->
        assistantMessage.revisions.isNotEmpty() &&
            assistantMessage.activeRevisionIndex != ACTIVE_REVISION_LATEST
    } ?: false
    val selectedPlatformUid = selectedAssistantMessage?.platformType
        ?: enabledPlatformsInChat.getOrElse(effectivePlatformIndex) { "" }
    val isCurrentPlatformLoading =
        loadingStates.getOrElse(effectivePlatformIndex) { ChatViewModel.LoadingState.Idle } == ChatViewModel.LoadingState.Loading
    val hasSelectedAssistantContent = hasAssistantMessageContent(
        message = selectedAssistantMessage,
        agentRun = agentRun,
        runNotices = selectedRunId?.let(runNoticesById::get).orEmpty(),
        toolEvents = toolEvents
    )
    val hasAnyAssistantContent = visibleSlots.any { slotIndex ->
        val candidate = assistantMessages[slotIndex]
        val candidateRunId = candidate.effectiveRunId()
        hasAssistantMessageContent(
            message = candidate,
            agentRun = candidateRunId?.let(agentRunsById::get),
            runNotices = candidateRunId?.let(runNoticesById::get).orEmpty(),
            toolEvents = candidateRunId?.let(toolEventsByRun::get).orEmpty()
        )
    }
    val showPlatformTabs = visibleSlots.size > 1 ||
        (visibleSlots.size == 1 && selectedPlatformUid.isNotBlank() && selectedPlatformUid !in enabledPlatformsInChat)
    val showAssistantSection = isAnyPlatformLoading || hasAnyAssistantContent
    val canEdit = canUseChat && isIdle
    val canDelete = isIdle
    val canRetry = canUseChat && isActiveMessage && !isCurrentPlatformLoading && effectivePlatformIndex in enabledPlatformsInChat.indices
    val isError = agentRun?.status == AgentRunStatus.FAILED && isAssistantErrorMessage(assistantContent)

    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.End
        ) {
            UserChatBubble(
                modifier = Modifier.widthIn(max = maximumUserChatBubbleWidth),
                text = message.content,
                files = message.attachments.map { it.filePathForDisplay },
                contentIdentity = chatMessagePairKey(message, messageIndex),
                canEdit = canEdit,
                canDelete = canDelete,
                onCopyClick = { onCopyText(message.content) },
                onEditClick = { onEditQuestion(message) },
                onDeleteClick = { onDeleteQuestion(messageIndex, hasAnyAssistantContent) }
            )
        }

        if (showAssistantSection) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OnipaIcon(loading = isAnyPlatformLoading)
                    if (showPlatformTabs) {
                        Row(
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            visibleSlots.forEach { slotIndex ->
                                val uid = assistantMessages[slotIndex].platformType.orEmpty()
                                PlatformButton(
                                    name = enabledPlatformLookup[uid]?.name ?: stringResource(R.string.unknown),
                                    selected = effectivePlatformIndex == slotIndex,
                                    onPlatformClick = { onPlatformClick(messageIndex, slotIndex) }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                        }
                    }
                }
                OpponentChatBubble(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .widthIn(max = maximumOpponentChatBubbleWidth),
                    canEdit = canEdit,
                    canDelete = canDelete,
                    hasContent = hasSelectedAssistantContent,
                    shouldFold = shouldFold,
                    canRetry = canRetry,
                    isLoading = isActiveMessage && isCurrentPlatformLoading,
                    isError = isError,
                    text = assistantContent,
                    linkedUserText = message.content,
                    thoughts = assistantThoughts,
                    timeline = assistantTimeline,
                    attachments = selectedAssistantMessage?.attachments.orEmpty().map { it.filePathForDisplay },
                    agentRun = agentRun,
                    runNotices = selectedRunId?.let(runNoticesById::get).orEmpty(),
                    toolEvents = toolEvents,
                    contentIdentity = "$messageIndex:$selectedPlatformUid:${selectedRunId.orEmpty()}:${selectedAssistantMessage?.activeRevisionIndex}",
                    revisionIndexLabel = if (hasSelectedAssistantContent) {
                        selectedAssistantMessage?.let { assistantMessage ->
                            val totalRevisions = assistantMessage.revisions.size + 1
                            if (assistantMessage.activeRevisionIndex == ACTIVE_REVISION_LATEST) {
                                stringResource(
                                    R.string.revision_counter,
                                    totalRevisions,
                                    totalRevisions
                                )
                            } else {
                                stringResource(
                                    R.string.revision_counter,
                                    assistantMessage.revisions.size - assistantMessage.activeRevisionIndex,
                                    totalRevisions
                                )
                            }
                        }
                    } else {
                        null
                    },
                    // Switching revisions saves a chat snapshot, which must not run while a send is pending.
                    canShowPreviousRevision = isIdle && canShowPreviousRevision,
                    canShowNextRevision = isIdle && canShowNextRevision,
                    onCopyClick = { onCopyText(assistantContent) },
                    onSelectClick = { onSelectText(assistantContent) },
                    onViewFull = onSelectText,
                    onRetryClick = { onRetry(messageIndex, effectivePlatformIndex) },
                    onEditClick = { onEditAssistant(messageIndex, effectivePlatformIndex) },
                    onDeleteClick = { onDeleteAssistant(messageIndex, effectivePlatformIndex) },
                    onShowPreviousRevision = { onShowPreviousRevision(messageIndex, effectivePlatformIndex) },
                    onShowNextRevision = { onShowNextRevision(messageIndex, effectivePlatformIndex) }
                )
            }
        }

        switchNotices.forEach { notice ->
            PlatformSwitchNoticeRow(text = notice)
        }
    }
}

@Composable
private fun PlatformSwitchNoticeRow(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

internal fun hasAssistantMessageContent(
    message: MessageV2?,
    agentRun: AgentRun?,
    runNotices: List<ChatRunNotice>,
    toolEvents: List<ToolEvent>
): Boolean {
    if (message == null) return false
    return message.effectiveContent().isNotBlank() ||
        message.effectiveThoughts().isNotBlank() ||
        message.effectiveTimeline().isNotEmpty() ||
        message.attachments.isNotEmpty() ||
        message.revisions.isNotEmpty() ||
        message.currentRunId != null ||
        agentRun != null ||
        runNotices.isNotEmpty() ||
        toolEvents.isNotEmpty()
}

private fun chatMessagePairKey(message: MessageV2, index: Int): String = "turn-${message.createdAt}-$index"

internal fun shouldShowReplyLoadingIndicator(
    isActiveMessage: Boolean,
    loadingStates: List<ChatViewModel.LoadingState>
): Boolean = isActiveMessage && loadingStates.any { it == ChatViewModel.LoadingState.Loading }

@Composable
internal fun rememberChatListState(messageCount: Int): LazyListState = key(messageCount > 0) {
    rememberLazyListState(initialFirstVisibleItemIndex = messageCount)
}

internal fun nextFollowBottom(
    isFollowing: Boolean,
    isUserScrolling: Boolean,
    isScrollingAway: Boolean,
    canScrollForward: Boolean
): Boolean = when {
    !canScrollForward -> true
    isUserScrolling && isScrollingAway -> false
    else -> isFollowing
}

internal fun shouldAutoScrollToBottom(
    isFollowing: Boolean,
    isUserDragging: Boolean,
    isScrollInProgress: Boolean,
    isScrollingAway: Boolean
): Boolean = isFollowing &&
    !isUserDragging &&
    !(isScrollInProgress && isScrollingAway)

@Composable
internal fun ChatBottomAutoScroller(
    listState: LazyListState,
    isEnabled: Boolean
) {
    LaunchedEffect(listState, isEnabled) {
        if (!isEnabled) return@LaunchedEffect

        snapshotFlow { listState.layoutInfo }
            .collectLatest { layoutInfo ->
                val latestItemIndex = layoutInfo.totalItemsCount - 1
                if (latestItemIndex >= 0 && listState.canScrollForward) {
                    listState.requestScrollToItem(latestItemIndex)
                }
            }
    }
}

internal suspend fun LazyListState.animateScrollToLatestChatMessage() {
    val latestItemIndex = layoutInfo.totalItemsCount - 1
    if (latestItemIndex >= 0) {
        animateScrollToItem(latestItemIndex)
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun ChatTopBar(
    title: String,
    isMenuItemEnabled: Boolean,
    isModelItemEnabled: Boolean,
    isPlatformItemEnabled: Boolean,
    onBackAction: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    onChatTitleItemClick: () -> Unit,
    onChatModelItemClick: () -> Unit,
    onExportChatItemClick: () -> Unit,
    onChatContextItemClick: () -> Unit,
    onChatPlatformItemClick: () -> Unit,
    foldResponses: Boolean = true,
    foldOldOnly: Boolean = false,
    onFoldResponsesChanged: (Boolean) -> Unit = {},
    onFoldOldOnlyChanged: (Boolean) -> Unit = {}
) {
    var isDropDownMenuExpanded by remember { mutableStateOf(false) }

    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            IconButton(
                onClick = onBackAction
            ) {
                Icon(imageVector = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.go_back))
            }
        },
        actions = {
            IconButton(
                enabled = isModelItemEnabled,
                onClick = onChatModelItemClick
            ) {
                Icon(
                    imageVector = ImageVector.vectorResource(id = R.drawable.ic_model),
                    contentDescription = stringResource(R.string.chat_models)
                )
            }
            IconButton(
                onClick = { isDropDownMenuExpanded = isDropDownMenuExpanded.not() }
            ) {
                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.options))
            }

            ChatDropdownMenu(
                isDropdownMenuExpanded = isDropDownMenuExpanded,
                isMenuItemEnabled = isMenuItemEnabled,
                isPlatformItemEnabled = isPlatformItemEnabled,
                onDismissRequest = { isDropDownMenuExpanded = false },
                onChatTitleItemClick = {
                    onChatTitleItemClick.invoke()
                    isDropDownMenuExpanded = false
                },
                onExportChatItemClick = onExportChatItemClick,
                onChatContextItemClick = onChatContextItemClick,
                onChatPlatformItemClick = onChatPlatformItemClick,
                foldResponses = foldResponses,
                foldOldOnly = foldOldOnly,
                onFoldResponsesChanged = onFoldResponsesChanged,
                onFoldOldOnlyChanged = onFoldOldOnlyChanged
            )
        },
        scrollBehavior = scrollBehavior
    )
}

@Composable
fun ChatDropdownMenu(
    isDropdownMenuExpanded: Boolean,
    isMenuItemEnabled: Boolean,
    isPlatformItemEnabled: Boolean = true,
    onDismissRequest: () -> Unit,
    onChatTitleItemClick: () -> Unit,
    onExportChatItemClick: () -> Unit,
    onChatContextItemClick: () -> Unit = {},
    onChatPlatformItemClick: () -> Unit = {},
    foldResponses: Boolean = true,
    foldOldOnly: Boolean = false,
    onFoldResponsesChanged: (Boolean) -> Unit = {},
    onFoldOldOnlyChanged: (Boolean) -> Unit = {}
) {
    DropdownMenu(
        modifier = Modifier.wrapContentSize(),
        expanded = isDropdownMenuExpanded,
        onDismissRequest = onDismissRequest
    ) {
        DropdownMenuItem(
            enabled = isPlatformItemEnabled,
            text = { Text(stringResource(R.string.chat_platform)) },
            onClick = {
                onChatPlatformItemClick()
                onDismissRequest()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_context_title)) },
            onClick = {
                onChatContextItemClick()
                onDismissRequest()
            }
        )
        DropdownMenuItem(
            enabled = isMenuItemEnabled,
            text = { Text(text = stringResource(R.string.update_chat_title)) },
            onClick = onChatTitleItemClick
        )
        /* Export Chat */
        DropdownMenuItem(
            enabled = isMenuItemEnabled,
            text = { Text(text = stringResource(R.string.export_chat)) },
            onClick = {
                onExportChatItemClick()
                onDismissRequest()
            }
        )
        DropdownMenuItem(
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = foldResponses,
                        onCheckedChange = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.fold_responses))
                }
            },
            onClick = { onFoldResponsesChanged(!foldResponses) }
        )
        DropdownMenuItem(
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = foldOldOnly,
                        onCheckedChange = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.fold_old_only))
                }
            },
            onClick = { onFoldOldOnlyChanged(!foldOldOnly) }
        )
    }
}

@Composable
private fun ChatPlatformPickerDialog(
    platforms: List<PlatformV2>,
    selectedPlatformUids: List<String>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember(selectedPlatformUids) { mutableStateOf(selectedPlatformUids.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_platform)) },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.chat_platform_picker_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                platforms.forEach { platform ->
                    val checked = platform.uid in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selected = if (checked) selected - platform.uid else selected + platform.uid
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selected = if (isChecked) selected + platform.uid else selected - platform.uid
                            }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(platform.name, style = MaterialTheme.typography.bodyLarge)
                            if (platform.model.isNotBlank()) {
                                Text(
                                    platform.model,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.isNotEmpty(),
                onClick = {
                    val ordered = platforms.map { it.uid }.filter { it in selected }
                    onConfirm(ordered)
                }
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

private fun exportChat(context: Context, chatViewModel: ChatViewModel) {
    try {
        val (fileName, fileContent) = chatViewModel.exportChat(
            toolTraceLabels = context.toolTraceLabels(),
            legacyOrderNotice = context.getString(R.string.legacy_assistant_order_unavailable)
        )
        val file = File(context.getExternalFilesDir(null), fileName)
        file.writeText(fileContent)
        val uri = getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/markdown"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "Share Chat Export").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val resInfo = context.packageManager.queryIntentActivities(chooser, PackageManager.MATCH_DEFAULT_ONLY)
        resInfo.forEach { res ->
            context.grantUriPermission(res.activityInfo.packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    } catch (e: Exception) {
        Log.e("ChatExport", "Failed to export chat", e)
        Toast.makeText(context, "Failed to export chat", Toast.LENGTH_SHORT).show()
    }
}

private fun Context.toolTraceLabels(): ToolTraceLabels = ToolTraceLabels(
    expandToolTrace = getString(R.string.tool_trace_expand_content_description),
    collapseToolTrace = getString(R.string.tool_trace_collapse_content_description),
    expand = getString(R.string.tool_trace_expand),
    collapse = getString(R.string.tool_trace_collapse),
    call = getString(R.string.tool_trace_call_singular),
    calls = getString(R.string.tool_trace_call_plural),
    running = getString(R.string.tool_trace_status_running),
    failed = getString(R.string.tool_trace_status_failed),
    completedWithErrors = getString(R.string.tool_trace_status_completed_with_errors),
    canceled = getString(R.string.tool_trace_status_canceled),
    completed = getString(R.string.tool_trace_status_completed),
    status = getString(R.string.tool_trace_status),
    callId = getString(R.string.tool_trace_call_id),
    connection = getString(R.string.tool_trace_connection),
    tool = getString(R.string.tool_trace_tool),
    modelTool = getString(R.string.tool_trace_model_tool),
    timing = getString(R.string.tool_trace_timing),
    error = getString(R.string.tool_trace_error),
    arguments = getString(R.string.tool_trace_arguments),
    result = getString(R.string.tool_trace_result),
    exportHeader = { count -> getString(R.string.tool_trace_export_header, count) },
    startedAt = getString(R.string.tool_trace_timing_started_at)
)

@Preview
@Composable
fun ChatInputBox(
    inputState: TextFieldState = rememberTextFieldState(),
    chatEnabled: Boolean = true,
    sendButtonEnabled: Boolean = true,
    isRunning: Boolean = false,
    thinkingEffortState: ThinkingEffortControlState? = null,
    onThinkingEffortSelected: (String?) -> Unit = {},
    promptHistoryState: PromptHistoryState = PromptHistoryState(),
    selectedAttachments: List<ChatAttachmentDraft> = emptyList(),
    onFileSelected: (String) -> Unit = {},
    onFileRemoved: (String) -> Unit = {},
    onCancelButtonClick: () -> Unit = {},
    onSendButtonClick: () -> Unit = {}
) {
    val localStyle = LocalTextStyle.current
    val mergedStyle = localStyle.merge(TextStyle(color = LocalContentColor.current))
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val draftFlush = remember { DraftFlushHandle() }
    var hasQuestionText by remember { mutableStateOf(false) }
    var showPrivateFilePicker by remember { mutableStateOf(false) }
    var historyIndex by remember { mutableStateOf(-1) }
    var stashedDraft by remember { mutableStateOf("") }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            scope.launch {
                val filePath = withContext(Dispatchers.IO) {
                    copyFileToAppDirectory(context, it)
                }
                filePath?.let { path -> onFileSelected(path) }
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 2.dp
    ) {
        Column {
            val currentQuery = inputState.text.toString()
            val historySuggestions = remember(currentQuery, promptHistoryState.enabled, promptHistoryState.entries) {
                if (promptHistoryState.enabled) {
                    filterPromptHistorySuggestions(
                        query = currentQuery,
                        entries = promptHistoryState.entries
                    )
                } else {
                    emptyList()
                }
            }
            val showHistoryControls = promptHistoryState.enabled &&
                (thinkingEffortState != null || promptHistoryState.entries.isNotEmpty())
            if (thinkingEffortState != null || showHistoryControls || historySuggestions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (historySuggestions.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(start = 8.dp, top = 4.dp, end = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                historySuggestions.forEach { suggestion ->
                                    SuggestionChip(
                                        onClick = {
                                            historyIndex = -1
                                            inputState.setTextAndPlaceCursorAtEnd(suggestion)
                                        },
                                        label = {
                                            Text(
                                                text = suggestion,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.widthIn(max = 220.dp)
                                            )
                                        }
                                    )
                                }
                            }
                        } else {
                            thinkingEffortState?.let { state ->
                                ThinkingEffortControl(
                                    state = state,
                                    onSelect = onThinkingEffortSelected
                                )
                            }
                        }
                    }
                    if (showHistoryControls) {
                        val entries = promptHistoryState.entries
                        val canGoUp = chatEnabled && entries.isNotEmpty() && historyIndex < entries.lastIndex
                        val canGoDown = chatEnabled && historyIndex >= 0
                        IconButton(
                            enabled = canGoUp,
                            onClick = {
                                if (historyIndex == -1) {
                                    draftFlush.flush(inputState)
                                    stashedDraft = inputState.text.toString()
                                }
                                val nextIndex = (historyIndex + 1).coerceAtMost(entries.lastIndex)
                                historyIndex = nextIndex
                                inputState.setTextAndPlaceCursorAtEnd(entries[nextIndex])
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = stringResource(R.string.prompt_history_previous),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = if (canGoUp) 0.78f else 0.28f
                                ),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            enabled = canGoDown,
                            onClick = {
                                val nextIndex = historyIndex - 1
                                historyIndex = nextIndex
                                val restored = if (nextIndex < 0) stashedDraft else entries[nextIndex]
                                inputState.setTextAndPlaceCursorAtEnd(restored)
                            },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.prompt_history_next),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = if (canGoDown) 0.78f else 0.28f
                                ),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            if (selectedAttachments.isNotEmpty()) {
                FileThumbnailRow(
                    selectedAttachments = selectedAttachments,
                    onFileRemoved = onFileRemoved
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    enabled = chatEnabled,
                    onClick = { showPrivateFilePicker = true }
                ) {
                    Icon(
                        imageVector = ImageVector.vectorResource(R.drawable.ic_attach_file),
                        contentDescription = stringResource(R.string.attach_file)
                    )
                }
                BoundedDraftEditor(
                    state = inputState,
                    enabled = chatEnabled,
                    textStyle = mergedStyle,
                    flushHandle = draftFlush,
                    onHasTextChange = { hasQuestionText = it },
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp),
                    placeholder = {
                        Text(
                            modifier = Modifier.alpha(0.38f),
                            text = if (chatEnabled) {
                                stringResource(R.string.ask_a_question)
                            } else {
                                stringResource(R.string.some_platforms_disabled)
                            }
                        )
                    }
                )
                IconButton(
                    enabled = isRunning || (chatEnabled && sendButtonEnabled && hasQuestionText),
                    onClick = if (isRunning) {
                        onCancelButtonClick
                    } else {
                        {
                            draftFlush.flush(inputState)
                            historyIndex = -1
                            stashedDraft = ""
                            onSendButtonClick()
                        }
                    }
                ) {
                    if (isRunning) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = stringResource(R.string.cancel_active_runs)
                        )
                    } else {
                        Icon(
                            imageVector = ImageVector.vectorResource(id = R.drawable.ic_send),
                            contentDescription = stringResource(R.string.send)
                        )
                    }
                }
            }
        }
    }
    if (showPrivateFilePicker) {
        @OptIn(ExperimentalMaterial3Api::class)
        ModalBottomSheet(onDismissRequest = { showPrivateFilePicker = false }) {
            PrivateFilesPickerSheetContent(
                onPickFilePath = onFileSelected,
                onBrowseSystemFiles = { filePickerLauncher.launch("*/*") },
                onDismiss = { showPrivateFilePicker = false }
            )
        }
    }
}

@Composable
internal fun FileThumbnailRow(
    selectedAttachments: List<ChatAttachmentDraft>,
    onFileRemoved: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
    ) {
        selectedAttachments.forEach { attachment ->
            FileThumbnail(
                attachment = attachment,
                onRemove = { onFileRemoved(attachment.sourceFilePath) }
            )
        }
    }
}

@Composable
internal fun FileThumbnail(
    attachment: ChatAttachmentDraft,
    onRemove: () -> Unit
) {
    val file = File(attachment.preparedFilePath ?: attachment.sourceFilePath)
    val isImage = isImageFile(file.extension)

    Column(
        modifier = Modifier.width(72.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (isImage) {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_image),
                    contentDescription = file.name,
                    modifier = Modifier.fillMaxSize(),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Icon(
                    imageVector = ImageVector.vectorResource(R.drawable.ic_file),
                    contentDescription = file.name,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(
                            MaterialTheme.colorScheme.error,
                            RoundedCornerShape(8.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.remove),
                        tint = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }

            if (attachment.status == ChatAttachmentDraft.Status.Preparing) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp
                )
            }
        }

        Text(
            text = file.name,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier
                .padding(top = 4.dp)
                .width(72.dp)
        )

        attachment.notice?.let { notice ->
            Text(
                text = notice,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.width(72.dp)
            )
        }

        attachment.errorMessage?.let { errorMessage ->
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.width(72.dp)
            )
        }
    }
}

internal fun copyFileToAppDirectory(context: Context, uri: android.net.Uri): String? {
    return try {
        val inputStream = context.contentResolver.openInputStream(uri) ?: return null
        val rawFileName = getFileName(context, uri)
        val sanitizedFileName = sanitizeFileName(rawFileName)

        val attachmentsDir = File(context.filesDir, "attachments")
        attachmentsDir.mkdirs()

        var targetFile = File(attachmentsDir, sanitizedFileName)

        // If file exists, append timestamp to avoid overwrites
        if (targetFile.exists()) {
            val nameWithoutExt = sanitizedFileName.substringBeforeLast(".")
            val ext = sanitizedFileName.substringAfterLast(".", "")
            val uniqueName = if (ext.isNotEmpty()) {
                "${nameWithoutExt}_${System.currentTimeMillis()}.$ext"
            } else {
                "${sanitizedFileName}_${System.currentTimeMillis()}"
            }
            targetFile = File(attachmentsDir, uniqueName)
        }

        // Verify canonical path is within attachments directory to prevent path traversal
        val attachmentsDirCanonical = attachmentsDir.canonicalPath
        val targetFileCanonical = targetFile.canonicalPath
        if (!targetFileCanonical.startsWith(attachmentsDirCanonical + File.separator) &&
            targetFileCanonical != attachmentsDirCanonical
        ) {
            return null
        }

        inputStream.use { input ->
            targetFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }

        targetFile.absolutePath
    } catch (e: Exception) {
        null
    }
}

private fun getFileName(context: Context, uri: android.net.Uri): String {
    var fileName = "attachment_${System.currentTimeMillis()}"

    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && nameIndex != -1) {
            fileName = cursor.getString(nameIndex) ?: fileName
        }
    }

    return fileName
}

private fun sanitizeFileName(fileName: String): String {
    val maxLength = 200

    // Remove path separators and ".." segments
    val withoutPathTraversal = fileName
        .replace("..", "")
        .replace("/", "")
        .replace("\\", "")

    // Keep only safe characters: alphanumerics, dash, underscore, dot
    val sanitized = withoutPathTraversal
        .filter { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' }
        .take(maxLength)
        .trim('.')

    // If sanitized name is empty, generate a fallback
    return sanitized.ifEmpty { "attachment_${System.currentTimeMillis()}" }
}

private fun isImageFile(extension: String?): Boolean {
    val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp")
    return extension?.lowercase() in imageExtensions
}

internal fun filterPromptHistorySuggestions(
    query: String,
    entries: List<String>,
    maxSuggestions: Int = 5
): List<String> {
    val trimmed = query.trim()
    if (trimmed.isEmpty() || entries.isEmpty()) return emptyList()
    val distinctEntries = entries.distinct()
    val prefixMatches = distinctEntries.filter {
        it.startsWith(trimmed, ignoreCase = true) && !it.equals(trimmed, ignoreCase = true)
    }
    val substringMatches = distinctEntries.filter {
        !it.startsWith(trimmed, ignoreCase = true) &&
            it.contains(trimmed, ignoreCase = true) &&
            !it.equals(trimmed, ignoreCase = true)
    }
    return (prefixMatches + substringMatches).take(maxSuggestions)
}

@Composable
fun ScrollToBottomButton(onClick: () -> Unit) {
    SmallFloatingActionButton(
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
    ) {
        Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.scroll_to_bottom_icon))
    }
}
