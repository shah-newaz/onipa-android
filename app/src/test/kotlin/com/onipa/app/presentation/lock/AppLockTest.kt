package com.onipa.app.presentation.lock

import android.app.Application
import android.content.Context
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppLockTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private var now = 1_000_000L

    private fun appLock() = AppLock(context) { now }

    @Test
    fun offByDefault_neverLocks() {
        val lock = appLock()
        lock.onBackgrounded()
        now += 60_000
        lock.lockIfInactive()
        assertFalse(lock.isLocked.value)
    }

    @Test
    fun immediately_locksInBackgroundAndInNewProcess() = runTest {
        val lock = appLock()
        lock.enable("1234", AppLockMode.IMMEDIATELY)
        assertFalse(lock.isLocked.value)
        now += 60_000
        lock.lockIfInactive()
        assertFalse(lock.isLocked.value)

        lock.onBackgrounded()
        assertTrue(lock.isLocked.value)
        assertFalse(lock.unlock("1235"))
        assertTrue(lock.isLocked.value)
        assertTrue(lock.unlock("1234"))
        assertFalse(lock.isLocked.value)
        assertTrue(appLock().isLocked.value)
    }

    @Test
    fun inactivity_locksAfterThirtySecondsWithoutInteraction() = runTest {
        val lock = appLock()
        lock.enable("1234", AppLockMode.AFTER_INACTIVITY)
        lock.onBackgrounded()
        assertFalse(lock.isLocked.value)
        now += 29_000
        lock.onInteraction()
        now += 29_999
        lock.lockIfInactive()
        assertFalse(lock.isLocked.value)
        now += 1
        lock.lockIfInactive()
        assertTrue(lock.isLocked.value)
    }

    @Test
    fun wrongPins_forceAWait_thatRestartAndRebootDoNotSkip() = runTest {
        val lock = appLock()
        lock.enable("1234", AppLockMode.IMMEDIATELY)
        repeat(5) { assertFalse(lock.verify("0000")) }
        assertEquals(30_000L, lock.retryDelayMillis())
        assertFalse(lock.verify("1234"))
        assertEquals(30_000L, appLock().retryDelayMillis())
        now = 5_000 // reboot
        assertEquals(30_000L, lock.retryDelayMillis())
        now += 30_000
        repeat(5) { assertFalse(lock.verify("0000")) }
        assertEquals(300_000L, lock.retryDelayMillis())
        now += 300_000
        assertTrue(lock.verify("1234"))
        assertEquals(0L, lock.retryDelayMillis())
    }

    @Test
    fun disable_needsThePin() = runTest {
        val lock = appLock()
        lock.enable("1234", AppLockMode.IMMEDIATELY)
        assertFalse(lock.disable("4321"))
        assertEquals(AppLockMode.IMMEDIATELY, lock.mode.value)
        assertTrue(lock.disable("1234"))
        assertEquals(AppLockMode.OFF, appLock().mode.value)
    }

    @Test
    fun thePinIsNotStored() = runTest {
        appLock().enable("1234", AppLockMode.IMMEDIATELY)
        val stored = context.getSharedPreferences("app_lock", Context.MODE_PRIVATE).all.values
        assertFalse(stored.any { "1234" == it.toString() })
    }
}
