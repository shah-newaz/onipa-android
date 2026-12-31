package com.onipa.app.data.repository

import androidx.work.WorkInfo
import com.onipa.app.data.catalog.CatalogEntry
import com.onipa.app.data.database.entity.LocalModel
import com.onipa.app.data.localmodel.ResolvedModelDownload
import kotlinx.coroutines.flow.Flow

interface LocalModelRepository {
    fun observeAll(): Flow<List<LocalModel>>
    fun observeWorkInfos(): Flow<List<WorkInfo>>
    suspend fun getById(catalogEntryId: String): LocalModel?
    suspend fun resolveDownloadedPath(catalogEntryId: String): String?
    suspend fun startDownload(entry: CatalogEntry)
    suspend fun startDownload(entry: CatalogEntry, resolved: ResolvedModelDownload)
    suspend fun cancelDownload(catalogEntryId: String)
    suspend fun deleteModel(catalogEntryId: String)
    suspend fun totalStorageUsed(): Long
    suspend fun reconcile()
    suspend fun awaitActiveDownloadScheduling() = Unit
    fun diskPartialBytes(record: LocalModel): Long = 0L
}
