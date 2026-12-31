package com.onipa.app.presentation.lock

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

/** The on-screen keyboard is another app's window, so typing does not count as activity by itself. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ReportTyping(onInteraction: () -> Unit, content: @Composable () -> Unit) {
    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            nextHandler.startInputMethod(
                object : PlatformTextInputMethodRequest {
                    override fun createInputConnection(outAttributes: EditorInfo): InputConnection = ReportingInputConnection(request.createInputConnection(outAttributes), onInteraction)
                }
            )
        },
        content = content
    )
}

private class ReportingInputConnection(
    target: InputConnection,
    private val onInteraction: () -> Unit
) : InputConnectionWrapper(target, true) {
    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        onInteraction()
        return super.commitText(text, newCursorPosition)
    }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
        onInteraction()
        return super.setComposingText(text, newCursorPosition)
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        onInteraction()
        return super.deleteSurroundingText(beforeLength, afterLength)
    }

    override fun sendKeyEvent(event: android.view.KeyEvent?): Boolean {
        onInteraction()
        return super.sendKeyEvent(event)
    }
}
