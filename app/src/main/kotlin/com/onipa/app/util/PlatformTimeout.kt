package com.onipa.app.util

import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder

internal fun platformTimeoutSecondsToSocketTimeoutMillis(timeoutSeconds: Int): Long? = when {
    timeoutSeconds <= 0 -> null
    else -> timeoutSeconds * 1_000L
}

internal fun HttpRequestBuilder.applyPlatformStreamingTimeout(timeoutSeconds: Int) {
    // "Off" has to be stated: a request without any timeout gets the CIO engine's own 15-second limit.
    timeout {
        socketTimeoutMillis = platformTimeoutSecondsToSocketTimeoutMillis(timeoutSeconds) ?: HttpTimeoutConfig.INFINITE_TIMEOUT_MS
    }
}

internal fun formatPlatformTimeout(timeoutSeconds: Int, offLabel: String): String = when {
    timeoutSeconds <= 0 -> offLabel
    else -> "$timeoutSeconds sec"
}
