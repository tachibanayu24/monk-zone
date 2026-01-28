package com.tachibanayu24.monkzone.data.repository

import com.tachibanayu24.monkzone.data.dao.BleDeviceDao
import com.tachibanayu24.monkzone.data.entity.BleDevice
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceRepository @Inject constructor(
    private val bleDeviceDao: BleDeviceDao
) {
    fun getAllDevices(): Flow<List<BleDevice>> = bleDeviceDao.getAllDevices()

    fun getSelectedDevice(): Flow<BleDevice?> = bleDeviceDao.getSelectedDevice()

    suspend fun saveDevice(device: BleDevice) {
        bleDeviceDao.insertDevice(device)
    }

    suspend fun selectDevice(macAddress: String) {
        bleDeviceDao.clearSelection()
        bleDeviceDao.selectDevice(macAddress)
    }

    suspend fun updateRssi(macAddress: String, rssi: Int) {
        bleDeviceDao.updateRssi(macAddress, rssi, System.currentTimeMillis())
    }

    suspend fun getDeviceByMac(macAddress: String): BleDevice? {
        return bleDeviceDao.getDeviceByMac(macAddress)
    }

    suspend fun deleteDevice(macAddress: String) {
        bleDeviceDao.deleteDevice(macAddress)
    }

    suspend fun updateCustomName(macAddress: String, customName: String?) {
        bleDeviceDao.updateCustomName(macAddress, customName)
    }
}
