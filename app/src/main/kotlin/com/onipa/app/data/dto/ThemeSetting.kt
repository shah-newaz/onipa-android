package com.onipa.app.data.dto

import com.onipa.app.data.model.AppTheme
import com.onipa.app.data.model.DynamicTheme
import com.onipa.app.data.model.ThemeMode

data class ThemeSetting(
    val dynamicTheme: DynamicTheme = DynamicTheme.OFF,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val appTheme: AppTheme = AppTheme.DEFAULT
)
