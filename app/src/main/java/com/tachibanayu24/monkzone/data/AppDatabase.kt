package com.tachibanayu24.monkzone.data

import androidx.room.Database
import androidx.room.RoomDatabase
import com.tachibanayu24.monkzone.data.dao.BleDeviceDao
import com.tachibanayu24.monkzone.data.entity.BleDevice

@Database(
    entities = [BleDevice::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bleDeviceDao(): BleDeviceDao
}
