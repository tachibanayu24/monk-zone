package com.tachibanayu24.monkzone.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.tachibanayu24.monkzone.data.entity.BleDevice
import kotlinx.coroutines.flow.Flow

@Dao
interface BleDeviceDao {
    @Query("SELECT * FROM ble_devices ORDER BY lastSeenTimestamp DESC")
    fun getAllDevices(): Flow<List<BleDevice>>

    @Query("SELECT * FROM ble_devices WHERE isSelected = 1 LIMIT 1")
    fun getSelectedDevice(): Flow<BleDevice?>

    @Query("SELECT * FROM ble_devices WHERE macAddress = :macAddress")
    suspend fun getDeviceByMac(macAddress: String): BleDevice?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDevice(device: BleDevice)

    @Update
    suspend fun updateDevice(device: BleDevice)

    @Query("UPDATE ble_devices SET isSelected = 0")
    suspend fun clearSelection()

    @Query("UPDATE ble_devices SET isSelected = 1 WHERE macAddress = :macAddress")
    suspend fun selectDevice(macAddress: String)

    @Query("UPDATE ble_devices SET lastSeenRssi = :rssi, lastSeenTimestamp = :timestamp WHERE macAddress = :macAddress")
    suspend fun updateRssi(macAddress: String, rssi: Int, timestamp: Long)

    @Query("DELETE FROM ble_devices WHERE macAddress = :macAddress")
    suspend fun deleteDevice(macAddress: String)

    @Query("UPDATE ble_devices SET customName = :customName WHERE macAddress = :macAddress")
    suspend fun updateCustomName(macAddress: String, customName: String?)
}
