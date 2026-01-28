package com.tachibanayu24.monkzone.di

import android.content.Context
import com.tachibanayu24.monkzone.data.dao.BleDeviceDao
import com.tachibanayu24.monkzone.data.repository.DeviceRepository
import com.tachibanayu24.monkzone.data.repository.SettingsRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RepositoryModule {

    @Provides
    @Singleton
    fun provideSettingsRepository(@ApplicationContext context: Context): SettingsRepository {
        return SettingsRepository(context)
    }

    @Provides
    @Singleton
    fun provideDeviceRepository(bleDeviceDao: BleDeviceDao): DeviceRepository {
        return DeviceRepository(bleDeviceDao)
    }
}
