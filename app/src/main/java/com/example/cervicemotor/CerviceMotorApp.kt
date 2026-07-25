package com.example.cervicemotor

import android.app.Application

class CerviceMotorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Dikosongkan dari WorkManager agar inisialisasi aplikasi berjalan sangat enteng
    }
}