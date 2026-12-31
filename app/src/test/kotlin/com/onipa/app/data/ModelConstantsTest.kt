package com.onipa.app.data

import com.onipa.app.data.model.ClientType
import com.onipa.app.util.getClientTypeDisplayName
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelConstantsTest {
    @Test
    fun `mistral defaults and display mapping`() {
        assertEquals("Mistral", ModelConstants.defaultPlatformName(ClientType.MISTRAL))
        assertEquals("https://api.mistral.ai/v1/", ModelConstants.defaultApiUrl(ClientType.MISTRAL))
        assertEquals("mistral-large-latest", ModelConstants.defaultModel(ClientType.MISTRAL))
        assertEquals("Mistral", getClientTypeDisplayName(ClientType.MISTRAL))
    }
}
