package com.onipa.app.di

import com.onipa.app.data.network.AnthropicAPI
import com.onipa.app.data.network.AnthropicAPIImpl
import com.onipa.app.data.network.GoogleAPI
import com.onipa.app.data.network.GoogleAPIImpl
import com.onipa.app.data.network.GroqAPI
import com.onipa.app.data.network.GroqAPIImpl
import com.onipa.app.data.network.NetworkClient
import com.onipa.app.data.network.OpenAIAPI
import com.onipa.app.data.network.OpenAIAPIImpl
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.client.engine.okhttp.OkHttp
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideNetworkClient(): NetworkClient = NetworkClient(OkHttp)

    @Provides
    @Singleton
    fun provideOpenAIAPI(networkClient: NetworkClient): OpenAIAPI = OpenAIAPIImpl(networkClient)

    @Provides
    @Singleton
    fun provideGroqAPI(networkClient: NetworkClient): GroqAPI = GroqAPIImpl(networkClient)

    @Provides
    @Singleton
    fun provideAnthropicAPI(networkClient: NetworkClient): AnthropicAPI = AnthropicAPIImpl(networkClient)

    @Provides
    @Singleton
    fun provideGoogleAPI(networkClient: NetworkClient): GoogleAPI = GoogleAPIImpl(networkClient)
}
