package com.onipa.app.presentation.lock

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.onipa.app.R
import com.onipa.app.presentation.common.RadioItem
import com.onipa.app.presentation.common.SettingItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class AppLockViewModel @Inject constructor(val appLock: AppLock) : ViewModel()

private sealed interface PinStep {
    data object ConfirmDisable : PinStep
    data object ConfirmChange : PinStep
    data class Choose(val mode: AppLockMode) : PinStep
    data class Repeat(val mode: AppLockMode, val pin: String) : PinStep
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppLockSetting(appLock: AppLock = hiltViewModel<AppLockViewModel>().appLock) {
    val mode by appLock.mode.collectAsStateWithLifecycle()
    var isSheetOpen by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf<PinStep?>(null) }

    SettingItem(
        title = stringResource(R.string.app_lock_require_pin),
        description = mode.title(),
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
                    .padding(start = 16.dp, end = 16.dp, bottom = 32.dp)
            ) {
                Text(
                    text = stringResource(R.string.app_lock_require_pin),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier
                        .semantics { heading() }
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                )
                AppLockMode.entries.forEach { option ->
                    RadioItem(
                        title = option.title(),
                        description = option.description(),
                        value = option.name,
                        selected = option == mode
                    ) {
                        when {
                            option == mode -> Unit
                            option == AppLockMode.OFF -> step = PinStep.ConfirmDisable
                            mode == AppLockMode.OFF -> step = PinStep.Choose(option)
                            else -> appLock.changeTiming(option)
                        }
                        isSheetOpen = false
                    }
                }
                if (mode != AppLockMode.OFF) {
                    TextButton(
                        onClick = {
                            step = PinStep.ConfirmChange
                            isSheetOpen = false
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Text(stringResource(R.string.app_lock_change_pin))
                    }
                }
            }
        }
    }

    step?.let { current ->
        PinStepDialog(current, appLock, onStep = { step = it })
    }
}

@Composable
private fun PinStepDialog(step: PinStep, appLock: AppLock, onStep: (PinStep?) -> Unit) {
    val wrongPin = stringResource(R.string.pin_wrong)
    var mismatch by remember { mutableStateOf(false) }
    Dialog(
        onDismissRequest = { onStep(null) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        key(step) {
            when (step) {
                PinStep.ConfirmDisable, PinStep.ConfirmChange -> PinScreen(
                    title = stringResource(R.string.pin_enter_current),
                    retryDelayMillis = appLock::retryDelayMillis,
                    onNavigateBack = { onStep(null) },
                    onPinEntered = { pin ->
                        val accepted = if (step == PinStep.ConfirmDisable) appLock.disable(pin) else appLock.verify(pin)
                        if (accepted) onStep(if (step == PinStep.ConfirmDisable) null else PinStep.Choose(appLock.mode.value))
                        if (accepted) null else wrongPin
                    }
                )

                is PinStep.Choose -> PinScreen(
                    title = stringResource(R.string.pin_choose),
                    message = stringResource(if (mismatch) R.string.pin_mismatch else R.string.pin_no_recovery),
                    onNavigateBack = { onStep(null) },
                    onPinEntered = { pin ->
                        onStep(PinStep.Repeat(step.mode, pin))
                        null
                    }
                )

                is PinStep.Repeat -> PinScreen(
                    title = stringResource(R.string.pin_repeat),
                    message = stringResource(R.string.pin_no_recovery),
                    onNavigateBack = { onStep(null) },
                    onPinEntered = { pin ->
                        mismatch = pin != step.pin
                        if (mismatch) {
                            onStep(PinStep.Choose(step.mode))
                        } else {
                            appLock.enable(pin, step.mode)
                            onStep(null)
                        }
                        null
                    }
                )
            }
        }
    }
}

@Composable
private fun AppLockMode.title(): String = stringResource(
    when (this) {
        AppLockMode.OFF -> R.string.app_lock_off
        AppLockMode.IMMEDIATELY -> R.string.app_lock_immediately
        AppLockMode.AFTER_INACTIVITY -> R.string.app_lock_after_inactivity
    }
)

@Composable
private fun AppLockMode.description(): String? = when (this) {
    AppLockMode.OFF -> null
    AppLockMode.IMMEDIATELY -> stringResource(R.string.app_lock_immediately_description)
    AppLockMode.AFTER_INACTIVITY -> stringResource(R.string.app_lock_after_inactivity_description)
}
