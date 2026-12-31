package com.onipa.app.di

import android.content.Context
import com.onipa.app.BuildConfig
import com.onipa.app.data.database.dao.LocalModelDao
import com.onipa.app.data.huggingface.HuggingFaceOAuthConfig
import com.onipa.app.data.huggingface.HuggingFaceTokenStore
import com.onipa.app.data.localmodel.GatedDownloadCoordinator
import com.onipa.app.data.localmodel.LocalModelDownloadProber
import com.onipa.app.data.localmodel.LocalModelDownloadProberImpl
import com.onipa.app.data.localruntime.LocalRuntime
import com.onipa.app.data.repository.LocalModelRepository
import com.onipa.app.data.repository.LocalModelRepositoryImpl
import com.onipa.app.presentation.ui.localmodel.HuggingFaceAuthClient
import com.onipa.app.presentation.ui.localmodel.HuggingFaceAuthClientImpl
import com.onipa.app.presentation.ui.localmodel.LocalDownloadGuards
import com.onipa.app.presentation.ui.localmodel.LocalDownloadGuardsImpl
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers

@Module
@InstallIn(SingletonComponent::class)
object LocalModelModule {

    @Provides
    @Singleton
    fun provideLocalModelDownloadProber(
        impl: LocalModelDownloadProberImpl
    ): LocalModelDownloadProber = impl

    @Provides
    @Singleton
    fun provideGatedDownloadCoordinator(
        tokenStore: HuggingFaceTokenStore,
        prober: LocalModelDownloadProber
    ): GatedDownloadCoordinator = GatedDownloadCoordinator(
        tokenStore = tokenStore,
        prober = prober,
        isOAuthConfigured = {
            HuggingFaceOAuthConfig.isConfigured(
                BuildConfig.HF_OAUTH_CLIENT_ID,
                BuildConfig.HF_OAUTH_REDIRECT_URI
            )
        },
        ioDispatcher = Dispatchers.IO
    )

    @Provides
    @Singleton
    fun provideLocalDownloadGuards(
        impl: LocalDownloadGuardsImpl
    ): LocalDownloadGuards = impl

    @Provides
    fun provideHuggingFaceAuthClient(
        impl: HuggingFaceAuthClientImpl
    ): HuggingFaceAuthClient = impl

    @Provides
    @Singleton
    fun provideLocalModelRepository(
        @ApplicationContext context: Context,
        localModelDao: LocalModelDao,
        @DeviceSocModel
        deviceSocModel: String,
        localRuntime: LocalRuntime
    ): LocalModelRepository = LocalModelRepositoryImpl(
        context = context,
        localModelDao = localModelDao,
        deviceSocModel = deviceSocModel,
        ioDispatcher = Dispatchers.IO,
        localRuntime = localRuntime
    )
}
