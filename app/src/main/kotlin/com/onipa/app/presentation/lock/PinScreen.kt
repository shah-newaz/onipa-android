package com.onipa.app.presentation.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.onipa.app.R
import com.onipa.app.presentation.theme.primaryLight
import com.onipa.app.presentation.theme.primaryLightMediumContrast
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val KEY_SIZE = 72.dp
private val KEY_GAP = 16.dp

/**
 * Full-screen, opaque PIN pad in the app's green. [onPinEntered] runs as soon as the last digit is
 * typed and returns an error to show, or null when the PIN was accepted.
 */
@Composable
fun PinScreen(
    title: String,
    onPinEntered: suspend (String) -> String?,
    modifier: Modifier = Modifier,
    message: String? = null,
    retryDelayMillis: () -> Long = { 0L },
    onNavigateBack: (() -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var isChecking by remember { mutableStateOf(false) }
    var waitMillis by remember { mutableLongStateOf(retryDelayMillis()) }

    LaunchedEffect(waitMillis > 0) {
        while (waitMillis > 0) {
            delay(500)
            waitMillis = retryDelayMillis()
        }
    }

    val isEnabled = !isChecking && waitMillis <= 0
    val onDigit: (Int) -> Unit = { digit ->
        if (!isChecking && pin.length < PIN_LENGTH) {
            error = null
            pin += digit
            if (pin.length == PIN_LENGTH) {
                isChecking = true
                scope.launch {
                    error = onPinEntered(pin)
                    pin = ""
                    waitMillis = retryDelayMillis()
                    isChecking = false
                }
            }
        }
    }
    val status = if (waitMillis > 0) {
        val seconds = ((waitMillis + 999) / 1000).toInt()
        pluralStringResource(R.plurals.pin_try_again_in, seconds, seconds)
    } else {
        error ?: message.orEmpty()
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = if (isSystemInDarkTheme()) primaryLightMediumContrast else primaryLight,
        contentColor = Color.White
    ) {
        BoxWithConstraints(Modifier.safeDrawingPadding()) {
            // Four rows have to fit a landscape phone.
            val compactKeySize = ((maxHeight - 24.dp - 8.dp * 3) / 4).coerceIn(48.dp, KEY_SIZE)
            if (maxHeight < 560.dp && maxWidth > maxHeight) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PinHeader(title, status, pin.length, Modifier.weight(1f))
                    PinKeypad(isEnabled, pin.isNotEmpty(), onDigit, { pin = pin.dropLast(1) }, Modifier.weight(1f), compactKeySize, 8.dp)
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    PinHeader(title, status, pin.length)
                    PinKeypad(isEnabled, pin.isNotEmpty(), onDigit, { pin = pin.dropLast(1) })
                }
            }
            onNavigateBack?.let {
                IconButton(onClick = it, modifier = Modifier.padding(4.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.go_back))
                }
            }
        }
    }
}

@Composable
private fun PinHeader(title: String, status: String, enteredCount: Int, modifier: Modifier = Modifier) {
    val progress = stringResource(R.string.pin_digits_entered, enteredCount, PIN_LENGTH)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .semantics { heading() }
        )
        Row(
            modifier = Modifier
                .padding(vertical = 24.dp)
                .clearAndSetSemantics { contentDescription = progress },
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            repeat(PIN_LENGTH) { index ->
                Box(
                    Modifier
                        .size(16.dp)
                        .border(2.dp, Color.White, CircleShape)
                        .background(if (index < enteredCount) Color.White else Color.Transparent, CircleShape)
                )
            }
        }
        // Reserves its lines so the keypad does not move when a message appears.
        Text(
            text = status,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            minLines = 2,
            modifier = Modifier
                .widthIn(max = 360.dp)
                .heightIn(min = 40.dp)
                .padding(horizontal = 24.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
}

@Composable
private fun PinKeypad(
    enabled: Boolean,
    canDelete: Boolean,
    onDigit: (Int) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    keySize: Dp = KEY_SIZE,
    gap: Dp = KEY_GAP
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap), horizontalAlignment = Alignment.CenterHorizontally) {
        listOf(1..3, 4..6, 7..9).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap * 1.5f)) {
                row.forEach { DigitKey(it, enabled, keySize, onDigit) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap * 1.5f)) {
            Spacer(Modifier.size(keySize))
            DigitKey(0, enabled, keySize, onDigit)
            IconButton(onClick = onDelete, enabled = enabled && canDelete, modifier = Modifier.size(keySize)) {
                Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = stringResource(R.string.pin_delete_digit))
            }
        }
    }
}

@Composable
private fun DigitKey(digit: Int, enabled: Boolean, size: Dp, onDigit: (Int) -> Unit) {
    Surface(
        onClick = { onDigit(digit) },
        enabled = enabled,
        modifier = Modifier.size(size),
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.12f),
        contentColor = Color.White.copy(alpha = if (enabled) 1f else 0.6f)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(digit.toString(), style = MaterialTheme.typography.headlineMedium)
        }
    }
}
