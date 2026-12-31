package com.onipa.app.presentation.lock

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.children
import com.onipa.app.R
import com.onipa.app.presentation.theme.OnipaTheme
import com.onipa.app.presentation.theme.primaryLight

/**
 * Covers [activity] with the PIN screen while [appLock] is locked. A separate window is used, and
 * the app's own UI stays composed below it, because sheets and dialogs are windows of their own that
 * an in-app overlay would not cover, and pending file pickers and permission requests must survive.
 */
class AppLockWindow(private val activity: ComponentActivity, private val appLock: AppLock) {
    private var dialog: PinDialog? = null

    /** Synchronous, so the next frame the user sees already matches the lock state. */
    fun sync() {
        if (appLock.isLocked.value) {
            hideOtherWindows()
            if (dialog == null && !activity.isFinishing) dialog = PinDialog().also { it.show() }
        } else {
            dismiss()
            WindowInspector.getGlobalWindowViews().forEach { it.alpha = 1f }
        }
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    /** Sheets and dialogs do not report touches to the activity. */
    fun trackDialogInteraction() {
        WindowInspector.getGlobalWindowViews().forEach { root ->
            val window = root.findDialogWindow() ?: return@forEach
            val callback = window.callback
            if (callback != null && callback !is InteractionCallback) window.callback = InteractionCallback(callback, appLock::onInteraction)
        }
    }

    /** Returns whether a window that was not hidden yet had to be hidden. */
    private fun hideOtherWindows(): Boolean {
        val lockView = dialog?.window?.peekDecorView()
        val visible = (WindowInspector.getGlobalWindowViews() + activity.window.decorView)
            .filter { it !== lockView && it.alpha != 0f }
        visible.forEach { it.alpha = 0f }
        return visible.isNotEmpty()
    }

    private fun View.findDialogWindow(): Window? = (this as? DialogWindowProvider)?.window
        ?: (this as? ViewGroup)?.children?.firstNotNullOfOrNull { it.findDialogWindow() }

    private inner class PinDialog : ComponentDialog(activity, R.style.Theme_Onipa_AppLock) {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setCancelable(false)
            onBackPressedDispatcher.addCallback(this) { activity.moveTaskToBack(true) }
            window?.apply {
                addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                setBackgroundDrawable(ColorDrawable(primaryLight.toArgb()))
                setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                attributes = attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
                WindowCompat.setDecorFitsSystemWindows(this, false)
                WindowCompat.getInsetsController(this, decorView).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
            setContentView(
                ComposeView(context).apply {
                    setContent {
                        OnipaTheme {
                            val wrongPin = stringResource(R.string.pin_wrong)
                            PinScreen(
                                title = stringResource(R.string.pin_enter),
                                onPinEntered = { pin -> if (appLock.unlock(pin)) null else wrongPin },
                                retryDelayMillis = appLock::retryDelayMillis
                            )
                        }
                    }
                }
            )
        }

        override fun onWindowFocusChanged(hasFocus: Boolean) {
            super.onWindowFocusChanged(hasFocus)
            // A dialog the app opened while locked would sit above this one: hide it and get back on top.
            if (!hasFocus && dialog === this && hideOtherWindows()) {
                this@AppLockWindow.dismiss()
                sync()
            }
        }
    }
}

private class InteractionCallback(
    private val base: Window.Callback,
    private val onInteraction: () -> Unit
) : Window.Callback by base {
    override fun dispatchTouchEvent(event: MotionEvent?): Boolean {
        onInteraction()
        return base.dispatchTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        onInteraction()
        return base.dispatchKeyEvent(event)
    }

    // Kotlin delegation skips Java default methods.
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) = base.onProvideKeyboardShortcuts(data, menu, deviceId)

    override fun onPointerCaptureChanged(hasCapture: Boolean) = base.onPointerCaptureChanged(hasCapture)
}
