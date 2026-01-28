package com.tachibanayu24.monkzone.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ble_devices")
data class BleDevice(
    @PrimaryKey
    val macAddress: String,
    val name: String?,
    val deviceType: String? = null,
    val customName: String? = null,
    val isSelected: Boolean = false,
    val lastSeenRssi: Int? = null,
    val lastSeenTimestamp: Long? = null
) {
    val displayName: String
        get() = customName ?: name ?: deviceType ?: "Unknown Device"
}
