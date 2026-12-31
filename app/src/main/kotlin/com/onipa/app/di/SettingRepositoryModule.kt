package com.onipa.app.di

import com.onipa.app.data.context.ModelCapacityCache
import com.onipa.app.data.database.dao.ChatPlatformModelV2Dao
import com.onipa.app.data.database.dao.PlatformV2Dao
import com.onipa.app.data.datastore.SettingDataSource
import com.onipa.app.data.repository.SettingRepository
import com.onipa.app.data.repository.SettingRepositoryImpl
import com.onipa.app.data.security.AndroidSecretVault
import com.onipa.app.data.security.SecretVault
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SettingRepositoryModule {

    @Provides
    @Singleton
    fun provideSecretVault(androidSecretVault: AndroidSecretVault): SecretVault = androidSecretVault

    @Provides
    @Singleton
    fun provideSettingRepository(
        settingDataSource: SettingDataSource,
        platformV2Dao: PlatformV2Dao,
        chatPlatformModelV2Dao: ChatPlatformModelV2Dao,
        secretVault: SecretVault,
        modelCapacityCache: ModelCapacityCache
    ): SettingRepository = SettingRepositoryImpl(
        settingDataSource,
        platformV2Dao,
        chatPlatformModelV2Dao,
        secretVault,
        modelCapacityCache
    )
}
