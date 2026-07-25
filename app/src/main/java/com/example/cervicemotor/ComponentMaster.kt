package com.example.cervicemotor

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "component_master")
data class ComponentMaster(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val componentName: String,
    val maxOdometerLife: Int
)