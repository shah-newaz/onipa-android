package com.onipa.app.presentation.lock

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

const val PIN_LENGTH = 4

enum class AppLockMode { OFF, IMMEDIATELY, AFTER_INACTIVITY }

/**
 * Decides when the app needs its PIN. This only covers the UI: background work never consults it.
 * There is no recovery path. The preference file is excluded from backups so that reinstalling or
 * clearing storage always removes the lock.
 */
@Singleton
class AppLock internal constructor(
    context: Context,
    private val elapsedRealtime: () -> Long
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context, SystemClock::elapsedRealtime)

    private val preferences = context.getSharedPreferences("app_lock", Context.MODE_PRIVATE)

    private val _mode = MutableStateFlow(readMode())
    val mode: StateFlow<AppLockMode> = _mode.asStateFlow()

    // A new process always starts locked.
    private val _isLocked = MutableStateFlow(_mode.value != AppLockMode.OFF)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private var lastInteraction = elapsedRealtime()

    fun onInteraction() {
        lastInteraction = elapsedRealtime()
    }

    fun onBackgrounded() {
        if (_mode.value == AppLockMode.IMMEDIATELY) _isLocked.value = true
    }

    fun lockIfInactive() {
        if (_mode.value == AppLockMode.AFTER_INACTIVITY && remainingInactivityMillis() <= 0) _isLocked.value = true
    }

    fun remainingInactivityMillis(): Long = INACTIVITY_MILLIS - (elapsedRealtime() - lastInteraction)

    suspend fun enable(pin: String, mode: AppLockMode) {
        require(mode != AppLockMode.OFF)
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val hash = withContext(Dispatchers.Default) { hash(pin, salt) }
        preferences.edit(commit = true) {
            clear()
            putString(KEY_SALT, salt.encode())
            putString(KEY_HASH, hash.encode())
            putString(KEY_MODE, mode.name)
        }
        onInteraction()
        _mode.value = mode
    }

    fun changeTiming(mode: AppLockMode) {
        if (mode == AppLockMode.OFF || _mode.value == AppLockMode.OFF) return
        preferences.edit(commit = true) { putString(KEY_MODE, mode.name) }
        onInteraction()
        _mode.value = mode
    }

    suspend fun disable(pin: String): Boolean {
        if (!verify(pin)) return false
        preferences.edit(commit = true) { clear() }
        _mode.value = AppLockMode.OFF
        _isLocked.value = false
        return true
    }

    suspend fun unlock(pin: String): Boolean {
        if (!verify(pin)) return false
        onInteraction()
        _isLocked.value = false
        return true
    }

    suspend fun verify(pin: String): Boolean {
        if (retryDelayMillis() > 0) return false
        val salt = preferences.getString(KEY_SALT, null)?.decode() ?: return false
        val expected = preferences.getString(KEY_HASH, null)?.decode() ?: return false
        // Counted before checking, so killing the app mid-check does not grant a free guess.
        preferences.edit(commit = true) {
            putInt(KEY_FAILURES, preferences.getInt(KEY_FAILURES, 0) + 1)
            putLong(KEY_FAILED_AT, elapsedRealtime())
        }
        val matches = MessageDigest.isEqual(expected, withContext(Dispatchers.Default) { hash(pin, salt) })
        if (matches) {
            preferences.edit(commit = true) {
                remove(KEY_FAILURES)
                remove(KEY_FAILED_AT)
            }
        }
        return matches
    }

    /** Uses the monotonic clock, so changing the phone's time does not shorten the wait. */
    fun retryDelayMillis(): Long {
        val failures = preferences.getInt(KEY_FAILURES, 0)
        if (failures == 0 || failures % ATTEMPTS_PER_ROUND != 0) return 0
        val wait = if (failures == ATTEMPTS_PER_ROUND) SHORT_WAIT_MILLIS else LONG_WAIT_MILLIS
        val now = elapsedRealtime()
        if (preferences.getLong(KEY_FAILED_AT, 0) > now) {
            // The clock restarts on reboot; the wait starts over.
            preferences.edit(commit = true) { putLong(KEY_FAILED_AT, now) }
        }
        return (wait - (now - preferences.getLong(KEY_FAILED_AT, 0))).coerceAtLeast(0)
    }

    private fun readMode(): AppLockMode {
        if (!preferences.contains(KEY_HASH) || !preferences.contains(KEY_SALT)) return AppLockMode.OFF
        val stored = preferences.getString(KEY_MODE, null)
        return AppLockMode.entries.find { it.name == stored } ?: AppLockMode.IMMEDIATELY
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(pin.toCharArray(), salt, 100_000, 256))
        .encoded

    private fun ByteArray.encode() = Base64.encodeToString(this, Base64.NO_WRAP)

    private fun String.decode() = Base64.decode(this, Base64.NO_WRAP)

    companion object {
        const val INACTIVITY_MILLIS = 30_000L
        const val ATTEMPTS_PER_ROUND = 5
        const val SHORT_WAIT_MILLIS = 30_000L
        const val LONG_WAIT_MILLIS = 5 * 60_000L
        private const val KEY_MODE = "mode"
        private const val KEY_SALT = "salt"
        private const val KEY_HASH = "hash"
        private const val KEY_FAILURES = "failures"
        private const val KEY_FAILED_AT = "failed_at"
    }
}
