package com.onipa.app.presentation.theme

import android.app.UiModeManager
import com.onipa.app.data.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeModeSyncTest {
    @Test
    fun themeModesMapToApplicationNightModes() {
        assertEquals(UiModeManager.MODE_NIGHT_NO, ThemeMode.LIGHT.toApplicationNightMode())
        assertEquals(UiModeManager.MODE_NIGHT_YES, ThemeMode.DARK.toApplicationNightMode())
        assertEquals(UiModeManager.MODE_NIGHT_AUTO, ThemeMode.SYSTEM.toApplicationNightMode())
    }
}
