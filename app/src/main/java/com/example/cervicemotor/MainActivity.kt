package com.example.cervicemotor

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Bundle
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope

import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

import io.ktor.client.*
import io.ktor.client.engine.android.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

import java.text.NumberFormat
import java.util.Locale

val LightBg = Color(0xFFF8FAFC)
val CardBgBase = Color(0xFFFFFFFF)
val TextDarkPrimary = Color(0xFF1E293B)
val TextDarkSecondary = Color(0xFF64748B)

val PastelOrange = Color(0xFFFFE4D6)
val PastelYellow = Color(0xFFFEF08A)
val PastelBlue = Color(0xFFE0F2FE)
val PastelGreenSoft = Color(0xFFDCFCE7)
val PastelRedSoft = Color(0xFFFEE2E2)
val PastelOrangeSoft = Color(0xFFFFEDD5)

class MainActivity : ComponentActivity(), SensorEventListener {
    private val viewModel: VehicleViewModel by viewModels()

    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var fusedLocationClient: FusedLocationProviderClient? = null
    private lateinit var locationCallback: LocationCallback

    private var client: HttpClient? = null

    private val isTracking = mutableStateOf(false)
    private val liveDistanceKm = mutableDoubleStateOf(0.0)
    private var lastLocation: Location? = null

