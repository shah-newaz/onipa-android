package com.onipa.app.data.model

enum class AppTheme {
    DEFAULT,
    PAPYRUS;

    companion object {
        fun getByValue(value: Int) = entries.firstOrNull { it.ordinal == value }
    }
}
