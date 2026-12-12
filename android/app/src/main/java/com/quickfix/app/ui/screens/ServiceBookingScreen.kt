package com.kamxapp.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import android.location.Geocoder
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.kamxapp.app.viewmodel.QuickFixViewModel
import com.kamxapp.app.viewmodel.CustomerAvailablePartner
import com.kamxapp.app.viewmodel.CustomerBookingQuote

private val BrandBlue = Color(0xFF2563EB)
private val DeepNavy = Color(0xFF0F172A)
private val CardBg = Color(0xFFFFFFFF)
private val TextPrimary = Color(0xFF0F172A)
private val TextSecondary = Color(0xFF64748B)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceBookingScreen(
    serviceId: String,
    navController: NavController,
    viewModel: QuickFixViewModel
) {
    val services by viewModel.services.collectAsState()
    val currentCity by viewModel.currentCity.collectAsState()
    val isEnglish = LocalQuickFixLanguage.current.value == "en"

    val service = services.find { it.id == serviceId } ?: services.first()
    val quantityLabel = when (service.id) {
        "elec-switch", "elec-light-install" -> if (isEnglish) "Quantity (points / fittings)" else "मात्रा (पॉइंट / फिटिंग)"
        "elec-fan", "elec-fan-install", "elec-mcb-install" -> if (isEnglish) "Quantity (fans / units)" else "मात्रा (पंखे / यूनिट)"
        "driver" -> if (isEnglish) "Quantity (hours)" else "मात्रा (घंटे)"
        "laundry" -> if (isEnglish) "Quantity (kg / pieces)" else "मात्रा (किलो / कपड़े)"
        "bike-taxi" -> if (isEnglish) "Quantity (kilometres)" else "मात्रा (किलोमीटर)"
        else -> if (isEnglish) "Quantity (visits / jobs)" else "मात्रा (विजिट / काम)"
    }
    val quantityHelp = when (service.id) {
        "elec-switch", "elec-light-install" -> if (isEnglish) "Enter the number of points or fittings. Materials are separate." else "पॉइंट या फिटिंग की संख्या भरें। सामग्री अलग रहेगी।"
        "elec-fan", "elec-fan-install", "elec-mcb-install" -> if (isEnglish) "Enter the number of units to install or repair." else "लगाने या मरम्मत की यूनिट की संख्या भरें।"
        else -> if (isEnglish) "Enter 1 for a single visit or job." else "एक विजिट या काम के लिए 1 लिखें।"
    }

    val defaultAddress = ""

    var address by remember { mutableStateOf(defaultAddress) }
    var state by remember { mutableStateOf("") }
    var district by remember { mutableStateOf("") }
    var tehsil by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("1") }
    var partners by remember { mutableStateOf<List<CustomerAvailablePartner>>(emptyList()) }
    var selectedPartnerId by remember { mutableStateOf("") }
    var selectedWorkCategory by remember { mutableStateOf("") }
    var partnerLoading by remember { mutableStateOf(false) }
    var partnerError by remember { mutableStateOf<String?>(null) }
    val selectedWorkItems = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    val unitQuotes = remember { androidx.compose.runtime.mutableStateMapOf<String, CustomerBookingQuote>() }
    val totalQuotes = remember { androidx.compose.runtime.mutableStateMapOf<String, CustomerBookingQuote>() }
    val selectedPartner = partners.firstOrNull { it.id == selectedPartnerId }
    val partnerCategories = selectedPartner?.categories.orEmpty()
    val categoryServices = services.filter { selectedWorkCategory.isNotBlank() && it.category == selectedWorkCategory && partnerCategories.contains(it.category) }
    val allSelectedWorkPriced = selectedWorkItems.isNotEmpty() && selectedWorkItems.all { (id, rawQuantity) ->
        val amount = rawQuantity.toDoubleOrNull()
        amount != null && amount.isFinite() && amount > 0.0 && amount <= 100000.0 && unitQuotes[id]?.quoteAvailable == true && totalQuotes[id]?.quoteAvailable == true
    }
    val combinedMinimum = selectedWorkItems.keys.sumOf { totalQuotes[it]?.minimum ?: 0.0 }
    val combinedMaximum = selectedWorkItems.keys.sumOf { totalQuotes[it]?.maximum ?: 0.0 }
    val quantityValue = quantity.trim().replace(',', '.').toDoubleOrNull()
    val isValidQuantity = quantityValue != null && quantityValue.isFinite() && quantityValue > 0.0 && quantityValue <= 100000.0
    var scheduledDate by remember { mutableStateOf(java.time.LocalDate.now().toString()) }
    var scheduledTimeSlot by remember { mutableStateOf("10:00 AM - 12:00 PM") }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimeOptions by remember { mutableStateOf(false) }
    val timeOptions = listOf("सुबह 8:00 - 10:00", "सुबह 10:00 - दोपहर 12:00", "दोपहर 12:00 - 2:00", "दोपहर 2:00 - शाम 4:00", "शाम 4:00 - 6:00", "शाम 6:00 - 8:00")
    var isBooking by remember { mutableStateOf(false) }
    var bookingError by remember { mutableStateOf<String?>(null) }
    var customerQuote by remember { mutableStateOf<com.kamxapp.app.viewmodel.CustomerBookingQuote?>(null) }
    var quoteLoading by remember { mutableStateOf(false) }
        var quoteError by remember { mutableStateOf<String?>(null) }
    var paymentMethod by remember { mutableStateOf("cash") }
    var pendingBookingId by remember { mutableStateOf<String?>(null) }
    var locationMessage by remember { mutableStateOf<String?>(null) }
    var customerLatitude by remember { mutableStateOf<Double?>(null) }
    var customerLongitude by remember { mutableStateOf<Double?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val requestCurrentLocation = {
        scope.launch {
            locationMessage = "लोकेशन प्राप्त हो रही है..."
            try {
                val fineGranted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                val coarseGranted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
                if (!fineGranted && !coarseGranted) {
                    locationMessage = "लोकेशन अनुमति नहीं मिली। अनुमति दें या पता हाथ से भरें।"
                } else {
                    val locationClient = LocationServices.getFusedLocationProviderClient(context)
                    val currentLocation = locationClient.getCurrentLocation(
                        Priority.PRIORITY_HIGH_ACCURACY,
                        CancellationTokenSource().token
                    ).await() ?: throw IllegalStateException("वर्तमान लोकेशन नहीं मिली। GPS चालू करके फिर कोशिश करें।")

                    val place = withContext(Dispatchers.IO) {
                        @Suppress("DEPRECATION")
                        Geocoder(context, Locale.getDefault()).getFromLocation(
                            currentLocation.latitude, currentLocation.longitude, 1
                        )?.firstOrNull()
                    }
                    customerLatitude = currentLocation.latitude
                    customerLongitude = currentLocation.longitude
                    if (place == null) {
                        locationMessage = "GPS मिल गया, लेकिन पता नहीं मिला। कृपया पता हाथ से भरें।"
                    } else {
                        val addressParts = listOfNotNull(
                            place.subLocality, place.thoroughfare, place.featureName, place.postalCode
                        ).map { it.trim() }.filter { it.isNotBlank() }.distinct()
                        if (addressParts.isNotEmpty()) address = addressParts.joinToString(", ")
                        place.adminArea?.takeIf { it.isNotBlank() }?.let { state = it }
                        place.subAdminArea?.takeIf { it.isNotBlank() }?.let { district = it }
                        place.locality?.takeIf { it.isNotBlank() }?.let { viewModel.setCity(it) }
                        locationMessage = "GPS से राज्य और जिला भरे गए हैं। तहसील GPS से स्पष्ट न मिले तो इसे खाली छोड़ सकते हैं।"
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                locationMessage = error.localizedMessage ?: "लोकेशन नहीं मिल सकी। पता हाथ से भरें।"
            }
        }
    }

    // If the customer has already granted location permission, capture a fresh
    // service pin as soon as the booking screen opens. Booking still requires
    // the customer to review the pin before submission.
    LaunchedEffect(Unit) {
        val fineGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if ((fineGranted || coarseGranted) && customerLatitude == null && customerLongitude == null) {
            requestCurrentLocation()
        }
    }

    LaunchedEffect(currentCity, customerLatitude, customerLongitude) {
        if (currentCity.isBlank() || customerLatitude == null || customerLongitude == null) return@LaunchedEffect
        partnerLoading = true
        partnerError = null
        try {
            partners = viewModel.getCustomerAvailablePartners(currentCity, customerLatitude!!, customerLongitude!!)
            if (selectedPartnerId.isNotBlank() && partners.none { it.id == selectedPartnerId }) {
                selectedPartnerId = ""
                selectedWorkCategory = ""
                selectedWorkItems.clear()
            }
            if (partners.isEmpty()) partnerError = "आपके GPS क्षेत्र में अभी कोई approved और online Channel Partner उपलब्ध नहीं है।"
        } catch (error: Exception) {
            partnerError = error.localizedMessage ?: "Channel Partners नहीं मिल सके।"
            partners = emptyList()
        } finally { partnerLoading = false }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            requestCurrentLocation()
        } else {
            locationMessage = "लोकेशन अनुमति अस्वीकार हुई। आप पता हाथ से भर सकते हैं।"
        }
    }

    val isValidBookingDate = remember(scheduledDate) {
        runCatching {
            val parsedDate = java.time.LocalDate.parse(scheduledDate)
            !parsedDate.isBefore(java.time.LocalDate.now())
        }.getOrDefault(false)
    }

    val billingUnit = remember(service.id, service.category, service.title) {
        val title = service.title.lowercase()
        when {
            service.id in setOf("elec-fan", "elec-fan-install", "elec-mcb-install") -> "per_piece"
            service.id == "elec-light-install" -> "per_point"
            service.category == "car_wash" || service.category in setOf("pest_control", "house_cleaning", "mechanic", "ac_repair", "fridge_repair", "technician", "carpenter", "gardener") -> "per_job"
            service.category == "transport" -> "per_trip"
            service.category == "bike_taxi" -> "per_km"
            service.category == "driver" || service.category == "kaamkaaj_partner" -> "per_hour"
            service.category == "tourist_guide" -> "per_day"
            service.category == "contractor" || service.category == "painter" -> "per_sqft"
            service.category == "welder" -> "per_kg"
            service.category in setOf("cook", "laundry", "maid") -> when {
                title.contains("laundry") || title.contains("iron") -> "per_kg"
                title.contains("clean") || title.contains("sweep") || title.contains("mop") -> "per_visit"
                title.contains("cook") -> "per_visit"
                else -> "per_hour"
            }
            service.category == "electrician" && (title.contains("switch") || title.contains("light")) -> "per_point"
            else -> "per_visit"
        }
    }

    LaunchedEffect(selectedPartnerId, selectedWorkCategory, selectedWorkItems.toMap(), state, district, tehsil, currentCity, scheduledDate) {
        unitQuotes.clear()
        totalQuotes.clear()
        if (selectedPartnerId.isBlank() || selectedWorkCategory.isBlank() || state.isBlank() || district.isBlank() || !isValidBookingDate) return@LaunchedEffect
        categoryServices.forEach { item ->
            val unit = when {
                item.id in setOf("elec-fan", "elec-fan-install", "elec-mcb-install") -> "per_piece"
                item.id == "elec-light-install" -> "per_point"
                item.category in setOf("car_wash", "pest_control", "house_cleaning", "mechanic", "ac_repair", "fridge_repair", "technician", "carpenter", "gardener") -> "per_job"
                item.category == "transport" -> "per_trip"
                item.category == "bike_taxi" -> "per_km"
                item.category in setOf("driver", "kaamkaaj_partner") -> "per_hour"
                item.category == "tourist_guide" -> "per_day"
                item.category in setOf("contractor", "painter") -> "per_sqft"
                item.category == "welder" -> "per_kg"
                item.category in setOf("cook", "laundry", "maid") -> when {
                    item.title.lowercase().contains("laundry") || item.title.lowercase().contains("iron") -> "per_kg"
                    item.title.lowercase().contains("clean") || item.title.lowercase().contains("sweep") || item.title.lowercase().contains("mop") -> "per_visit"
                    item.title.lowercase().contains("cook") -> "per_visit"
                    else -> "per_hour"
                }
                item.category == "electrician" && (item.title.lowercase().contains("switch") || item.title.lowercase().contains("light")) -> "per_point"
                else -> "per_visit"
            }
            try {
                val one = viewModel.getCustomerBookingQuote(item.id, item.category, unit, 1.0, state, district, tehsil, currentCity, scheduledDate)
                unitQuotes[item.id] = one
                if (selectedWorkItems.containsKey(item.id)) {
                    val qty = selectedWorkItems[item.id]?.toDoubleOrNull()
                    if (qty != null && qty.isFinite() && qty > 0.0 && qty <= 100000.0) {
                        totalQuotes[item.id] = if (qty == 1.0) one else viewModel.getCustomerBookingQuote(item.id, item.category, unit, qty, state, district, tehsil, currentCity, scheduledDate)
                    }
                }
            } catch (_: Exception) {
                unitQuotes[item.id] = CustomerBookingQuote(false, "quote_required", item.title, unit, 1.0)
                if (selectedWorkItems.containsKey(item.id)) totalQuotes[item.id] = CustomerBookingQuote(false, "quote_required", item.title, unit, selectedWorkItems[item.id]?.toDoubleOrNull() ?: 1.0)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (isEnglish) "Book a service" else "काम बुक करें",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 17.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = if (isEnglish) "Back" else "वापस जाएँ", tint = Color.White)
                    }
                },
                actions = { QuickFixLanguageSelector() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DeepNavy)
            )
        },
        bottomBar = {
            Surface(
                color = Color.White,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column {
                        Text(if (isEnglish) "Final price" else "अंतिम कीमत", fontSize = 11.sp, color = TextSecondary)
                        Text(
                            if (allSelectedWorkPriced) "₹${String.format(Locale.US, "%.0f", combinedMinimum)}–₹${String.format(Locale.US, "%.0f", combinedMaximum)}"
                            else "सभी चुने हुए कामों के approved rate चुनें",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = BrandBlue
                        )
                    }
                    if (allSelectedWorkPriced && selectedPartnerId.isNotBlank()) {
                        Button(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                if (!isValidBookingDate) {
                                    bookingError = if (isEnglish) "Please choose today or a future date." else "कृपया आज या आगे की सही तारीख चुनें।"
                                } else if (selectedPartnerId.isBlank()) {
                                    bookingError = "पहले Channel Partner चुनें।"
                                } else if (!allSelectedWorkPriced) {
                                    bookingError = "सभी चुने हुए कामों के Admin-approved rate उपलब्ध होने चाहिए।"
                                } else if (customerLatitude == null || customerLongitude == null) {
                                    bookingError = if (isEnglish) "Getting your GPS location first. Please confirm the pin, then tap Book again." else "पहले आपकी GPS लोकेशन ली जा रही है। पिन की पुष्टि करके फिर बुकिंग दबाएँ।"
                                    val fineGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                    val coarseGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                                    if (fineGranted || coarseGranted) {
                                        requestCurrentLocation()
                                    } else {
                                        locationPermissionLauncher.launch(arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        ))
                                    }
                                } else if (address.isBlank()) {
                                    bookingError = if (isEnglish) "Please enter the complete address." else "कृपया पूरा पता लिखें।"
                                } else if (state.isBlank() || district.isBlank()) {
                                    bookingError = if (isEnglish) "Please confirm the state and district. Tehsil is optional when GPS cannot verify it." else "कृपया राज्य और जिला भरें। GPS से सही तहसील न मिले तो उसे खाली छोड़ सकते हैं।"
                                } else {
                                    isBooking = true
                                    bookingError = null
                                    scope.launch {
                                        try {
                                            val bookingId = pendingBookingId ?: viewModel.createBooking(
                                                serviceId = selectedWorkItems.keys.first(),
                                                serviceTitle = selectedWorkItems.keys.mapNotNull { id -> services.firstOrNull { it.id == id }?.title }.joinToString(", "),
                                                category = selectedWorkCategory,
                                                city = currentCity,
                                                customerAddress = address,
                                                scheduledDate = scheduledDate,
                                                scheduledTimeSlot = scheduledTimeSlot,
                                                state = state,
                                                district = district,
                                                tehsil = tehsil,
                                                notes = notes,
                                                quantity = selectedWorkItems.values.first().toDouble(),
                                                lineItems = selectedWorkItems.map { it.key to (it.value.toDoubleOrNull() ?: 1.0) },
                                                preferredTechnicianUid = selectedPartnerId,
                                                customerLatitude = customerLatitude,
                                                customerLongitude = customerLongitude,
                                                paymentMethod = paymentMethod,
                                                priceConsentAccepted = false,
                                                acceptedQuoteMinimum = customerQuote?.minimum ?: 0.0,
                                                acceptedQuoteMaximum = customerQuote?.maximum ?: 0.0
                                            ).id.also { pendingBookingId = it }
                                            // Booking only creates a service request. No payment order or checkout
                                            // may be opened until the service is completed and the final bill is confirmed.
                                            navController.navigate("live_tracking/$bookingId") {
                                                popUpTo("customer_home")
                                            }
                                        } catch (error: Exception) {
                                            bookingError = error.localizedMessage
                                                ?: "Booking could not be saved. Please sign in and try again."
                                        } finally {
                                            isBooking = false
                                        }
                                    }
                                }
                            },
                            // Keep the action tappable so the form can explain which required field is missing.
                            enabled = !isBooking && selectedPartnerId.isNotBlank() && allSelectedWorkPriced,
                            colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                if (isBooking) "बुकिंग भेज रहे हैं..." else "Order बुक करें →",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Text(
                            if (selectedPartnerId.isBlank()) "पहले Channel Partner चुनें।"
                            else if (selectedWorkItems.isEmpty()) "काम चुनने और उनके रेट दिखने के बाद Order बटन आएगा।"
                            else "सभी चुने हुए कामों का approved rate जाँचा जा रहा है।",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .background(Color(0xFFF8FAFC))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            bookingError?.let { message ->
                Text(
                    message,
                    color = Color(0xFFDC2626),
                    fontSize = 12.sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Channel Partner चुनें", fontWeight = FontWeight.Bold, color = TextPrimary)
                    Text("GPS क्षेत्र में केवल approved, verified और online Partner दिखेंगे।", fontSize = 11.sp, color = TextSecondary)
                    if (customerLatitude == null || customerLongitude == null) Text("Partner देखने के लिए पहले GPS लोकेशन साझा करें।", fontSize = 12.sp, color = TextSecondary)
                    if (partnerLoading) CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    partnerError?.let { Text(it, color = Color(0xFFB45309), fontSize = 12.sp) }
                    partners.forEach { partner ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable {
                                selectedPartnerId = partner.id
                                selectedWorkCategory = ""
                                selectedWorkItems.clear()
                                unitQuotes.clear()
                                totalQuotes.clear()
                            },
                            colors = CardDefaults.cardColors(containerColor = if (selectedPartnerId == partner.id) Color(0xFFEFF6FF) else Color.White),
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (selectedPartnerId == partner.id) BrandBlue else Color(0xFFE2E8F0))
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(partner.name, fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text("${partner.city} · ${partner.completedJobs} काम पूरे · ${partner.dispatchRadiusKm} km", fontSize = 11.sp, color = TextSecondary)
                                Text("Categories: ${partner.categories.joinToString(", ")}", fontSize = 11.sp, color = BrandBlue)
                            }
                        }
                    }
                }
            }

            // Service Address
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. सेवा कहाँ चाहिए? ($currentCity)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (isEnglish) "House number, street, locality and full address" else "मकान नंबर, गली, मोहल्ला और पूरा पता") }
                    )
                    OutlinedButton(
                        onClick = {
                            val fineGranted = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.ACCESS_FINE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                            val coarseGranted = ContextCompat.checkSelfPermission(
                                context, Manifest.permission.ACCESS_COARSE_LOCATION
                            ) == PackageManager.PERMISSION_GRANTED
                            if (fineGranted || coarseGranted) {
                                requestCurrentLocation()
                            } else {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isEnglish) "Use my current location" else "मेरी वर्तमान लोकेशन इस्तेमाल करें")
                    }
                    locationMessage?.let { message ->
                        Text(message, fontSize = 11.sp, color = TextSecondary)
                    }
                    if (customerLatitude != null && customerLongitude != null) {                        val lat = customerLatitude!!
                        val lon = customerLongitude!!
                        val south = lat - 0.008
                        val north = lat + 0.008
                        val west = lon - 0.008
                        val east = lon + 0.008
                        val mapUrl = "https://www.openstreetmap.org/export/embed.html?bbox=$west%2C$south%2C$east%2C$north&layer=mapnik&marker=$lat%2C$lon"
                        Text(
                            "चुनी हुई GPS लोकेशन · $lat, $lon",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                        AndroidView(
                            factory = { viewContext ->
                                WebView(viewContext).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = false
                                    webViewClient = WebViewClient()
                                    loadUrl(mapUrl)
                                }
                            },
                            update = { webView ->
                                if (webView.url != mapUrl) webView.loadUrl(mapUrl)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                        )
                        Text(
                            if (isEnglish) "The map pin shows the GPS location shared with your permission. Please check the address and pin." else "नक्शे पर पिन आपकी अनुमति से मिली GPS लोकेशन दिखाता है। पता और पिन जाँच लें।",
                            fontSize = 10.sp,
                            color = TextSecondary
                        )
                        OutlinedButton(
                            onClick = {
                                val mapUri = android.net.Uri.parse(
                                    "https://www.google.com/maps/search/?api=1&query=$lat,$lon"
                                )
                                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, mapUri))
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Map, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isEnglish) "Check this pin in Google Maps" else "इस लोकेशन को Google Maps में जाँचें")
                        }
                    } else {
                        Text(
                            if (isEnglish) "Your pin will appear on the map after you select GPS location." else "GPS चुनने के बाद यहाँ नक्शे पर आपका पिन दिखाई देगा।",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                    OutlinedTextField(
                        value = state,
                        onValueChange = { state = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (isEnglish) "State" else "राज्य") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = district,
                        onValueChange = { district = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (isEnglish) "District" else "जिला") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = tehsil,
                        onValueChange = { tehsil = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(if (isEnglish) "Tehsil / Taluka" else "तहसील / तालुका") },
                        singleLine = true
                    )
                    OutlinedButton(
                        onClick = { showDatePicker = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CalendarMonth, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isEnglish) "Service date: $scheduledDate" else "काम की तारीख: $scheduledDate")
                    }
                    Text(
                        if (isValidBookingDate) if (isEnglish) "Choose today or a future date" else "आज या आगे की तारीख चुनें" else if (isEnglish) "Please choose a valid date" else "कृपया सही तारीख चुनें",
                        color = if (isValidBookingDate) TextSecondary else Color(0xFFDC2626),
                        fontSize = 11.sp
                    )
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { showTimeOptions = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Schedule, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isEnglish) "Choose time: $scheduledTimeSlot" else "समय चुनें: $scheduledTimeSlot")
                        }
                        DropdownMenu(
                            expanded = showTimeOptions,
                            onDismissRequest = { showTimeOptions = false },
                            modifier = Modifier.fillMaxWidth(0.88f)
                        ) {
                            timeOptions.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = {
                                        scheduledTimeSlot = option
                                        showTimeOptions = false
                                    }
                                )
                            }
                        }
                    }
                    if (showDatePicker) {
                        val todayMillis = java.time.LocalDate.now()
                            .toEpochDay() * 24L * 60L * 60L * 1000L
                        val initialMillis = runCatching {
                            java.time.LocalDate.parse(scheduledDate).toEpochDay() * 24L * 60L * 60L * 1000L
                        }.getOrDefault(todayMillis)
                        val datePickerState = rememberDatePickerState(
                            initialSelectedDateMillis = initialMillis,
                            selectableDates = object : SelectableDates {
                                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                                    utcTimeMillis >= todayMillis
                            }
                        )
                        DatePickerDialog(
                            onDismissRequest = { showDatePicker = false },
                            confirmButton = {
                                TextButton(onClick = {
                                    datePickerState.selectedDateMillis?.let { millis ->
                                        scheduledDate = java.time.Instant.ofEpochMilli(millis)
                                            .atZone(java.time.ZoneOffset.UTC).toLocalDate().toString()
                                    }
                                    showDatePicker = false
                                }) { Text(if (isEnglish) "Set date" else "तारीख तय करें") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showDatePicker = false }) { Text(if (isEnglish) "Cancel" else "रद्द करें") }                            }
                        ) {
                            DatePicker(state = datePickerState)                        }
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("2. Partner की Category चुनें", fontWeight = FontWeight.Bold, color = TextPrimary)
                    if (selectedPartner == null) Text("पहले Channel Partner चुनें।", fontSize = 12.sp, color = TextSecondary)
                    partnerCategories.forEach { category ->
                        FilterChip(
                            selected = selectedWorkCategory == category,
                            onClick = {
                                selectedWorkCategory = category
                                selectedWorkItems.clear()
                                unitQuotes.clear()
                                totalQuotes.clear()
                            },
                            label = { Text(category.replace("_", " ").replaceFirstChar { it.uppercase() }) }
                        )
                    }
                    if (selectedWorkCategory.isNotBlank()) {
                        Text("3. काम चुनें — हर काम का रेट साथ में", fontWeight = FontWeight.Bold, color = TextPrimary)
                        if (state.isBlank() || district.isBlank()) Text("पहले State और District भरें, तभी रेट दिखेंगे।", color = TextSecondary, fontSize = 11.sp)
                        categoryServices.forEach { item ->
                            val quote = unitQuotes[item.id]
                            val chosen = selectedWorkItems.containsKey(item.id)
                            Card(
                                colors = CardDefaults.cardColors(containerColor = if (chosen) Color(0xFFEFF6FF) else Color.White),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0))
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = chosen,
                                            onCheckedChange = { checked ->
                                                if (checked && quote?.quoteAvailable == true) selectedWorkItems[item.id] = "1"
                                                else { selectedWorkItems.remove(item.id); totalQuotes.remove(item.id) }
                                            },
                                            enabled = quote?.quoteAvailable == true
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(if (isEnglish) item.title else item.hindiTitle ?: item.title, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                            Text(
                                                if (quote?.quoteAvailable == true) "₹${String.format(Locale.US, "%.0f", quote.minimum)} / ${quote.billingUnit}" else if (state.isBlank() || district.isBlank()) "State और District भरें" else "Admin-approved रेट उपलब्ध नहीं",
                                                color = if (quote?.quoteAvailable == true) BrandBlue else Color(0xFFB45309),
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    if (chosen) {
                                        OutlinedTextField(
                                            value = selectedWorkItems[item.id] ?: "1",
                                            onValueChange = { value ->
                                                if (value.matches(Regex("^\\d{0,6}(\\.\\d{0,2})?$"))) selectedWorkItems[item.id] = value
                                            },
                                            label = { Text("मात्रा") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        val total = totalQuotes[item.id]
                                        Text(
                                            if (total?.quoteAvailable == true) "इस काम का कुल: ₹${String.format(Locale.US, "%.0f", total.minimum)} – ₹${String.format(Locale.US, "%.0f", total.maximum)}" else "इस मात्रा का रेट जाँचा जा रहा है…",
                                            fontSize = 11.sp,
                                            color = BrandBlue,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (selectedWorkItems.isNotEmpty()) {
                        Divider()
                        Text("चुने हुए कामों का हिसाब", fontWeight = FontWeight.Bold, color = TextPrimary)
                        selectedWorkItems.forEach { (id, qty) ->
                            val item = services.firstOrNull { it.id == id }
                            val quote = totalQuotes[id]
                            Text("${item?.title ?: id} × $qty = ${if (quote?.quoteAvailable == true) "₹${String.format(Locale.US, "%.0f", quote.minimum)}" else "रेट जाँचा जा रहा है"}", fontSize = 12.sp, color = TextPrimary)
                        }
                        Text(
                            if (allSelectedWorkPriced) "कुल राशि: ₹${String.format(Locale.US, "%.0f", combinedMinimum)} – ₹${String.format(Locale.US, "%.0f", combinedMaximum)}" else "कुल राशि: सभी रेट की जाँच बाकी है",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = BrandBlue
                        )
                    }
                    Text("सामग्री ग्राहक स्वयं उपलब्ध कराएगा।", fontSize = 11.sp, color = TextSecondary)
                }
            }

            // Issue Notes
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (isEnglish) "4. What is the issue? (optional)" else "4. क्या समस्या है? (ज़रूरी नहीं)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(if (isEnglish) "Example: fan is noisy or tap is leaking" else "जैसे: पंखा आवाज़ कर रहा है या नल से पानी टपक रहा है") }
                    )
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (isEnglish) "5. Payment after service" else "5. काम पूरा होने के बाद भुगतान", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                    Text(
                        if (isEnglish) "No payment is due while booking. Pay only after the service is completed and the final bill is shown." else "बुकिंग करते समय कोई भुगतान नहीं करना है। काम पूरा होने और अंतिम बिल दिखने के बाद ही भुगतान करें।",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Text(
                        if (isEnglish) "Choose how you prefer to pay after the work is completed." else "काम पूरा होने के बाद आप किस तरीके से भुगतान करना चाहेंगे?",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = paymentMethod == "cash",
                            onClick = { paymentMethod = "cash" },
                            label = { Text(if (isEnglish) "Cash" else "नकद") }
                        )
                        FilterChip(
                            selected = paymentMethod == "upi",
                            onClick = { paymentMethod = "upi" },
                            label = { Text("UPI") }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = paymentMethod == "card",
                            onClick = { paymentMethod = "card" },
                            label = { Text(if (isEnglish) "Card" else "कार्ड") }
                        )
                        FilterChip(
                            selected = paymentMethod == "netbanking",
                            onClick = { paymentMethod = "netbanking" },
                            label = { Text(if (isEnglish) "Net Banking" else "नेट बैंकिंग") }
                        )
                    }
                }
            }


        }
    }
}