    private val weatherStatus = mutableStateOf("Memeriksa kondisi jalanan...")
    private val isRoadSlippery = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            client = HttpClient(Android) {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
            }
            sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
            accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {

                val requestPermissionLauncher = registerForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    if (!isGranted) {
                        Toast.makeText(this, "Izin notifikasi ditolak", Toast.LENGTH_SHORT).show()
                    }
                }
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        // PERBAIKAN: Penyaringan Lokasi Presisi (Akurasi < 20 Meter)
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                if (!isTracking.value) return
                val locationList = locationResult.locations
                for (location in locationList) {
                    // Abaikan sinyal GPS jelek / bayangan yang akurasinya buruk (> 20m)
                    if (location.hasAccuracy() && location.accuracy > 20f) {
                        continue
                    }

                    checkWeatherCondition(location.latitude, location.longitude)

                    if (lastLocation != null) {
                        val distanceBridge = lastLocation!!.distanceTo(location)
                        // Hanya hitung jika perpindahan nyata di atas 2 meter
                        if (distanceBridge >= 2.0) {
                            liveDistanceKm.doubleValue += (distanceBridge / 1000.0)
                            lastLocation = location
                        }
                    } else {
                        lastLocation = location
                    }
                }
            }
        }

        setContent {
            val customColorScheme = lightColorScheme(
                primary = TextDarkPrimary,
                background = LightBg,
                surface = CardBgBase,
                onPrimary = Color.White
            )

            MaterialTheme(colorScheme = customColorScheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = LightBg) {
                    val userProfileState = viewModel.userProfile.collectAsState(initial = null)
                    val profile = userProfileState.value

                    if (profile == null) {
                        RegistrationScreen(onRegister = { name, phone ->
                            viewModel.registerUser(name, phone)
                        })
                    } else {
                        VehicleTrackerProDashboard(
                            viewModel = viewModel,
                            profileName = profile.name,
                            profilePhone = profile.phone,
                            isTrackingState = isTracking,
                            liveDistanceState = liveDistanceKm,
                            weatherStatusState = weatherStatus,
                            isRoadSlipperyState = isRoadSlippery,
                            onToggleTracking = { active, currentVehicle ->
                                if (active) startTrackingSystem() else stopTrackingSystem(currentVehicle)
                            }
                        )
                    }
                }
            }
        }
    }

    private fun checkWeatherCondition(lat: Double, lon: Double) {
        val httpClient = client ?: return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val response: HttpResponse = httpClient.get("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current_weather=true")
                if (response.status.value == 200) {
                    val responseText = response.bodyAsText()
                    val jsonElement = Json.parseToJsonElement(responseText)
                    val currentWeather = jsonElement.jsonObject["current_weather"]?.jsonObject
                    val weatherCode = currentWeather?.get("weather_code")?.jsonPrimitive?.int ?: 0

                    withContext(Dispatchers.Main) {
                        if (weatherCode >= 51) {
                            weatherStatus.value = "Hujan Terdeteksi. Hati-hati rem licin!"
                            isRoadSlippery.value = true
                        } else {
                            weatherStatus.value = "Cuaca Cerah/Berawan. Akses jalanan aman."
                            isRoadSlippery.value = false
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    weatherStatus.value = "Gagal memuat status cuaca jalanan."
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startTrackingSystem() {
        lastLocation = null
        liveDistanceKm.doubleValue = 0.0
        weatherStatus.value = "Memeriksa kondisi jalanan..."
        isRoadSlippery.value = false
        isTracking.value = true

        accelerometer?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }

        // PERBAIKAN: Konfigurasi Request GPS Presisi Tinggi
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000)
            .setMinUpdateIntervalMillis(1000)
            .setMinUpdateDistanceMeters(2f) // Pindah min 2m baru minta update
            .setWaitForAccurateLocation(true) // Tunggu sinyal GPS benar-benar terkunci
            .build()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            // Ambil lokasi terakhir sebagai titik awal awal instan
            fusedLocationClient?.lastLocation?.addOnSuccessListener { loc ->
                if (loc != null) {
                    lastLocation = loc
                    checkWeatherCondition(loc.latitude, loc.longitude)
                }
            }

            fusedLocationClient?.requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper())
            Toast.makeText(this, "Sistem Pelacak Jarak & Cuaca Aktif!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopTrackingSystem(vehicle: Vehicle?) {
        isTracking.value = false
        sensorManager?.unregisterListener(this)
        fusedLocationClient?.removeLocationUpdates(locationCallback)

        val finalDistance = liveDistanceKm.doubleValue
        if (vehicle != null && finalDistance > 0.0) {
            val addedKm = finalDistance.toInt()
            val newOdometer = vehicle.currentOdometer + addedKm

            viewModel.addServiceLog(
                vehicleId = vehicle.id,
                componentId = 0,
                currentOdometer = newOdometer,
                cost = 0.0,
                notes = "Otomatis bertambah $addedKm KM via GPS Smart Tracker"
            )
            Toast.makeText(this, "Perjalanan Selesai! Odometer bertambah $addedKm KM", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(this, "Pelacak Dimatikan.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onSensorChanged(event: SensorEvent?) {}
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onDestroy() {
        super.onDestroy()
        client?.close()
        sensorManager?.unregisterListener(this)
        fusedLocationClient?.removeLocationUpdates(locationCallback)
    }
}

@Composable
fun RegistrationScreen(onRegister: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LightBg)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.AccountCircle,
            contentDescription = null,
            modifier = Modifier.size(80.dp),
            tint = TextDarkPrimary
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text("Selamat Datang!", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = TextDarkPrimary)
        Text("Daftar Akun Cervice Motor untuk memulai", fontSize = 14.sp, color = TextDarkSecondary)

        Spacer(modifier = Modifier.height(28.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Nama Lengkap") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it },
            label = { Text("Nomor Telepon") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = {
                if (name.isNotBlank() && phone.isNotBlank()) {
                    onRegister(name, phone)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = TextDarkPrimary),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("Daftar Sekarang", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleTrackerProDashboard(
    viewModel: VehicleViewModel,
    profileName: String,
    profilePhone: String,
    isTrackingState: MutableState<Boolean>,
    liveDistanceState: MutableDoubleState,
    weatherStatusState: State<String>,
    isRoadSlipperyState: State<Boolean>,
    onToggleTracking: (Boolean, Vehicle?) -> Unit
) {
    val context = LocalContext.current
    val vehiclesState = viewModel.allVehicles.collectAsState(initial = emptyList())
    val vehicles = vehiclesState.value

    val selectedVehicleId = remember { mutableStateOf<Int?>(null) }
    val selectedTab = remember { mutableIntStateOf(0) }

    val showAddVehicle = remember { mutableStateOf(false) }
    val showUpdateOdo = remember { mutableStateOf(false) }
    val showAddService = remember { mutableStateOf(false) }
    val showProfileSheet = remember { mutableStateOf(false) }
    val showDeleteDialog = remember { mutableStateOf(false) }

    var editName by remember { mutableStateOf(profileName) }
    var editPhone by remember { mutableStateOf(profilePhone) }
    var isEditMode by remember { mutableStateOf(false) }

    val serviceCompId = remember { mutableStateOf<Int?>(null) }
    val serviceCompName = remember { mutableStateOf("") }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            val selectedVehicle = vehicles.find { it.id == selectedVehicleId.value }
            onToggleTracking(true, selectedVehicle)

            val mapIntent = Intent(Intent.ACTION_VIEW, "geo:0,0".toUri()).apply {
                setPackage("com.google.android.apps.maps")
            }
            context.startActivity(mapIntent)
        } else {
            Toast.makeText(context, "Aplikasi butuh izin lokasi!", Toast.LENGTH_SHORT).show()
        }
    }

    if (selectedVehicleId.value == null && vehicles.isNotEmpty()) {
        selectedVehicleId.value = vehicles.first().id
    } else if (vehicles.isEmpty()) {
        selectedVehicleId.value = null
    }

    val selectedVehicle = vehicles.find { it.id == selectedVehicleId.value }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = LightBg,
        floatingActionButton = {
            if (selectedTab.intValue == 0 && !isTrackingState.value) {
                FloatingActionButton(
                    onClick = { showAddVehicle.value = true },
                    containerColor = TextDarkPrimary,
                    contentColor = Color.White,
                    shape = CircleShape
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(24.dp))
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(PastelOrange)
                    .padding(20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Halo, $profileName! 👋", color = TextDarkSecondary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("Garasi Digital", color = TextDarkPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable {
                            editName = profileName
                            editPhone = profilePhone
                            isEditMode = false
                            showProfileSheet.value = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Person, contentDescription = null, tint = TextDarkPrimary)
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            if (selectedVehicle != null) {
                val animatedCardColor by animateColorAsState(
                    targetValue = if (isTrackingState.value) PastelBlue else PastelOrangeSoft,
                    label = "CardColor"
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = animatedCardColor)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isTrackingState.value) "🔴 SEDANG BERKENDARA" else "🕒 TRACKER MATI",
                                    fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextDarkSecondary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (isTrackingState.value) {
                                        String.format(Locale.getDefault(), "Live Jarak: %.2f KM", liveDistanceState.doubleValue)
                                    } else "Ukur jarak & buka peta",
                                    fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = TextDarkPrimary
                                )
                            }

                            Button(
                                onClick = {
                                    if (!isTrackingState.value) {
                                        val hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                        if (hasPermission) {
                                            onToggleTracking(true, selectedVehicle)

                                            val mapIntent = Intent(Intent.ACTION_VIEW, "geo:0,0".toUri()).apply {
                                                setPackage("com.google.android.apps.maps")
                                            }
                                            context.startActivity(mapIntent)
                                        } else {
                                            permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                                        }
                                    } else {
                                        onToggleTracking(false, selectedVehicle)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isTrackingState.value) Color(0xFFDC2626) else TextDarkPrimary
                                ),
                                shape = CircleShape
                            ) {
                                Text(text = if (isTrackingState.value) "Selesai" else "Mulai", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }

                        if (isTrackingState.value) {
                            Spacer(modifier = Modifier.height(12.dp))
                            val warningBgColor = if (isRoadSlipperyState.value) PastelRedSoft else PastelGreenSoft
                            val warningTextColor = if (isRoadSlipperyState.value) Color(0xFFDC2626) else Color(0xFF15803D)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(warningBgColor)
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isRoadSlipperyState.value) Icons.Default.Warning else Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = warningTextColor,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = weatherStatusState.value,
                                    color = TextDarkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text("Pilih Kendaraan", color = TextDarkPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(modifier = Modifier.height(10.dp))
            if (vehicles.isEmpty()) {
                EmptyStateCard()
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(vehicles) { vehicle ->
                        VehicleChip(
                            vehicle = vehicle,
                            isSelected = selectedVehicleId.value == vehicle.id,
                            onClick = { if (!isTrackingState.value) selectedVehicleId.value = vehicle.id }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            selectedVehicle?.let { vehicle ->
                MainVehicleStats(
                    vehicle = vehicle,
                    isTrackingActive = isTrackingState.value,
                    onUpdateOdo = { showUpdateOdo.value = true },
                    onDeleteVehicle = { showDeleteDialog.value = true }
                )

                Spacer(modifier = Modifier.height(20.dp))

                TabRow(
                    selectedTabIndex = selectedTab.intValue,
                    containerColor = Color.White,
                    modifier = Modifier
                        .border(1.dp, Color.Black.copy(alpha = 0.05f), CircleShape)
                        .clip(CircleShape)
                        .padding(4.dp),
                    contentColor = TextDarkPrimary,
                    indicator = { tabPositions ->
                        Box(
                            Modifier
                                .tabIndicatorOffset(tabPositions[selectedTab.intValue])
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(PastelBlue)
                        )
                    },
                    divider = {}
                ) {
                    Tab(selected = selectedTab.intValue == 0, onClick = { selectedTab.intValue = 0 }, modifier = Modifier.modifierZIndex(1f)) {
                        Text("Status Komponen", fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp))
                    }
                    Tab(selected = selectedTab.intValue == 1, onClick = { selectedTab.intValue = 1 }, modifier = Modifier.modifierZIndex(1f)) {
                        Text("Riwayat Servis", fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp))
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (selectedTab.intValue == 0) {
                        val statusesState = viewModel.getComponentStatusesForVehicle(vehicle).collectAsState(initial = emptyList())
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
                            items(statusesState.value) { status ->
                                HealthCard(
                                    status = status,
                                    isTrackingActive = isTrackingState.value,
                                    onServiceClick = {
                                        serviceCompId.value = when(status.componentName) {
                                            "Oli Mesin" -> 1
                                            "Kampas Rem" -> 2
                                            "Filter Udara" -> 3
                                            "Aki (Battery)" -> 4
                                            "Roller CVT" -> 5
                                            "V-Belt (Panbelt)" -> 6
                                            "Oli Gardan" -> 7
                                            "Kampas Ganda" -> 8
                                            "Rantai & Gir" -> 9
                                            "Kampas Kopling" -> 10
                                            else -> 0
                                        }
                                        serviceCompName.value = status.componentName
                                        showAddService.value = true
                                    }
                                )
                            }
                        }
                    } else {
                        val logsState = viewModel.getAllServiceLogsForVehicle(vehicle.id).collectAsState(initial = emptyList())
                        val logs = logsState.value

                        if (logs.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Belum ada riwayat servis.", color = TextDarkSecondary)
                            }
                        } else {
                            val totalBiayaAllTime = logs.sumOf { it.cost }
                            val currentMonthYear = java.text.SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(java.util.Date())
                            val totalBiayaBulanIni = logs.filter { it.serviceDate.contains(currentMonthYear) }.sumOf { it.cost }

                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                item {
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(24.dp),
                                        colors = CardDefaults.cardColors(containerColor = PastelOrangeSoft)
                                    ) {
                                        Column(modifier = Modifier.padding(18.dp)) {
                                            Text("ANALISIS BIAYA SERVIS 💰", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextDarkSecondary)
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Column {
                                                    Text("Bulan Ini (${currentMonthYear.split(" ")[0]}):", fontSize = 12.sp, color = TextDarkSecondary)
                                                    Text(formatRupiah(totalBiayaBulanIni), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFD97706))
                                                }
                                                Column(horizontalAlignment = Alignment.End) {
                                                    Text("Total Pengeluaran:", fontSize = 12.sp, color = TextDarkSecondary)
                                                    Text(formatRupiah(totalBiayaAllTime), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = TextDarkPrimary)
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                }

                                items(logs.reversed()) { log ->
                                    HistoryCard(log = log)
                                }
                            }
                        }
                    }
                }
            } ?: Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Garasi kosong. Tekan tombol + di bawah.", color = TextDarkSecondary)
            }
        }
    }

    if (showProfileSheet.value) {
        ModalBottomSheet(
            onDismissRequest = { showProfileSheet.value = false },
            containerColor = Color.White,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = {
                        if (isEditMode) {
                            viewModel.registerUser(editName, editPhone)
                            isEditMode = false
                        } else {
                            isEditMode = true
                        }
                    }) { Text(if (isEditMode) "Simpan" else "Edit", color = TextDarkPrimary) }

                    if (isEditMode) {
                        TextButton(onClick = { isEditMode = false }) { Text("Batal", color = TextDarkSecondary) }
                    }
                }
                Box(modifier = Modifier.size(88.dp).clip(CircleShape).background(PastelBlue), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(44.dp))
                }
                Spacer(modifier = Modifier.height(16.dp))
                if (isEditMode) {
                    OutlinedTextField(value = editName, onValueChange = { editName = it }, label = { Text("Nama") }, modifier = Modifier.fillMaxWidth())
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(value = editPhone, onValueChange = { editPhone = it }, label = { Text("Telepon") }, modifier = Modifier.fillMaxWidth())
                } else {
                    Text(profileName, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = TextDarkPrimary)
                    Text("📞 $profilePhone", color = TextDarkSecondary)
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showAddVehicle.value) {
        ModernDialog("Tambah Kendaraan", onDismiss = { showAddVehicle.value = false }) {
            var name by remember { mutableStateOf("") }
            var plate by remember { mutableStateOf("") }
            var km by remember { mutableStateOf("") }
            var selectedType by remember { mutableStateOf("MATIC") }

            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Motor") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = plate, onValueChange = { plate = it }, label = { Text("Plat Nomor") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = km, onValueChange = { km = it }, label = { Text("Odometer KM") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())

            Spacer(modifier = Modifier.height(6.dp))
            Text("Tipe Transmisi Motor:", fontWeight = FontWeight.Bold, color = TextDarkPrimary, fontSize = 14.sp)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { selectedType = "MATIC" }) {
                    RadioButton(selected = selectedType == "MATIC", onClick = { selectedType = "MATIC" })
                    Text("Matic (CVT)", color = TextDarkPrimary)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { selectedType = "MANUAL" }) {
                    RadioButton(selected = selectedType == "MANUAL", onClick = { selectedType = "MANUAL" })
                    Text("Manual / Bebek", color = TextDarkPrimary)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            Button(onClick = {
                viewModel.insertVehicle(name, plate, km.toIntOrNull() ?: 0, selectedType)
                showAddVehicle.value = false
            }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = TextDarkPrimary)) { Text("Simpan", color = Color.White) }
        }
    }

    if (showUpdateOdo.value && selectedVehicle != null) {
        ModernDialog("Update Jarak", onDismiss = { showUpdateOdo.value = false }) {
            var newKm by remember { mutableStateOf(selectedVehicle.currentOdometer.toString()) }
            OutlinedTextField(value = newKm, onValueChange = { newKm = it }, label = { Text("KM Baru") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Button(onClick = {
                val kmInt = newKm.toIntOrNull()
                if (kmInt != null && kmInt >= selectedVehicle.currentOdometer) {
                    viewModel.addServiceLog(selectedVehicle.id, 0, kmInt, 0.0, "Update berkala")
                    showUpdateOdo.value = false
                }
            }, modifier = Modifier.fillMaxWidth()) { Text("Perbarui") }
        }
    }

    if (showAddService.value && selectedVehicle != null) {
        ModernDialog("Catat Servis: ${serviceCompName.value}", onDismiss = { showAddService.value = false }) {
            var cost by remember { mutableStateOf("") }
            var note by remember { mutableStateOf("") }
            OutlinedTextField(value = cost, onValueChange = { cost = it }, label = { Text("Biaya (Rp)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Catatan") })
            Button(onClick = {
                viewModel.addServiceLog(selectedVehicle.id, serviceCompId.value ?: 1, selectedVehicle.currentOdometer, cost.toDoubleOrNull() ?: 0.0, note)
                showAddService.value = false
            }, modifier = Modifier.fillMaxWidth()) { Text("Selesai") }
        }
    }

    if (showDeleteDialog.value && selectedVehicle != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog.value = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = Color.White,
            title = { Text("Hapus Kendaraan?", fontWeight = FontWeight.ExtraBold, color = TextDarkPrimary) },
            text = { Text("Semua data odometer dan riwayat servis untuk motor ${selectedVehicle.name} akan dihapus permanen.", color = TextDarkSecondary) },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog.value = false }) { Text("Batal", color = TextDarkSecondary, fontWeight = FontWeight.Bold) }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteVehicle(selectedVehicle)
                        selectedVehicleId.value = null
                        showDeleteDialog.value = false
                        Toast.makeText(context, "Kendaraan berhasil dihapus", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626))
                ) { Text("Hapus", color = Color.White, fontWeight = FontWeight.Bold) }
            }
        )
    }
}

@Composable
fun VehicleChip(vehicle: Vehicle, isSelected: Boolean, onClick: () -> Unit) {
    Box(modifier = Modifier.clip(CircleShape).background(if (isSelected) TextDarkPrimary else Color.White).clickable { onClick() }.border(1.dp, Color.Black.copy(alpha = 0.08f), CircleShape).padding(horizontal = 20.dp, vertical = 10.dp)) {
        Text(text = vehicle.name, color = if (isSelected) Color.White else TextDarkPrimary, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun MainVehicleStats(vehicle: Vehicle, isTrackingActive: Boolean, onUpdateOdo: () -> Unit, onDeleteVehicle: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Row(modifier = Modifier.padding(22.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("ODOMETER UTAMA", color = TextDarkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("${vehicle.currentOdometer} KM", color = TextDarkPrimary, fontSize = 30.sp, fontWeight = FontWeight.Black)
                Text("Plat: ${vehicle.licensePlate} • Mode: ${vehicle.type}", color = TextDarkSecondary)
            }
            if (!isTrackingActive) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = onDeleteVehicle, modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(PastelRedSoft)) { Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFDC2626)) }
                    Button(onClick = onUpdateOdo, colors = ButtonDefaults.buttonColors(containerColor = PastelYellow)) { Text("Update", color = TextDarkPrimary) }
                }
            }
        }
    }
}

