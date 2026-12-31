package com.onipa.app.presentation.lock

import android.app.AlertDialog
import android.graphics.Bitmap
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import com.onipa.app.presentation.ui.main.MainActivity
import java.io.File
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Drives the real MainActivity, so it covers the wiring and not just the rules. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class AppLockActivityTest {
    private lateinit var appLock: AppLock

    @Test
    fun immediately_backgroundingCoversEverything_andThePinUncoversIt() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { appLock = it.appLock }
            scenario.onActivity { runBlocking { appLock.enable("1234", AppLockMode.IMMEDIATELY) } }
            idle()
            scenario.onActivity {
                assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                assertEquals(1f, it.window.decorView.alpha)
            }

            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.onActivity { assertEquals(0f, it.window.decorView.alpha) }
            scenario.moveToState(Lifecycle.State.RESUMED)
            idle()
            scenario.onActivity { assertEquals(1, WindowInspector.getGlobalWindowViews().count { view -> view.alpha != 0f }) }

            scenario.onActivity { assertFalse(runBlocking { appLock.unlock("1235") }) }
            idle()
            assertTrue(ShadowDialog.getLatestDialog().isShowing)

            scenario.onActivity { assertTrue(runBlocking { appLock.unlock("1234") }) }
            idle()
            assertFalse(ShadowDialog.getLatestDialog().isShowing)
            scenario.onActivity { assertEquals(1f, it.window.decorView.alpha) }
        }
    }

    @Test
    fun aDialogOfTheAppIsHiddenToo() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { appLock = it.appLock }
            scenario.onActivity {
                runBlocking { appLock.enable("1234", AppLockMode.IMMEDIATELY) }
                val dialog = AlertDialog.Builder(it).setMessage("private").show()
                idle()
                appLock.onBackgrounded()
                idle()
                assertEquals(0f, dialog.window!!.decorView.alpha)
                runBlocking { appLock.unlock("1234") }
                idle()
                assertEquals(1f, dialog.window!!.decorView.alpha)
                dialog.dismiss()
            }
        }
    }

    @Test
    fun inactivity_locksWhileTheAppIsOpen() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { appLock = it.appLock }
            scenario.onActivity { runBlocking { appLock.enable("1234", AppLockMode.AFTER_INACTIVITY) } }
            idle()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
            scenario.onActivity { it.onUserInteraction() }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
            assertFalse(appLock.isLocked.value)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(11))
            assertTrue(appLock.isLocked.value)
            assertTrue(ShadowDialog.getLatestDialog().isShowing)
        }
    }

    @Test
    fun rotationWhileUnlocked_staysUnlocked_andWhileLocked_staysLocked() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { appLock = it.appLock }
            scenario.onActivity { runBlocking { appLock.enable("1234", AppLockMode.IMMEDIATELY) } }
            scenario.recreate()
            assertFalse(appLock.isLocked.value)

            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.recreate()
            idle()
            assertTrue(ShadowDialog.getLatestDialog().isShowing)
            scenario.onActivity { assertEquals(0f, it.window.decorView.alpha) }
        }
    }

    @Test
    fun lockScreen_portrait() = capture("portrait")

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-420dpi")
    fun lockScreen_landscape() = capture("landscape")

    @Test
    @Config(qualifiers = "w320dp-h533dp-night-320dpi")
    fun lockScreen_smallDark() = capture("small-dark")

    private fun capture(name: String) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { appLock = it.appLock }
            scenario.onActivity { runBlocking { appLock.enable("1234", AppLockMode.IMMEDIATELY) } }
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            idle()
            scenario.onActivity {
                val view = WindowInspector.getGlobalWindowViews().single { view -> view.alpha != 0f }
                view.save(name)
            }
        }
    }

    private fun View.save(name: String) {
        assertTrue(width > 0 && height > 0)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        draw(android.graphics.Canvas(bitmap))
        // The cover has to be opaque in every corner.
        listOf(0 to 0, width - 1 to 0, 0 to height - 1, width - 1 to height - 1).forEach { (x, y) ->
            assertEquals(255, bitmap.getPixel(x, y) ushr 24)
        }
        val file = File("build/reports/app-lock/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
}
