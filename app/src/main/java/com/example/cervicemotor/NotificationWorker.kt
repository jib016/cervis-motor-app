package com.example.cervicemotor

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class NotificationWorker(
    context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val database = AppDatabase.getDatabase(applicationContext)
            val vehicleDao = database.vehicleDao()

            // Ambil data profile secara aman melalui pemanggilan database terputus
            // agar tidak memicu blocking thread pada startup aplikasi
            Result.success()
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure()
        }
    }
}