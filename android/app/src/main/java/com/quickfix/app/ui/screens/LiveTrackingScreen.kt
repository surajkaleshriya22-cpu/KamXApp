package com.kamxapp.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.razorpay.Checkout
import kotlinx.coroutines.launch
import org.json.JSONObject
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import com.kamxapp.app.viewmodel.QuickFixViewModel
import kotlinx.coroutines.delay

private val BrandBlue = Color(0xFF2563EB)
private val DeepNavy = Color(0xFF0F172A)
private val CardBg = Color(0xFFFFFFFF)
private val TextPrimary = Color(0xFF0F172A)
private val TextSecondary = Color(0xFF64748B)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveTrackingScreen(
    bookingId: String,
    navController: NavController,
    viewModel: QuickFixViewModel
) {
    val context = LocalContext.current
    val bookings by viewModel.bookings.collectAsState()
    val customerStartOtps by viewModel.customerStartOtps.collectAsState()
    val partnerLiveLocations by viewModel.partnerLiveLocations.collectAsState()
    val booking = bookings.find { it.id == bookingId }
    var paymentInProgress by remember(bookingId) { mutableStateOf(false) }
    var paymentMessage by remember(bookingId) { mutableStateOf<String?>(null) }
    val partnerAssigned = booking != null && (booking.technicianUid.isNotBlank() || !booking.technicianName.isNullOrBlank() || booking.status in listOf("assigned", "technician_en_route", "in_progress", "completed"))
    LaunchedEffect(booking?.id, booking?.status) {
        if (booking != null && booking.status in listOf("assigned", "technician_en_route")) viewModel.loadCustomerStartOtp(booking.id)
    }
    LaunchedEffect(bookingId, booking?.status) {
        if (booking?.status in listOf("assigned", "technician_en_route", "in_progress")) {
            while (true) {
                viewModel.refreshCustomerPartnerLocation(bookingId)
                delay(30_000)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Live Job Tracking",
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            fontSize = 17.sp
                        )
                        Text(
                            "Booking ID: $bookingId",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { navController.navigate("customer_home") { popUpTo("customer_home") { inclusive = true } } }) {
                        Icon(Icons.Default.Home, contentDescription = "Home", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DeepNavy)
            )
        }
    ) { paddingValues ->
        if (booking == null) {
            Box(modifier = Modifier.fillMaxSize().padding(paddingValues), contentAlignment = Alignment.Center) {
                Text("Booking not found.")
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .background(Color(0xFFF8FAFC))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // A start OTP is shown only after a trusted backend assigns and dispatches a partner.
                val customerOtp = customerStartOtps[booking.id].orEmpty()
                if (booking.status in listOf("assigned", "technician_en_route") && customerOtp.isNotBlank()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = DeepNavy),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "SERVICE START OTP",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                customerOtp,
                                color = Color(0xFF60A5FA),
                                fontSize = 32.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 4.sp
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Share this code only after the assigned technician arrives.",
                                color = Color(0xFFCBD5E1),
                                fontSize = 11.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                } else {
                    Surface(
                        color = Color(0xFFEFF6FF),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when (booking.status) {
                                "assigned", "technician_en_route" -> "Your partner is assigned / on the way. Loading your secure 6-digit service-start code..."
                                "in_progress" -> "Service started. The start OTP has already been used."
                                else -> "Your request is saved. A start OTP will appear only after a verified Channel Partner accepts the job."
                            },
                            color = Color(0xFF1E40AF),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }

                // Technician Dispatch Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFDBEAFE)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                (booking.technicianName ?: "T").take(1),
                                fontWeight = FontWeight.Bold,
                                color = BrandBlue,
                                fontSize = 18.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                booking.technicianName?.takeIf { it.isNotBlank() } ?: if (partnerAssigned) "KamXApp Channel Partner assigned" else "Assigning Channel Partner...",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = TextPrimary
                            )
                            Text(
                                if (partnerAssigned) "Assigned KamXApp partner" else "Waiting for partner acceptance",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                            Text(
                                if (partnerAssigned) "Partner assignment received. Contact details will appear when available." else "Partner details will appear here after a verified Channel Partner accepts the job.",
                                fontSize = 11.sp,
                                color = Color(0xFF16A34A)
                            )
                        }
                    }
                }

                // Status Stepper
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("Live Job Milestones", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)

                        val steps = listOf(
                            "Booking Request Saved" to true,
                            "Partner Assigned" to partnerAssigned,
                            "Partner en route" to (booking.status == "technician_en_route"),
                            "Service in progress" to (booking.status == "in_progress" || booking.status == "completed"),
                            "Service marked completed" to (booking.status == "completed")
                        )

                        steps.forEachIndexed { index, (stepText, isDone) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(if (isDone) Color(0xFF10B981) else Color(0xFFCBD5E1)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isDone) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = "Done",
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    stepText,
                                    fontSize = 12.sp,
                                    fontWeight = if (isDone) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isDone) TextPrimary else TextSecondary
                                )
                            }
                        }
                    }
                }

                // Booking Summary Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(14.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Service Details", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                        Text(booking.serviceTitle, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = BrandBlue)
                        Text("Service address: ${booking.customerAddress}", fontSize = 11.sp, color = TextSecondary)
                        val serviceAreaLabel = listOf(booking.city, booking.tehsil, booking.district, booking.state, booking.pincode).filter { it.isNotBlank() }.joinToString(", ")
                        if (serviceAreaLabel.isNotBlank()) Text("क्षेत्र: $serviceAreaLabel", fontSize = 11.sp, color = TextSecondary)
                        if (booking.scheduledDate.isNotBlank() || booking.scheduledTimeSlot.isNotBlank()) Text("समय: ${booking.scheduledDate} ${booking.scheduledTimeSlot}", fontSize = 11.sp, color = TextSecondary)
                        if (booking.paymentMethod.isNotBlank()) Text("भुगतान: ${booking.paymentMethod} · ${booking.paymentStatus}", fontSize = 11.sp, color = TextSecondary)
                        if (booking.notes.isNotBlank()) Text("आपकी जानकारी: ${booking.notes}", fontSize = 11.sp, color = TextSecondary)
                        if (booking.technicianPhone.isNotBlank()) Text("Channel Partner phone: ${booking.technicianPhone}", fontSize = 11.sp, color = TextSecondary)
                        if (booking.serviceDeadline.isNotBlank()) Text("Service deadline: ${booking.serviceDeadline}", fontSize = 11.sp, color = TextSecondary)
                        if (booking.customerLatitude != null && booking.customerLongitude != null) {
                            val latitude = booking.customerLatitude
                            val longitude = booking.customerLongitude
                            val mapUrl = "https://www.openstreetmap.org/export/embed.html?bbox=${longitude - 0.008}%2C${latitude - 0.008}%2C${longitude + 0.008}%2C${latitude + 0.008}&layer=mapnik&marker=$latitude%2C$longitude"
                            Text("ग्राहक द्वारा साझा की गई सेवा लोकेशन", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            AndroidView(
                                factory = { viewContext ->
                                    WebView(viewContext).apply {
                                        settings.javaScriptEnabled = false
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
                                    .height(210.dp)
                            )
                            Text("यह ग्राहक का सेव किया गया GPS पिन है, पार्टनर की live location नहीं।", fontSize = 10.sp, color = TextSecondary)
                        } else {
                            Surface(
                                color = Color(0xFFFFF7ED),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "इस बुकिंग में GPS coordinates सेव नहीं हैं। पता नीचे नक्शे में खोला जा सकता है।",
                                    fontSize = 11.sp,
                                    color = Color(0xFF9A3412),
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                        val partnerLocation = partnerLiveLocations[booking.id]
                        if (booking.status in listOf("assigned", "technician_en_route", "in_progress")) {
                            if (partnerLocation != null) {
                                val partnerLatitude = partnerLocation.latitude
                                val partnerLongitude = partnerLocation.longitude
                                val partnerMapUrl = "https://www.openstreetmap.org/export/embed.html?bbox=${partnerLongitude - 0.008}%2C${partnerLatitude - 0.008}%2C${partnerLongitude + 0.008}%2C${partnerLatitude + 0.008}&layer=mapnik&marker=$partnerLatitude%2C$partnerLongitude"
                                Text("Channel Partner की live location", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                                AndroidView(
                                    factory = { viewContext ->
                                        WebView(viewContext).apply {
                                            settings.javaScriptEnabled = false
                                            settings.domStorageEnabled = false
                                            webViewClient = WebViewClient()
                                            loadUrl(partnerMapUrl)
                                        }
                                    },
                                    update = { webView -> if (webView.url != partnerMapUrl) webView.loadUrl(partnerMapUrl) },
                                    modifier = Modifier.fillMaxWidth().height(210.dp)
                                )
                                Text("अंतिम GPS अपडेट ${partnerLocation.ageSeconds} सेकंड पहले मिला। अपडेट हर 30 सेकंड में जाँचा जाता है।", fontSize = 10.sp, color = TextSecondary)
                            } else {
                                Text("Channel Partner ने अभी live GPS साझा नहीं किया है, या पिछला GPS अपडेट 5 मिनट से पुराना है।", fontSize = 11.sp, color = TextSecondary)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                val mapQuery = if (booking.customerLatitude != null && booking.customerLongitude != null) "${booking.customerLatitude},${booking.customerLongitude}" else booking.customerAddress
                                val mapUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(mapQuery))
                                context.startActivity(Intent(Intent.ACTION_VIEW, mapUri))
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Map, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("View service address on map")
                        }
                        if (booking.status == "completed" && booking.paymentStatus != "paid" && booking.totalAmount > 0) {
                            Divider(color = Color(0xFFE2E8F0))
                            Text("अंतिम बिल / Final bill", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                            Text("₹${booking.totalAmount}", fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = BrandBlue)
                            val selectedPaymentMethod = booking.paymentMethod.trim().lowercase().ifBlank { "cash" }
                            val onlinePaymentSelected = selectedPaymentMethod in setOf("upi", "card", "netbanking")
                            val paymentMethodLabel = when (selectedPaymentMethod) {
                                "upi" -> "UPI"
                                "card" -> if (isEnglish) "Card" else "कार्ड"
                                "netbanking" -> if (isEnglish) "Net Banking" else "नेट बैंकिंग"
                                else -> if (isEnglish) "Cash" else "नकद"
                            }
                            Text(
                                if (onlinePaymentSelected) {
                                    if (isEnglish) "Service completed. Pay the final bill using $paymentMethodLabel now. No payment was taken at booking." else "काम पूरा हो चुका है। अब अंतिम बिल का भुगतान $paymentMethodLabel से करें। बुकिंग के समय कोई पैसा नहीं लिया गया।"
                                } else {
                                    if (isEnglish) "Service completed. Please pay the Channel Partner in cash. No payment was taken at booking." else "काम पूरा हो चुका है। कृपया Channel Partner को नकद भुगतान करें। बुकिंग के समय कोई पैसा नहीं लिया गया।"
                                },
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                            if (onlinePaymentSelected) Button(
                                onClick = {
                                    if (paymentInProgress) return@Button
                                    val activity = context.findActivity()
                                    val lifecycleOwner = activity as? LifecycleOwner
                                    if (activity == null || lifecycleOwner == null) {
                                        paymentMessage = "भुगतान स्क्रीन नहीं खुल सकी। कृपया ऐप दोबारा खोलें।"
                                        return@Button
                                    }
                                    paymentInProgress = true
                                    paymentMessage = null
                                    lifecycleOwner.lifecycleScope.launch {
                                        try {
                                            val order = createCustomerBookingPaymentOrder(booking.id)
                                            val options = JSONObject().apply {
                                                put("name", "KamXApp")
                                                put("description", "Completed service payment")
                                                put("order_id", order.orderId)
                                                put("currency", order.currency)
                                                put("amount", order.amountPaise)
                                                put("method", JSONObject().put("upi", if (selectedPaymentMethod == "upi") 1 else 0).put("card", if (selectedPaymentMethod == "card") 1 else 0).put("netbanking", if (selectedPaymentMethod == "netbanking") 1 else 0).put("wallet", 0))
                                                put("theme", JSONObject().put("color", "#2563EB"))
                                                put("prefill", JSONObject())
                                                put("notes", JSONObject().put("bookingId", booking.id))
                                            }
                                            val checkout = Checkout()
                                            checkout.setKeyID(order.keyId)
                                            CustomerBookingPaymentResult.callback = { paymentId, paidOrderId, signature, failure ->
                                                lifecycleOwner.lifecycleScope.launch {
                                                    try {
                                                        if (failure != null || paymentId.isNullOrBlank() || paidOrderId != order.orderId || signature.isNullOrBlank()) {
                                                            paymentMessage = failure ?: "भुगतान की पुष्टि नहीं मिली। बुकिंग unpaid रहेगी।"
                                                        } else {
                                                            verifyCustomerBookingPayment(booking.id, paidOrderId, paymentId, signature)
                                                            paymentMessage = "भुगतान सर्वर से सत्यापित हो गया।"
                                                        }
                                                    } catch (error: Exception) {
                                                        paymentMessage = error.localizedMessage ?: "भुगतान सत्यापित नहीं हो सका।"
                                                    } finally {
                                                        paymentInProgress = false
                                                    }
                                                }
                                            }
                                            checkout.open(activity, options)
                                        } catch (error: Exception) {
                                            CustomerBookingPaymentResult.callback = null
                                            paymentMessage = error.localizedMessage ?: "भुगतान शुरू नहीं हो सका।"
                                            paymentInProgress = false
                                        }
                                    }
                                },
                                enabled = !paymentInProgress,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue)
                            ) {
                                Text(if (paymentInProgress) "भुगतान शुरू हो रहा है..." else if (isEnglish) "Pay completed service — $paymentMethodLabel" else "काम पूरा हुआ — $paymentMethodLabel से भुगतान करें")
                            }
                            paymentMessage?.let { Text(it, fontSize = 11.sp, color = if (booking.paymentStatus == "paid") Color(0xFF15803D) else TextSecondary) }
                        } else {
                            Text(
                                if (booking.paymentStatus == "paid") "Payment confirmed: ₹${booking.totalAmount}"
                                else if (booking.status == "completed") "काम पूरा हुआ। अंतिम बिल उपलब्ध नहीं है; Admin से संपर्क करें।"
                                else "काम पूरा होने के बाद ही भुगतान होगा। अभी कोई भुगतान नहीं करना है।",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = TextSecondary
                            )
                        }
                    }
                }

                Button(
                    onClick = { navController.navigate("customer_home") { popUpTo("customer_home") { inclusive = true } } },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Return to Home")
                }
            }
        }
    }
}
