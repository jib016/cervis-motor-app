package com.example.cervicemotor

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "vehicles")
data class Vehicle(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val licensePlate: String,
    val currentOdometer: Int,
    val type: String
)

@Entity(tableName = "service_logs")
data class ServiceLog(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val vehicleId: Int,
    val componentId: Int,
    val odometerAtService: Int,
    val cost: Double,
    val serviceDate: String,
    val notes: String
)

@Entity(tableName = "user_profile")
data class UserProfile(
    @PrimaryKey val id: Int = 1,
    val name: String,
    val phone: String
)

data class ComponentStatus(
    val componentName: String,
    val status: String,
    val remainingInfo: String
)