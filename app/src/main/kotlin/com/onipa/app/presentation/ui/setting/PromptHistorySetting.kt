package com.onipa.app.presentation.ui.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.onipa.app.R
import com.onipa.app.data.datastore.PromptHistoryState
import com.onipa.app.data.datastore.PromptHistoryStore
import com.onipa.app.presentation.common.SettingItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class PromptHistoryViewModel @Inject constructor(
    private val promptHistoryStore: PromptHistoryStore
) : ViewModel() {
    val state: StateFlow<PromptHistoryState> = promptHistoryStore.state.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PromptHistoryState()
    )

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { promptHistoryStore.setEnabled(enabled) }
    }

    fun setLimit(limit: Int) {
        viewModelScope.launch { promptHistoryStore.setLimit(limit) }
    }

    fun clear() {
        viewModelScope.launch { promptHistoryStore.clear() }
    }

    fun recordSent(text: String) {
        viewModelScope.launch { promptHistoryStore.recordSent(text) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PromptHistorySetting(
    viewModel: PromptHistoryViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var isSheetOpen by remember { mutableStateOf(false) }

    SettingItem(
        title = stringResource(R.string.prompt_history_title),
        description = if (state.enabled) {
            stringResource(R.string.prompt_history_summary_enabled, state.limit)
        } else {
            stringResource(R.string.prompt_history_summary_disabled)
        },
        onItemClick = { isSheetOpen = true },
        showTrailingIcon = true,
        showLeadingIcon = false
    )

    if (isSheetOpen) {
        ModalBottomSheet(onDismissRequest = { isSheetOpen = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 32.dp)
            ) {
                Text(
                    text = stringResource(R.string.prompt_history_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier
                        .semantics { heading() }
                        .padding(vertical = 8.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.prompt_history_enable),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Switch(
                        checked = state.enabled,
                        onCheckedChange = viewModel::setEnabled
                    )
                }
                Text(
                    text = stringResource(R.string.prompt_history_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                if (state.enabled) {
                    Text(
                        text = stringResource(R.string.prompt_history_limit_value, state.limit),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = state.limit.toFloat(),
                        onValueChange = { viewModel.setLimit(it.roundToInt()) },
                        valueRange = PromptHistoryState.MIN_LIMIT.toFloat()..PromptHistoryState.MAX_LIMIT.toFloat(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(
                        onClick = viewModel::clear,
                        enabled = state.entries.isNotEmpty()
                    ) {
                        Text(stringResource(R.string.prompt_history_clear))
                    }
                }
            }
        }
    }
}
