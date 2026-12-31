package com.onipa.app.util

import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.request.HttpRequestBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlatformTimeoutTest {

    @Test
    fun `platform timeout maps to socket timeout millis`() {
        assertEquals(30_000L, platformTimeoutSecondsToSocketTimeoutMillis(30))
    }

    @Test
    fun `zero platform timeout disables socket timeout`() {
        assertNull(platformTimeoutSecondsToSocketTimeoutMillis(0))
    }

    @Test
    fun `zero platform timeout is stated on the request so the engine default stays out`() {
        val request = HttpRequestBuilder().apply { applyPlatformStreamingTimeout(0) }

        assertEquals(HttpTimeoutConfig.INFINITE_TIMEOUT_MS, request.getCapabilityOrNull(HttpTimeoutCapability)?.socketTimeoutMillis)
    }

    @Test
    fun `formatPlatformTimeout shows off when disabled`() {
        assertEquals("Off", formatPlatformTimeout(0, "Off"))
    }
}
