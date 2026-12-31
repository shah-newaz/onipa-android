package com.onipa.app.di

import android.content.Context
import com.onipa.app.BuildConfig
import com.onipa.app.data.network.NetworkClient
import com.onipa.app.data.repository.ModelCatalogRepository
import com.onipa.app.data.repository.ModelCatalogRepositoryImpl
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ModelCatalogModule {

    @Provides
    @Singleton
    fun provideModelCatalogRepository(
        @ApplicationContext context: Context,
        networkClient: NetworkClient
    ): ModelCatalogRepository = ModelCatalogRepositoryImpl(
        context = context,
        networkClient = networkClient,
        appVersionName = BuildConfig.VERSION_NAME
    )
}