@Composable
fun HealthCard(status: ComponentStatus, isTrackingActive: Boolean, onServiceClick: () -> Unit) {
    val (bgColor, contentColor) = when(status.status) {
        "BAHAYA" -> Pair(PastelRedSoft, Color(0xFFDC2626))
        "PERINGATAN" -> Pair(PastelOrangeSoft, Color(0xFFD97706))
        else -> Pair(PastelGreenSoft, Color(0xFF15803D))
    }
    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(bgColor).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Build, contentDescription = null, tint = contentColor) }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(status.componentName, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = TextDarkPrimary)
            Text(status.remainingInfo, color = TextDarkSecondary, fontSize = 12.sp)
        }
        if (!isTrackingActive) {
            Button(onClick = onServiceClick, colors = ButtonDefaults.buttonColors(containerColor = Color.White)) { Text("SERVIS", color = contentColor, fontSize = 11.sp, fontWeight = FontWeight.Black) }
        }
    }
}

@Composable
fun HistoryCard(log: ServiceLog) {
    val title = when(log.componentId) {
        1 -> "Oli Mesin"
        2 -> "Kampas Rem"
        3 -> "Filter Udara"
        4 -> "Aki (Battery)"
        5 -> "Roller CVT"
        6 -> "V-Belt (Panbelt)"
        7 -> "Oli Gardan"
        8 -> "Kampas Ganda"
        9 -> "Rantai & Gir"
        10 -> "Kampas Kopling"
        else -> "Update Otomatis GPS"
    }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(title, fontWeight = FontWeight.ExtraBold, color = TextDarkPrimary)
                    Text(log.serviceDate, color = TextDarkSecondary, fontSize = 12.sp)
                }
                Text(formatRupiah(log.cost), fontWeight = FontWeight.Black, color = TextDarkPrimary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text("Pada Odometer: ${log.odometerAtService} KM • \"${log.notes}\"", color = TextDarkSecondary, fontSize = 13.sp)
        }
    }
}

@Composable
fun ModernDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, shape = RoundedCornerShape(28.dp), containerColor = Color.White, title = { Text(title, fontWeight = FontWeight.ExtraBold) }, text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { content() } }, confirmButton = {})
}

@Composable
fun EmptyStateCard() {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) { Box(modifier = Modifier.padding(24.dp), contentAlignment = Alignment.Center) { Text("Garasi Kosong", color = TextDarkSecondary) } }
}

fun Modifier.modifierZIndex(value: Float): Modifier = this.then(Modifier.zIndex(value))
fun formatRupiah(number: Double): String = NumberFormat.getCurrencyInstance(Locale("in", "ID")).format(number).replace(",00", "").replace("Rp", "Rp ")