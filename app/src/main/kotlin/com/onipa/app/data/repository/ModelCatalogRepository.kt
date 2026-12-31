package com.onipa.app.data.repository

import com.onipa.app.data.catalog.CatalogEntry

interface ModelCatalogRepository {
    suspend fun getVisibleEntries(): List<CatalogEntry>

    suspend fun getCachedVisibleEntries(): List<CatalogEntry> = getVisibleEntries()
}
