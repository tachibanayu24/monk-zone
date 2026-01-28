package com.tachibanayu24.monkzone.di

import android.content.Context
import androidx.room.Room
import com.tachibanayu24.monkzone.data.AppDatabase
import com.tachibanayu24.monkzone.data.dao.BleDeviceDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "monk_zone_db"
        )
            .fallbackToDestructiveMigration() // Allow schema changes during development
            .build()
    }

    @Provides
    fun provideBleDeviceDao(database: AppDatabase): BleDeviceDao {
        return database.bleDeviceDao()
    }
}
