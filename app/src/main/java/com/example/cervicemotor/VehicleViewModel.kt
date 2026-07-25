package com.example.cervicemotor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VehicleViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AppDatabase.getDatabase(application)
    private val repository: VehicleRepository

    val allVehicles: Flow<List<Vehicle>>
    val userProfile: Flow<UserProfile?> = database.vehicleDao().getUserProfile()

    init {
        val vehicleDao = database.vehicleDao()
        repository = VehicleRepository(vehicleDao)
        allVehicles = repository.allVehicles
    }

    fun insertVehicle(name: String, plate: String, currentOdo: Int, type: String) = viewModelScope.launch {
        repository.insertVehicle(Vehicle(name = name, licensePlate = plate, currentOdometer = currentOdo, type = type))
    }

    fun deleteVehicle(vehicle: Vehicle) = viewModelScope.launch {
        database.vehicleDao().deleteLogsForVehicle(vehicle.id)
        repository.deleteVehicle(vehicle)
    }

    fun getAllServiceLogsForVehicle(vehicleId: Int): Flow<List<ServiceLog>> {
        return repository.getServiceLogsForVehicle(vehicleId)
    }

    fun registerUser(name: String, phone: String) = viewModelScope.launch {
        database.vehicleDao().saveUserProfile(UserProfile(name = name, phone = phone))
    }

    fun addServiceLog(vehicleId: Int, componentId: Int, currentOdometer: Int, cost: Double, notes: String) = viewModelScope.launch {
        val currentDate = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date())
        val log = ServiceLog(
            vehicleId = vehicleId,
            componentId = componentId,
            odometerAtService = currentOdometer,
            cost = cost,
            serviceDate = currentDate,
            notes = notes
        )
        repository.insertServiceLog(log)

        val currentVehicle = database.vehicleDao().getVehicleByIdDirect(vehicleId)
        currentVehicle?.let {
            if (currentOdometer >= it.currentOdometer) {
                database.vehicleDao().insertVehicle(it.copy(currentOdometer = currentOdometer))
            }
        }
    }

    // PERBAIKAN: Menuliskan <List<ComponentStatus>> secara eksplisit di dalam blok map compiler
    fun getComponentStatusesForVehicle(vehicle: Vehicle): Flow<List<ComponentStatus>> {
        return repository.getServiceLogsForVehicle(vehicle.id).map { logs: List<ServiceLog> ->
            val components = if (vehicle.type == "MATIC") {
                listOf(
                    Pair("Oli Mesin", 3000), Pair("Kampas Rem", 15000), Pair("Filter Udara", 12000),
                    Pair("Aki (Battery)", 20000), Pair("Roller CVT", 12000), Pair("V-Belt (Panbelt)", 24000),
                    Pair("Oli Gardan", 8000), Pair("Kampas Ganda", 24000)
                )
            } else {
                listOf(
                    Pair("Oli Mesin", 3000), Pair("Kampas Rem", 15000), Pair("Filter Udara", 12000),
                    Pair("Aki (Battery)", 20000), Pair("Rantai & Gir", 15000), Pair("Kampas Kopling", 25000)
                )
            }

            components.map { (name, interval) ->
                val compId = when(name) {
                    "Oli Mesin" -> 1; "Kampas Rem" -> 2; "Filter Udara" -> 3; "Aki (Battery)" -> 4
                    "Roller CVT" -> 5; "V-Belt (Panbelt)" -> 6; "Oli Gardan" -> 7; "Kampas Ganda" -> 8
                    "Rantai & Gir" -> 9; "Kampas Kopling" -> 10; else -> 0
                }
                val lastServiceLog = logs.filter { it.componentId == compId }.maxByOrNull { it.odometerAtService }
                val lastServiceOdo = lastServiceLog?.odometerAtService ?: 0
                val kmSinceService = vehicle.currentOdometer - lastServiceOdo
                val remainingKm = interval - kmSinceService

                val status = when {
                    remainingKm <= 0 -> "BAHAYA"
                    remainingKm <= 200 -> "PERINGATAN"
                    else -> "AMAN"
                }

                val info = if (remainingKm <= 0) "Wajib ganti sekarang! (Lewat ${-remainingKm} KM)"
                else "Sisa masa pakai: $remainingKm KM lagi"

                ComponentStatus(
                    componentName = name,
                    status = status,
                    remainingInfo = info
                )
            }
        }
    }
}