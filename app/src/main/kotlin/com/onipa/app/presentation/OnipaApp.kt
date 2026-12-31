package com.onipa.app.presentation

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.util.Log
import android.widget.Toast
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.onipa.app.R
import com.onipa.app.data.backup.SanitizedChatBackup
import com.onipa.app.data.database.dao.AgentPersistenceDao
import com.onipa.app.data.database.dao.AgentRunDao
import com.onipa.app.data.database.dao.MessageV2Dao
import com.onipa.app.data.image.GeneratedImageBitmaps
import com.onipa.app.data.image.GeneratedImageStore
import com.onipa.app.data.localmodel.PendingLocalPlatformActivator
import com.onipa.app.data.localruntime.DeviceSocResolver
import com.onipa.app.data.localruntime.LocalRuntime
import com.onipa.app.data.localruntime.NpuRuntimeLibraries
import com.onipa.app.data.repository.LocalModelRepository
import com.onipa.app.data.repository.SecretMigrationError
import com.onipa.app.data.repository.SettingRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltAndroidApp
class OnipaApp :
    Application(),
    Configuration.Provider {
    // TODO Delete when https://github.com/google/dagger/issues/3601 is resolved.
    @Inject
    @ApplicationContext
    lateinit var context: Context

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Volatile
    var secretMigrationErrors: List<SecretMigrationError> = emptyList()
        private set

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        SanitizedChatBackup.restoreIfPresent(this)
        super.onCreate()
        registerActivityLifecycleCallbacks(AppForegroundTracker)
        StartupRecoveryGate.start(applicationScope) {
            runCatching {
                NpuRuntimeLibraries(this@OnipaApp).removeObsoleteDispatch(DeviceSocResolver.resolve(this@OnipaApp))
            }.onFailure { error ->
                Log.w(TAG, "Unable to clean retired NPU dispatch files.", error)
            }
            val startup = startupDependencies()
            startup.pendingLocalPlatformActivator().start()
            secretMigrationErrors = runStartupMaintenance(
                interruptPersistedWork = {
                    val interruptedAt = System.currentTimeMillis() / 1000
                    startup.agentRunDao().interruptActiveRuns(interruptedAt)
                    startup.agentPersistenceDao().cancelInterruptedToolEvents(interruptedAt)
                },
                migrateSecrets = startup.settingRepository()::migrateSecrets
            )
            if (secretMigrationErrors.isNotEmpty()) {
                runCatching {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            this@OnipaApp,
                            R.string.credential_migration_warning,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }.onFailure { error ->
                    Log.e(TAG, "Unable to show credential migration warning.", error)
                }
            }
            runCatching {
                GeneratedImageStore(this@OnipaApp).deleteUnused(startup.messageV2Dao()::isGeneratedImageUsed)
            }.onFailure { error ->
                Log.w(TAG, "Unable to clean unused generated images.", error)
            }
            startup.localModelRepository().reconcile()
            startup.localModelRepository().awaitActiveDownloadScheduling()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        GeneratedImageBitmaps.trim(level)
        applicationScope.launch {
            trimLocalRuntimeForMemory(level, startupDependencies().localRuntime())
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    private fun startupDependencies(): StartupDependencies = EntryPointAccessors.fromApplication(
        this,
        StartupDependencies::class.java
    )

    private companion object {
        const val TAG = "OnipaApp"
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface StartupDependencies {
    fun pendingLocalPlatformActivator(): PendingLocalPlatformActivator
    fun localModelRepository(): LocalModelRepository
    fun settingRepository(): SettingRepository
    fun agentRunDao(): AgentRunDao
    fun agentPersistenceDao(): AgentPersistenceDao
    fun localRuntime(): LocalRuntime
    fun messageV2Dao(): MessageV2Dao
}

object StartupRecoveryGate {
    @Volatile
    private var job: Job? = null

    fun start(scope: CoroutineScope, block: suspend () -> Unit) {
        job = scope.launch { block() }
    }

    suspend fun await() {
        job?.join()
    }
}

@Suppress("DEPRECATION")
internal suspend fun trimLocalRuntimeForMemory(level: Int, runtime: LocalRuntime) {
    if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
        runtime.trimIdleEngine()
    }
}

internal suspend fun runStartupMaintenance(
    interruptPersistedWork: suspend () -> Unit,
    migrateSecrets: suspend () -> List<SecretMigrationError>
): List<SecretMigrationError> {
    interruptPersistedWork()
    return try {
        migrateSecrets()
    } catch (error: Exception) {
        listOf(SecretMigrationError("startup", error.message ?: "Credential migration failed."))
    }
}
