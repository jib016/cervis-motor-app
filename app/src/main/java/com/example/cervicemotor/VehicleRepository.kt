package com.example.cervicemotor

import kotlinx.coroutines.flow.Flow

class VehicleRepository(private val vehicleDao: VehicleDao) {
    val allVehicles: Flow<List<Vehicle>> = vehicleDao.getAllVehicles()

    suspend fun insertVehicle(vehicle: Vehicle) {
        vehicleDao.insertVehicle(vehicle)
    }

    suspend fun deleteVehicle(vehicle: Vehicle) {
        vehicleDao.deleteVehicle(vehicle)
    }

    fun getServiceLogsForVehicle(vehicleId: Int): Flow<List<ServiceLog>> {
        return vehicleDao.getServiceLogsForVehicle(vehicleId)
    }

    suspend fun insertServiceLog(log: ServiceLog) {
        vehicleDao.insertServiceLog(log)
    }
}