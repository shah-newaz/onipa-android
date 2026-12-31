package com.onipa.app.di

import android.content.Context
import com.onipa.app.data.localruntime.DeviceSocResolver
import com.onipa.app.data.localruntime.LocalEngineHolder
import com.onipa.app.data.localruntime.LocalRuntime
import com.onipa.app.data.localruntime.LocalRuntimeImpl
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object LocalRuntimeModule {
    @Provides
    @Singleton
    fun provideLocalRuntime(
        @ApplicationContext context: Context,
        @DeviceSocModel deviceSocModel: String
    ): LocalRuntime = LocalEngineHolder(LocalRuntimeImpl(context, deviceSocModel))

    @Provides
    @Singleton
    @DeviceSocModel
    fun provideDeviceSocModel(
        @ApplicationContext context: Context
    ): String = DeviceSocResolver.resolve(context)
}
