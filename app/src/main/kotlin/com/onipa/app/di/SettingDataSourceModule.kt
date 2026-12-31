package com.onipa.app.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.onipa.app.data.datastore.SettingDataSource
import com.onipa.app.data.datastore.SettingDataSourceImpl
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SettingDataSourceModule {
    @Provides
    @Singleton
    fun provideSettingDataStore(dataStore: DataStore<Preferences>): SettingDataSource = SettingDataSourceImpl(dataStore)
}
