package com.kamxapp.app.ui.screens
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.kamxapp.app.data.model.AdminMasterPaymentConfig
import com.kamxapp.app.data.model.Booking
import com.kamxapp.app.data.model.PayoutRecord
import com.kamxapp.app.data.model.User
import com.kamxapp.app.data.model.UserRole
import com.kamxapp.app.viewmodel.AdminRateCard
import com.kamxapp.app.viewmodel.AdminRateCardDraft
import com.kamxapp.app.viewmodel.QuickFixViewModel
import com.kamxapp.app.data.model.ServiceItem

// Modern Dark Blue and Crisp White Theme Colors
private val DarkNavy = Color(0xFF0F172A)
private val DeepBlue = Color(0xFF1E3A8A)
private val BrandBlue = Color(0xFF2563EB)
private val AccentCyan = Color(0xFF0284C7)
private val CardBg = Color(0xFFFFFFFF)
private val BorderColor = Color(0xFFE2E8F0)
private val TextPrimary = Color(0xFF0F172A)
private val TextSecondary = Color(0xFF64748B)

enum class AdminTab(val title: String) {
    OVERVIEW("Overview"),
    CUSTOMERS("Customers"),
    TECHNICIANS("Technicians"),
    BOOKINGS("Bookings"),
    COMMISSIONS("Payments & Payouts"),
    REVIEWS("Reviews"),
    RATES("Rates"),
    FIRESTORE("Firestore")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    navController: NavController,
    viewModel: QuickFixViewModel,
    authViewModel: com.kamxapp.app.viewmodel.AuthViewModel
) {
    val bookings by viewModel.bookings.collectAsState()
    val technicians by viewModel.technicians.collectAsState()
    val customers by viewModel.customers.collectAsState()
    val commissionSettings by viewModel.commissionSettings.collectAsState()
    val adminPaymentConfig by viewModel.adminPaymentConfig.collectAsState()
    val payouts by viewModel.payouts.collectAsState()
    val firestoreStatus by viewModel.firestoreSyncStatus.collectAsState()
    val commissionSettingsStatus by viewModel.commissionSettingsStatus.collectAsState()
    val bookingAssignmentStatus by viewModel.bookingAssignmentStatus.collectAsState()
    val rateCards by viewModel.rateCards.collectAsState()
    val services by viewModel.services.collectAsState()
    val rateCardActionStatus by viewModel.rateCardActionStatus.collectAsState()
    val isEnglish = LocalQuickFixLanguage.current.value == "en"

    var activeTab by remember { mutableStateOf(AdminTab.OVERVIEW) }
    var selectedTradeFilter by remember { mutableStateOf("all") }
    var selectedBookingStatus by remember { mutableStateOf("all") }

    // KPI Metrics
    val totalCustomers = customers.size
    val totalChannelPartners = technicians.size
    val totalElectricians = technicians.filter { it.trades.contains("electrician") }.size
    val totalPlumbers = technicians.filter { it.trades.contains("plumber") }.size
    val totalBookings = bookings.size
    val totalRevenueGmv = bookings.sumOf { it.totalAmount.coerceAtLeast(0) }
    val totalCollectedAmount = bookings
        .filter { it.paymentStatus.trim().equals("paid", ignoreCase = true) }
        .sumOf { it.totalAmount.coerceAtLeast(0) }
    val totalAwaitingPayment = bookings
        .filter { it.paymentStatus.trim().equals("pending", ignoreCase = true) }
        .sumOf { it.totalAmount.coerceAtLeast(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Image(
                            painter = painterResource(id = com.kamxapp.app.R.drawable.kamxapp_brand_mark),
                            contentDescription = "KamXApp — हर काम का एक समाधान",
                            modifier = Modifier.size(38.dp)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (isEnglish) "KamXApp Admin HQ" else "KamXApp एडमिन मुख्यालय",
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontSize = 18.sp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            if (isEnglish) "Operations & Marketplace Governance" else "ऑपरेशन और मार्केटप्लेस प्रबंधन",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = if (isEnglish) "Back" else "वापस जाएँ", tint = Color.White)
                    }
                },
                actions = {
                    QuickFixLanguageSelector()
                    IconButton(onClick = { viewModel.triggerFirestoreSync() }) {
                        Icon(Icons.Default.Refresh, contentDescription = if (isEnglish) "Sync" else "सिंक करें", tint = Color.White)
                    }
                    IconButton(onClick = {
                        authViewModel.signOut()
                        navController.navigate("admin_login") {
                            popUpTo("admin_dashboard") { inclusive = true }
                            launchSingleTop = true
                        }
                    }) {
                        Icon(Icons.Default.ExitToApp, contentDescription = if (isEnglish) "Logout" else "लॉग आउट", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkNavy)
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(Color(0xFFF8FAFC))
        ) {
            // Horizontal Navigation Scroll Tabs
            ScrollableTabRow(
                selectedTabIndex = activeTab.ordinal,
                containerColor = DarkNavy,
                contentColor = Color.White,
                edgePadding = 12.dp
            ) {
                AdminTab.values().forEach { tab ->
                    Tab(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        text = {
                            Text(
                                if (isEnglish) tab.title else when (tab) { AdminTab.OVERVIEW -> "सारांश"; AdminTab.CUSTOMERS -> "ग्राहक"; AdminTab.TECHNICIANS -> "पार्टनर"; AdminTab.BOOKINGS -> "बुकिंग"; AdminTab.COMMISSIONS -> "भुगतान"; AdminTab.REVIEWS -> "रिव्यू"; AdminTab.RATES -> "रेट"; AdminTab.FIRESTORE -> "डेटाबेस" },
                                fontWeight = if (activeTab == tab) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp,
                                color = if (activeTab == tab) Color(0xFF60A5FA) else Color(0xFF94A3B8)
                            )
                        }
                    )
                }
            }

            // Tab Content Body
            when (activeTab) {
                AdminTab.OVERVIEW -> OverviewTab(
                    totalCustomers = totalCustomers,
                    totalChannelPartners = totalChannelPartners,
                    totalElectricians = totalElectricians,
                    totalPlumbers = totalPlumbers,
                    totalBookings = totalBookings,
                    totalRevenueGmv = totalRevenueGmv,
                    totalCollectedAmount = totalCollectedAmount,
                    totalAwaitingPayment = totalAwaitingPayment,
                    firestoreStatus = firestoreStatus,
                    onNavigateToTab = { activeTab = it }
                )
                AdminTab.CUSTOMERS -> CustomersTab(customers = customers, isEnglish = isEnglish)
                AdminTab.TECHNICIANS -> TechniciansTab(
                    technicians = technicians,
                    selectedFilter = selectedTradeFilter,
                    isEnglish = isEnglish,
                    onFilterChange = { selectedTradeFilter = it },
                    onApproveKyc = { viewModel.approveTechnicianKyc(it) },
                    onRejectKyc = { viewModel.rejectTechnicianKyc(it) }
                )
                AdminTab.BOOKINGS -> BookingsTab(
                    bookings = bookings,
                    customers = customers,
                    technicians = technicians,
                    assignmentStatus = bookingAssignmentStatus,
                    selectedStatus = selectedBookingStatus,
                    isEnglish = isEnglish,
                    onStatusChange = { selectedBookingStatus = it },
                    onAssignPartner = { bookingId, partnerUid -> viewModel.reassignBooking(bookingId, partnerUid) }
                )
                AdminTab.COMMISSIONS -> CommissionsTab(
                    settings = commissionSettings,
                    bookings = bookings,
                    payouts = payouts,
                    adminConfig = adminPaymentConfig,
                    commissionStatus = commissionSettingsStatus,
                    onSave = { elec, plumb, fee -> viewModel.updateCommissionSettings(elec, plumb, fee) },
                    onApprovePayout = { pId -> viewModel.adminApprovePayout(pId) },
                    onHoldPayout = { pId, reason -> viewModel.adminHoldPayout(pId, reason) },
                    onIssueRefund = { bId, amt, reason -> viewModel.adminIssueCustomerRefund(bId, amt, reason) },
                    onUpdateAdminConfig = { cfg -> viewModel.updateAdminPaymentConfig(cfg) },
                    onSaveAdminBank = { bank, type, holder, account, ifsc -> viewModel.saveAdminBankDetails(bank, type, holder, account, ifsc) },
                    onLoadAdminBank = { viewModel.loadAdminBankDetails() },
                    bankSaveStatus = firestoreStatus,
                    isEnglish = isEnglish
                )
                AdminTab.REVIEWS -> ReviewsTab(bookings = bookings)
                AdminTab.RATES -> RatesTab(
                    rateCards = rateCards,
                    services = services,
                    actionStatus = rateCardActionStatus,
                    isEnglish = isEnglish,
                    onApprove = { viewModel.approveRateCard(it) },
                    onRetire = { viewModel.retireRateCard(it) },
                    onApplyAdjustment = { id, percent -> viewModel.applyRateCardAdjustment(id, percent) },
                    onCreate = { draft -> viewModel.createRateCard(draft) }
                )
                AdminTab.FIRESTORE -> FirestoreTab(
                    status = firestoreStatus,
                    commissionStatus = commissionSettingsStatus,
                    onSync = { viewModel.triggerFirestoreSync() }
                )
            }
        }
    }
}

@Composable
fun OverviewTab(
    totalCustomers: Int,
    totalChannelPartners: Int,
    totalElectricians: Int,
    totalPlumbers: Int,
    totalBookings: Int,
    totalRevenueGmv: Int,
    totalCollectedAmount: Int,
    totalAwaitingPayment: Int,
    firestoreStatus: String,
    onNavigateToTab: (AdminTab) -> Unit
) {
    val englishMode = LocalQuickFixLanguage.current.value == "en"
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Real-time Firestore Banner
        Card(
            colors = CardDefaults.cardColors(containerColor = DeepBlue),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(112.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF10B981))
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(if (englishMode) "Cloud Firestore Real-Time Sync" else "Cloud Firestore लाइव सिंक", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
                        Text(firestoreStatus, color = Color(0xFFBFDBFE), fontSize = 11.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (englishMode) "Connected" else "कनेक्टेड", color = Color(0xFFBAE6FD), fontSize = 10.sp, maxLines = 1)
            }
        }

        // Metrics Grid (5 KPI Cards requested by User)
        Text(if (englishMode) "Primary Marketplace Metrics" else "मुख्य मार्केटप्लेस आँकड़े", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 16.sp)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KpiCard(
                title = if (englishMode) "Total Customers" else "कुल ग्राहक",
                value = totalCustomers.toString(),
                subtitle = "Accounts in loaded data",
                color = BrandBlue,
                modifier = Modifier.weight(1f),
                onClick = { onNavigateToTab(AdminTab.CUSTOMERS) }
            )
            KpiCard(
                title = if (englishMode) "Total Bookings" else "कुल बुकिंग",
                value = totalBookings.toString(),
                subtitle = "Requests in loaded data",
                color = Color(0xFF8B5CF6),
                modifier = Modifier.weight(1f),
                onClick = { onNavigateToTab(AdminTab.BOOKINGS) }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            KpiCard(
                title = if (englishMode) "Channel Partners" else "चैनल पार्टनर",
                value = totalChannelPartners.toString(),
                subtitle = if (englishMode) "Registered partners" else "रजिस्टर्ड पार्टनर",
                color = Color(0xFF0D9488),
                modifier = Modifier.weight(1f),
                onClick = { onNavigateToTab(AdminTab.TECHNICIANS) }
            )
            KpiCard(
                title = if (englishMode) "Electricians" else "इलेक्ट्रीशियन",
                value = totalElectricians.toString(),
                subtitle = "Wiremen & Technicians",
                color = Color(0xFFF59E0B),
                modifier = Modifier.weight(1f),
                onClick = { onNavigateToTab(AdminTab.TECHNICIANS) }
            )
            KpiCard(
                title = if (englishMode) "Plumbers" else "प्लंबर",
                value = totalPlumbers.toString(),
                subtitle = "Pipe & Sanity Pros",
                color = Color(0xFF06B6D4),
                modifier = Modifier.weight(1f),
                onClick = { onNavigateToTab(AdminTab.TECHNICIANS) }
            )
        }

        // Revenue Card (Large)
        Card(
            colors = CardDefaults.cardColors(containerColor = CardBg),
            shape = RoundedCornerShape(12.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
            modifier = Modifier.fillMaxWidth().clickable { onNavigateToTab(AdminTab.COMMISSIONS) }
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(if (englishMode) "Total booking value" else "कुल बुकिंग राशि", fontSize = 12.sp, color = TextSecondary)
                Spacer(modifier = Modifier.height(4.dp))
                Text("₹$totalRevenueGmv", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = DeepBlue)

                Spacer(modifier = Modifier.height(12.dp))
                Divider(color = Color(0xFFF1F5F9))
                Spacer(modifier = Modifier.height(12.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(if (englishMode) "Payments collected" else "मिले हुए भुगतान", fontSize = 11.sp, color = TextSecondary)
                        Text("₹$totalCollectedAmount", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (englishMode) "Awaiting payment (estimate)" else "भुगतान बाकी (अनुमान)", fontSize = 11.sp, color = TextSecondary)
                        Text("₹$totalAwaitingPayment", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    }
                }
            }
        }
    }
}

@Composable
fun KpiCard(
    title: String,
    value: String,
    subtitle: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
        modifier = modifier.clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, fontSize = 11.sp, color = TextSecondary)
            Spacer(modifier = Modifier.height(4.dp))
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = color)
            Spacer(modifier = Modifier.height(2.dp))
            Text(subtitle, fontSize = 10.sp, color = Color(0xFF94A3B8))
        }
    }
}

@Composable
fun CustomersTab(customers: List<User>, isEnglish: Boolean) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(if (isEnglish) "Registered Indian Customers (${customers.size})" else "रजिस्टर्ड भारतीय ग्राहक (${customers.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
        }
        items(customers) { customer ->
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(customer.displayName, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                        Surface(
                            color = Color(0xFFDCFCE7),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text("Active", color = Color(0xFF166534), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        if (customer.quickFixId.isNotBlank()) "Customer ID: ${customer.quickFixId}" else "Customer ID: Not assigned",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BrandBlue
                    )
                    Text(customer.phoneNumber, fontSize = 13.sp, color = TextSecondary)
                    Text(customer.email, fontSize = 12.sp, color = Color(0xFF64748B))
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("📍 ${customer.address}", fontSize = 11.sp, color = Color(0xFF475569))
                }
            }
        }
    }
}

@Composable
fun TechniciansTab(
    technicians: List<User>,
    selectedFilter: String,
    isEnglish: Boolean,
    onFilterChange: (String) -> Unit,
    onApproveKyc: (String) -> Unit,
    onRejectKyc: (String) -> Unit
) {
    val filtered = if (selectedFilter == "all") technicians else technicians.filter { it.trades.contains(selectedFilter) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        // Trade filter chips
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            listOf(
                "all" to "All Partners",
                "electrician" to if (isEnglish) "Electricians" else "इलेक्ट्रीशियन",
                "ac_fridge" to "AC / Fridge",
                "plumber" to if (isEnglish) "Plumbers" else "प्लंबर",
                "welder" to "Welders",
                "mechanic" to "Mechanics",
                "driver" to "Drivers",
                "tourist_guide" to "Tourist Guides",
                "contractor" to "Contractors",
                "bike_rider" to "Bike Rider Captains",
                "car_wash" to "Car Washing",
                "transport" to "Transport & Delivery"
            ).forEach { (key, label) ->
                FilterChip(
                    selected = selectedFilter == key,
                    onClick = { onFilterChange(key) },
                    label = { Text(label, fontSize = 12.sp) }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(filtered) { tech ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(tech.displayName, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                                Text(
                                    if (tech.quickFixId.isNotBlank()) "Partner ID: ${tech.quickFixId}" else "Partner ID: Not assigned",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = BrandBlue
                                )
                                Text("Trade: ${tech.trades.joinToString(", ")} • ${tech.experienceYears}y exp", fontSize = 12.sp, color = TextSecondary)
                            }
                            Surface(
                                color = if (tech.isVerified) Color(0xFFDCFCE7) else Color(0xFFFEF3C7),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    if (tech.isVerified) "Certified & Verified" else "Qualification Audit Pending",
                                    color = if (tech.isVerified) Color(0xFF166534) else Color(0xFF92400E),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        // Qualification Certificate Box
                        Surface(
                            color = Color(0xFFF1F5F9),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(
                                    "Trade Credential: ${tech.qualificationType}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF1E3A8A)
                                )
                                Text(
                                    "Cert / Reg No: ${if (tech.qualificationRegNumber.isNotBlank()) tech.qualificationRegNumber else tech.kycDocNumber}",
                                    fontSize = 11.sp,
                                    color = Color(0xFF334155)
                                )
                                if (tech.qualificationInstitute.isNotBlank()) {
                                    Text(
                                        "Institute: ${tech.qualificationInstitute}",
                                        fontSize = 10.sp,
                                        color = Color(0xFF64748B)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text("KYC Doc: ${tech.kycDocType} (${tech.kycDocNumber})", fontSize = 11.sp, color = Color(0xFF475569))
                        Text("UPI ID: ${tech.upiId}", fontSize = 11.sp, color = Color(0xFF475569))

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!tech.isVerified) {
                                Button(
                                    onClick = { onApproveKyc(tech.uid) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Approve & Certify", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { onRejectKyc(tech.uid) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Reject", fontSize = 12.sp, color = Color(0xFFEF4444))
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { onRejectKyc(tech.uid) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Revoke Certification", fontSize = 12.sp, color = Color(0xFFEF4444))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BookingsTab(
    bookings: List<Booking>,
    customers: List<User>,
    technicians: List<User>,
    assignmentStatus: String,
    selectedStatus: String,
    isEnglish: Boolean,
    onStatusChange: (String) -> Unit,
    onAssignPartner: (String, String) -> Unit
) {
    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(if (isEnglish) "All Bookings & Dispatches (${bookings.size})" else "सभी बुकिंग और काम (${bookings.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
            if (assignmentStatus.isNotBlank()) {
                Text(assignmentStatus, fontSize = 11.sp, color = BrandBlue, modifier = Modifier.padding(top = 6.dp))
            }
        }
        items(bookings) { booking ->
            val customerProfile = customers.firstOrNull { it.uid == booking.customerUid }
            val assignedPartnerProfile = technicians.firstOrNull { it.uid == booking.technicianUid }
            val savedBookingName = booking.customerName.trim()
            val displayCustomerName = if (savedBookingName.isBlank() || savedBookingName.equals("QuickFix Customer", ignoreCase = true) || savedBookingName.equals("KamXApp Customer", ignoreCase = true)) {
                customerProfile?.displayName?.takeIf { it.isNotBlank() }
                    ?: customerProfile?.phoneNumber?.takeIf { it.isNotBlank() }?.let { "Customer • ${it.takeLast(4)}" }
                    ?: booking.customerPhone.takeIf { it.isNotBlank() }?.let { "Customer • ${it.takeLast(4)}" }
                    ?: "Customer name unavailable"
            } else savedBookingName
            val displayCustomerPhone = booking.customerPhone.ifBlank { customerProfile?.phoneNumber.orEmpty() }
            val hasValidPriceSnapshot = booking.totalAmount > 0 &&
                (booking.lineItems.isEmpty() || booking.lineItems.all {
                    it.lineTotalMinimum > 0.0 && it.lineTotalMaximum >= it.lineTotalMinimum
                })
            // Do not infer a city mismatch by searching free-text address strings or
            // comparing a city (e.g. Rau) with its parent district (Indore).
            // Dispatch still validates the structured service area and live GPS on the server.
            val displayAddress = booking.customerAddress.trim()
            // Structured service-area fields are authoritative. Do not display a stale
            // profile city (for example Bengaluru) beside an Indore-area booking.
            val displayServiceArea = listOf(booking.tehsil, booking.district, booking.state, booking.pincode)
                .filter { it.isNotBlank() }.distinct().joinToString(", ")
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("BK-${booking.id.filter { it.isLetterOrDigit() }.takeLast(6).uppercase()}", fontWeight = FontWeight.Bold, color = BrandBlue, fontSize = 13.sp)
                        Surface(
                            color = when (booking.status) {
                                "completed" -> Color(0xFFDCFCE7)
                                "technician_en_route" -> Color(0xFFDBEAFE)
                                else -> Color(0xFFFEF3C7)
                            },
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                booking.status.replace("_", " ").uppercase(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                color = when (booking.status) {
                                    "completed" -> Color(0xFF166534)
                                    "technician_en_route" -> Color(0xFF1E40AF)
                                    else -> Color(0xFF92400E)
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(booking.serviceTitle, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimary)
                    Text("Customer: ${displayCustomerName.ifBlank { "Name not available" }}", fontSize = 12.sp, color = TextSecondary)
                    customerProfile?.quickFixId?.takeIf { it.isNotBlank() }?.let {
                        Text("Customer ID: ${it.replace(Regex("^QFC-"), "KXC-")}", fontSize = 11.sp, color = BrandBlue, fontWeight = FontWeight.SemiBold)
                    }
                    assignedPartnerProfile?.quickFixId?.takeIf { it.isNotBlank() }?.let {
                        Text("Partner ID: ${it.replace(Regex("^QFP-"), "KXP-")}", fontSize = 11.sp, color = BrandBlue, fontWeight = FontWeight.SemiBold)
                    }
                    Text("Assigned: ${booking.technicianName?.takeIf { it.isNotBlank() } ?: "Pending Allocation"}", fontSize = 12.sp, color = TextSecondary)
                    Text(
                        when {
                            booking.totalAmount > 0 -> "Booking total: ₹${booking.totalAmount}"
                            booking.quoteMinimum > 0.0 && booking.quoteMaximum > booking.quoteMinimum -> "Approved rate estimate: ₹${booking.quoteMinimum.toInt()}–₹${booking.quoteMaximum.toInt()}"
                            booking.quoteMinimum > 0.0 -> "Approved rate estimate: ₹${booking.quoteMinimum.toInt()}"
                            else -> if (isEnglish) "Unpriced booking: no valid approved price snapshot — do not dispatch" else "बिना स्वीकृत कीमत वाली बुकिंग — पार्टनर न भेजें"
                        },
                        fontSize = 12.sp, fontWeight = FontWeight.Bold, color = DeepBlue
                    )
                    if (displayAddress.isNotBlank()) {
                        Text("Address: $displayAddress", fontSize = 11.sp, color = TextSecondary)
                    }
                    if (displayServiceArea.isNotBlank()) Text("Service area: $displayServiceArea", fontSize = 11.sp, color = TextSecondary)
                    if (booking.scheduledDate.isNotBlank() || booking.scheduledTimeSlot.isNotBlank()) Text("Schedule: ${booking.scheduledDate} ${booking.scheduledTimeSlot}", fontSize = 11.sp, color = TextSecondary)
                    if (displayCustomerPhone.isNotBlank()) Text("Customer phone: $displayCustomerPhone", fontSize = 11.sp, color = TextSecondary)
                    if (booking.technicianPhone.isNotBlank()) Text("Partner phone: ${booking.technicianPhone}", fontSize = 11.sp, color = TextSecondary)
                    if (booking.notes.isNotBlank()) Text("Customer notes: ${booking.notes}", fontSize = 11.sp, color = TextSecondary)
                    Text("Payment: ${booking.paymentMethod.ifBlank { "unknown" }} · ${booking.paymentStatus}", fontSize = 11.sp, color = TextSecondary)
                    if (booking.acceptedAt.isNotBlank()) Text("Accepted: ${booking.acceptedAt}", fontSize = 10.sp, color = TextSecondary)
                    if (booking.serviceDeadline.isNotBlank()) Text("Service deadline: ${booking.serviceDeadline}", fontSize = 10.sp, color = TextSecondary)
                    if (booking.lineItems.isNotEmpty() && hasValidPriceSnapshot) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                            Text("Item-wise approved rates / अलग-अलग काम का रेट", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = BrandBlue)
                            booking.lineItems.forEach { line ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${line.serviceTitle} × ${line.quantity} ${line.billingUnit.replace('_', ' ')}", fontSize = 10.sp, color = TextSecondary, modifier = Modifier.weight(1f))
                                    Text("₹${line.lineTotalMinimum.toInt()}${if (line.lineTotalMaximum != line.lineTotalMinimum) "–₹${line.lineTotalMaximum.toInt()}" else ""}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                }
                            }
                            Text("कुल item-wise अनुमान: ₹${booking.lineItems.sumOf { it.lineTotalMinimum }.toInt()} – ₹${booking.lineItems.sumOf { it.lineTotalMaximum }.toInt()}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = DeepBlue)
                        }
                    } else if (!hasValidPriceSnapshot) {
                        Text(
                            if (isEnglish) "No valid positive approved rate snapshot. Approve the local rate and ask the customer to create a new booking before dispatch." else "सकारात्मक स्वीकृत रेट उपलब्ध नहीं है। रेट मंजूर होने के बाद ग्राहक से नई बुकिंग करवाएँ; अभी पार्टनर न भेजें।",
                            fontSize = 10.sp, color = Color(0xFFB45309), fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        Text("इस booking में item-wise rate snapshot उपलब्ध नहीं है।", fontSize = 10.sp, color = Color(0xFFB45309))
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    if (!hasValidPriceSnapshot) {
                        Text(
                            if (isEnglish) "Partner dispatch is locked until a positive approved price is saved." else "सकारात्मक स्वीकृत कीमत सेव होने तक पार्टनर आवंटन बंद है।",
                            fontSize = 10.sp, color = Color(0xFFB45309), fontWeight = FontWeight.Bold
                        )
                    } else if (booking.technicianUid.isBlank() || booking.status == "assigned") {
                        val eligiblePartners = technicians.filter {
                            it.isOnline && it.isVerified && it.approvalStatus == "approved" && !it.isSuspended
                        }
                        var partnerMenuExpanded by remember(booking.id) { mutableStateOf(false) }
                        var selectedPartnerUid by remember(booking.id) { mutableStateOf("") }
                        Text(
                            if (isEnglish) "Partner dispatch: select an approved, verified and online partner." else "पार्टनर आवंटन: मंजूर, सत्यापित और ऑनलाइन पार्टनर चुनें।",
                            fontSize = 10.sp, color = Color(0xFFB45309)
                        )
                        if (eligiblePartners.isEmpty()) {
                            Text(
                                if (isEnglish) "No verified online partner is currently available." else "अभी कोई सत्यापित ऑनलाइन पार्टनर उपलब्ध नहीं है।",
                                fontSize = 10.sp, color = Color(0xFFB45309)
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    OutlinedButton(onClick = { partnerMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                                        val selectedPartner = eligiblePartners.firstOrNull { it.uid == selectedPartnerUid }
                                        Text(selectedPartner?.displayName ?: if (isEnglish) "Select partner" else "पार्टनर चुनें", fontSize = 11.sp)
                                    }
                                    DropdownMenu(expanded = partnerMenuExpanded, onDismissRequest = { partnerMenuExpanded = false }) {
                                        eligiblePartners.forEach { partner ->
                                            DropdownMenuItem(
                                                text = { Text("${partner.displayName} · ${partner.city}") },
                                                onClick = {
                                                    selectedPartnerUid = partner.uid
                                                    partnerMenuExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                                Button(
                                    onClick = { onAssignPartner(booking.id, selectedPartnerUid) },
                                    enabled = selectedPartnerUid.isNotBlank()
                                ) {
                                    Text(if (isEnglish) "Assign" else "आवंटित करें", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CommissionsTab(
    settings: com.kamxapp.app.data.model.CommissionSettings,
    bookings: List<Booking>,
    payouts: List<PayoutRecord>,
    adminConfig: AdminMasterPaymentConfig,
    commissionStatus: String,
    onSave: (Int, Int, Int) -> Unit,
    onApprovePayout: (String) -> Unit,
    onHoldPayout: (String, String) -> Unit,
    onIssueRefund: (String, Int, String) -> Unit,
    onUpdateAdminConfig: (AdminMasterPaymentConfig) -> Unit,
    onSaveAdminBank: (String, String, String, String, String) -> Unit,
    onLoadAdminBank: () -> Unit,
    bankSaveStatus: String,
    isEnglish: Boolean
) {
    var elecPct by remember(settings.electricianCommissionPct) { mutableStateOf(settings.electricianCommissionPct.toString()) }
    var plumbPct by remember(settings.plumberCommissionPct) { mutableStateOf(settings.plumberCommissionPct.toString()) }
    var fee by remember(settings.convenienceFee) { mutableStateOf(settings.convenienceFee.toString()) }

    var masterUpi by remember { mutableStateOf(adminConfig.masterUpiVpa) }
    var masterBank by remember { mutableStateOf(adminConfig.receivingBankName) }
    var bankNameInput by remember { mutableStateOf("") }
    var bankHolderInput by remember { mutableStateOf("") }
    var bankAccountTypeInput by remember { mutableStateOf("savings") }
    var bankAccountInput by remember { mutableStateOf("") }
    var bankIfscInput by remember { mutableStateOf("") }
    var bankMenuExpanded by remember { mutableStateOf(false) }
    val indianBanks = listOf("State Bank of India", "HDFC Bank", "ICICI Bank", "Punjab National Bank", "Bank of Baroda", "Axis Bank", "Canara Bank", "Union Bank of India", "Kotak Mahindra Bank", "IDFC FIRST Bank", "IndusInd Bank", "Yes Bank", "Indian Bank", "Central Bank of India", "Bank of India", "Other")

    var activeSubTab by remember { mutableStateOf("master_account") } // "master_account", "payouts", "history", "reports", "settings"
    var statusFilter by remember { mutableStateOf("all") } // "all", "paid", "pending", "failed"
    var reportMode by remember { mutableStateOf("daily") } // "daily", "monthly"

    LaunchedEffect(activeSubTab) {
        if (activeSubTab == "master_account") onLoadAdminBank()
    }

    // Rehydrate editable bank metadata whenever the server-backed account is loaded.
    // The full account number is intentionally never fetched back to the client.
    LaunchedEffect(adminConfig.receivingBankName, adminConfig.accountHolderName, adminConfig.ifscCode, adminConfig.accountNumberMasked, adminConfig.bankAccountType) {
        if (adminConfig.receivingBankName.isNotBlank()) bankNameInput = adminConfig.receivingBankName
        if (adminConfig.accountHolderName.isNotBlank()) bankHolderInput = adminConfig.accountHolderName
        if (adminConfig.ifscCode.isNotBlank()) bankIfscInput = adminConfig.ifscCode
        if (adminConfig.bankAccountType.isNotBlank()) bankAccountTypeInput = adminConfig.bankAccountType
    }

    val totalReceived = bookings
        .filter { it.paymentStatus.trim().equals("paid", ignoreCase = true) }
        .sumOf { it.totalAmount.coerceAtLeast(0) }
    val pendingAmount = bookings
        .filter { it.paymentStatus.trim().equals("pending", ignoreCase = true) }
        .sumOf { it.totalAmount.coerceAtLeast(0) }
    val techPayments = bookings.filter { it.status == "completed" || it.id == "QF-84920" }.sumOf { it.technicianPayout }
    val pendingEscrowPayouts = payouts.filter { it.status == "pending_approval" || it.status == "held_in_escrow" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Master Admin Account Badge
        Surface(
            color = DeepBlue,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Admin Master Payment Control", fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp)
                    Surface(color = Color(0xFF10B981), shape = RoundedCornerShape(4.dp)) {
                        Text("100% ADMIN ROUTED", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
                Text("Master Receiving Account: ${adminConfig.masterUpiVpa} (${adminConfig.receivingBankName})", color = Color(0xFF93C5FD), fontSize = 12.sp)
                Text("All customer payments land in Admin HQ. Technician payouts are held in Admin Escrow and released only upon manual admin clearance.", color = Color(0xFFE2E8F0), fontSize = 11.sp)
            }
        }

        // 4 Financial KPI Stat Cards
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(
                title = "Total Received (Admin A/C)",
                value = "₹$totalReceived",
                subtitle = "Collected at HQ",
                color = Color(0xFF10B981),
                modifier = Modifier.weight(1f),
                onClick = { activeSubTab = "history"; statusFilter = "paid" }
            )
            KpiCard(
                title = "Held in Admin Escrow",
                value = "₹${pendingEscrowPayouts.sumOf { it.amount }}",
                subtitle = "${pendingEscrowPayouts.size} Pending Approvals",
                color = Color(0xFFF59E0B),
                modifier = Modifier.weight(1f),
                onClick = { activeSubTab = "payouts" }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(
                title = "Tech Payouts Disbursed",
                value = "₹$techPayments",
                subtitle = "Via Admin Master Bank",
                color = BrandBlue,
                modifier = Modifier.weight(1f),
                onClick = { activeSubTab = "payouts" }
            )
            KpiCard(
                title = if (isEnglish) "Pricing model" else "कीमत का तरीका",
                value = if (isEnglish) "Commission rules" else "कमीशन नियम",
                subtitle = if (isEnglish) "Admin controlled" else "एडमिन द्वारा नियंत्रित",
                color = Color(0xFF8B5CF6),
                modifier = Modifier.weight(1f),
                onClick = { activeSubTab = "settings" }
            )
        }

        // SubTab Selector Row
        ScrollableTabRow(
            selectedTabIndex = when (activeSubTab) {
                "master_account" -> 0
                "payouts" -> 1
                "history" -> 2
                "reports" -> 3
                else -> 4
            },
            containerColor = Color(0xFFF1F5F9),
            contentColor = BrandBlue,
            edgePadding = 0.dp
        ) {
            listOf(
                "master_account" to "Admin Master A/C",
                "payouts" to "Escrow Approvals (${pendingEscrowPayouts.size})",
                "history" to "Transactions",
                "reports" to "Reports",
                "settings" to "Rate Settings"
            ).forEach { (id, title) ->
                Tab(
                    selected = activeSubTab == id,
                    onClick = { activeSubTab = id },
                    text = {
                        Text(
                            title,
                            fontSize = 11.sp,
                            fontWeight = if (activeSubTab == id) FontWeight.Bold else FontWeight.Medium,
                            color = if (activeSubTab == id) BrandBlue else TextSecondary
                        )
                    }
                )
            }
        }

        // SUB-TAB 0: ADMIN MASTER ACCOUNT & GATEWAY
        if (activeSubTab == "master_account") {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (isEnglish) "Admin Receiving Account & Gateway" else "एडमिन बैंक खाता और पेमेंट गेटवे", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                    Text(if (isEnglish) "This screen stores admin reference details only. No payment gateway is connected and no customer collection or bank transfer is processed here." else "यहाँ केवल एडमिन खाते की जानकारी सेव होती है। अभी कोई पेमेंट गेटवे जुड़ा नहीं है और ग्राहक से पैसा लेना या बैंक ट्रांसफर करना संभव नहीं है।", fontSize = 12.sp, color = TextSecondary)

                    Text("Saved bank account: ${adminConfig.receivingBankName.ifBlank { "Not configured" }} • ${adminConfig.bankAccountType.replaceFirstChar { it.uppercase() }} • ${adminConfig.accountNumberMasked.ifBlank { "Not configured" }} • ${adminConfig.accountHolderName.ifBlank { "Holder not loaded" }} • IFSC ${adminConfig.ifscCode.ifBlank { "—" }}", fontSize = 12.sp, color = TextPrimary)
                    OutlinedButton(onClick = onLoadAdminBank, modifier = Modifier.fillMaxWidth()) {
                        Text(if (isEnglish) "Refresh saved bank details" else "सेव बैंक जानकारी दोबारा देखें")
                    }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { bankMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(bankNameInput.ifBlank { if (isEnglish) "Select Bank" else "बैंक चुनें" }, modifier = Modifier.weight(1f))
                            Icon(Icons.Default.ArrowDropDown, contentDescription = if (isEnglish) "Select bank" else "बैंक चुनें")
                        }
                        DropdownMenu(expanded = bankMenuExpanded, onDismissRequest = { bankMenuExpanded = false }) {
                            indianBanks.forEach { bank ->
                                DropdownMenuItem(text = { Text(bank) }, onClick = {
                                    bankNameInput = bank
                                    bankMenuExpanded = false
                                })
                            }
                        }
                    }
                    Text(if (isEnglish) "Account Type" else "खाते का प्रकार", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { bankAccountTypeInput = "savings" }, modifier = Modifier.weight(1f)) { Text(if (isEnglish) { if (bankAccountTypeInput == "savings") "✓ Savings" else "Savings" } else { if (bankAccountTypeInput == "savings") "✓ बचत खाता" else "बचत खाता" }) }
                        OutlinedButton(onClick = { bankAccountTypeInput = "current" }, modifier = Modifier.weight(1f)) { Text(if (isEnglish) { if (bankAccountTypeInput == "current") "✓ Current" else "Current" } else { if (bankAccountTypeInput == "current") "✓ चालू खाता" else "चालू खाता" }) }
                    }
                    OutlinedTextField(value = bankHolderInput, onValueChange = { bankHolderInput = it }, label = { Text(if (isEnglish) "Account holder name" else "खाताधारक का नाम") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = bankAccountInput, onValueChange = { bankAccountInput = it.filter(Char::isDigit).take(18) }, label = { Text(if (isEnglish) "New bank account number" else "नया बैंक खाता नंबर") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(value = bankIfscInput, onValueChange = { bankIfscInput = it.uppercase().take(11) }, label = { Text(if (isEnglish) "IFSC code" else "IFSC कोड") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Text(if (isEnglish) "The server encrypts bank details. Saving bank information does not transfer money or activate payouts." else "सर्वर बैंक जानकारी को सुरक्षित करता है। जानकारी सेव करने से पैसा ट्रांसफर या payout शुरू नहीं होता।", fontSize = 11.sp, color = Color(0xFFB45309))
                    Button(onClick = { onSaveAdminBank(bankNameInput, bankAccountTypeInput, bankHolderInput, bankAccountInput, bankIfscInput); bankAccountInput = "" }, colors = ButtonDefaults.buttonColors(containerColor = DeepBlue), modifier = Modifier.fillMaxWidth()) {
                        Text(if (isEnglish) "Save / Update Admin Bank Account" else "एडमिन बैंक खाता सेव / अपडेट करें", fontWeight = FontWeight.Bold)
                    }
                    if (bankSaveStatus.isNotBlank()) Text(bankSaveStatus, fontSize = 12.sp, color = TextSecondary)
                }
            }
        }

        // SUB-TAB 1: TECHNICIAN PAYOUTS & ESCROW APPROVALS
        if (activeSubTab == "payouts") {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (isEnglish) "Channel Partner Payouts & Escrow" else "चैनल पार्टनर payout और एस्क्रो", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                    Text(if (isEnglish) "Payout processing is disabled. KamXApp has no connected payment provider or verified server-side payout ledger, so this app cannot approve, hold, reverse, or disburse funds." else "अभी payout बंद है। KamXApp में verified server-side payout ledger और payment provider जुड़ने तक पैसा approve, रोकना, वापस करना या भेजना संभव नहीं है।", fontSize = 12.sp, color = Color(0xFFB45309))
                    Surface(
                        color = Color(0xFFFFFBEB),
                        shape = RoundedCornerShape(8.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFDE68A)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "No bank transfer, IMPS payment, escrow hold, or settlement can be performed from this screen. Do not treat displayed legacy payout records as proof of payment.",
                            modifier = Modifier.padding(12.dp),
                            fontSize = 11.sp,
                            color = Color(0xFF92400E)
                        )
                    }
                }
            }
        }

        // SUB-TAB 2: TRANSACTIONS & BOOKING-WISE PAYMENT HISTORY
        if (activeSubTab == "history") {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Booking-Wise Payment History & Escrow Tracking", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)

                    // Filter chips: All, Paid, Pending, Failed
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("all" to "All", "paid" to "Paid", "pending" to "Pending", "failed" to "Failed").forEach { (st, label) ->
                            FilterChip(
                                selected = statusFilter == st,
                                onClick = { statusFilter = st },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }

                    bookings.forEach { b ->
                        val paymentState = b.paymentStatus.lowercase()
                        val isPaid = paymentState == "paid" || paymentState == "captured"
                        val isRefunded = paymentState == "refunded"
                        val stString = if (isPaid || isRefunded) "paid" else "pending"
                        if (statusFilter == "all" || statusFilter == stString) {
                            Surface(
                                color = Color(0xFFF8FAFC),
                                shape = RoundedCornerShape(8.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(b.id, fontWeight = FontWeight.Bold, color = BrandBlue, fontSize = 12.sp)
                                        Surface(
                                            color = when {
                                                isRefunded -> Color(0xFFFEE2E2)
                                                isPaid -> Color(0xFFDCFCE7)
                                                else -> Color(0xFFFEF3C7)
                                            },
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                when {
                                                    isRefunded -> "REFUNDED"
                                                    isPaid -> "PAID (ADMIN ESCROW)"
                                                    else -> "PENDING"
                                                },
                                                color = when {
                                                    isRefunded -> Color(0xFF991B1B)
                                                    isPaid -> Color(0xFF166534)
                                                    else -> Color(0xFF92400E)
                                                },
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(b.serviceTitle, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = TextPrimary)
                                    Text("Customer: ${b.customerName} • Payment status: ${b.paymentStatus}", fontSize = 11.sp, color = TextSecondary)
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(if (isEnglish) "Service amount: ₹${b.totalAmount}" else "सेवा राशि: ₹${b.totalAmount}", fontSize = 11.sp, color = Color(0xFF8B5CF6), fontWeight = FontWeight.SemiBold)
                                        Text("Tech Payout: ₹${b.technicianPayout}", fontSize = 11.sp, color = Color(0xFF10B981), fontWeight = FontWeight.SemiBold)
                                        Text("Total: ₹${b.totalAmount}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    }

                                    if (isPaid && !isRefunded) {
                                        Text("Payment is marked paid in the record. Refund processing is unavailable until a verified payment provider and server-side refund workflow are connected.", fontSize = 10.sp, color = Color(0xFFB45309))
                                    } else if (isRefunded) {
                                        Text("Refund status is recorded as refunded. Verify the provider transaction independently; this screen does not prove a bank credit.", fontSize = 10.sp, color = Color(0xFFB45309), fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // SUB-TAB 3: DAILY & MONTHLY REVENUE REPORTS
        if (activeSubTab == "reports") {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Daily & Monthly Revenue Reports", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(selected = reportMode == "daily", onClick = { reportMode = "daily" }, label = { Text("Daily", fontSize = 10.sp) })
                            FilterChip(selected = reportMode == "monthly", onClick = { reportMode = "monthly" }, label = { Text("Monthly", fontSize = 10.sp) })
                        }
                    }

                    if (reportMode == "daily") {
                        Surface(
                            color = Color(0xFFF8FAFC),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Today (03 Nov 2026)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                                Text("Total Inflow to Admin A/C: ₹${bookings.sumOf { it.totalAmount }} • Realized: ₹$totalReceived", fontSize = 12.sp, color = TextSecondary)
                                Text(if (isEnglish) "Partner payouts: ₹$techPayments" else "पार्टनर भुगतान: ₹$techPayments", fontSize = 12.sp, color = Color(0xFF10B981), fontWeight = FontWeight.Medium)
                            }
                        }
                    } else {
                        Surface(
                            color = Color(0xFFF8FAFC),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("November 2026 (Month-to-Date)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                                Text("Booking value: ₹${bookings.sumOf { it.totalAmount }} • Orders: ${bookings.size}", fontSize = 12.sp, color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }

        // SUB-TAB 4: COMMISSION PERCENTAGE SETTINGS
        if (activeSubTab == "settings") {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (isEnglish) "Commission & convenience fee settings" else "कमीशन और सुविधा शुल्क सेटिंग", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                    Text(
                        if (isEnglish) "Set the platform commission percentages and convenience fee. Changes are saved to the Admin-only Firestore document and confirmed by its live listener."
                        else "प्लेटफ़ॉर्म कमीशन प्रतिशत और सुविधा शुल्क सेट करें। बदलाव केवल Admin वाले Firestore दस्तावेज़ में सेव होंगे और लाइव listener से पुष्टि होगी।",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = elecPct,
                        onValueChange = { elecPct = it.filter(Char::isDigit).take(3) },
                        label = { Text(if (isEnglish) "Electrician commission (%)" else "इलेक्ट्रीशियन कमीशन (%)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = plumbPct,
                        onValueChange = { plumbPct = it.filter(Char::isDigit).take(3) },
                        label = { Text(if (isEnglish) "Plumber commission (%)" else "प्लंबर कमीशन (%)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = fee,
                        onValueChange = { fee = it.filter(Char::isDigit).take(7) },
                        label = { Text(if (isEnglish) "Convenience fee (₹)" else "सुविधा शुल्क (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        (if (isEnglish) "Current GST setting: " else "वर्तमान GST सेटिंग: ") + settings.gstPct + "%",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Button(
                        onClick = {
                            val electrician = elecPct.toIntOrNull()
                            val plumber = plumbPct.toIntOrNull()
                            val convenienceFee = fee.toIntOrNull()
                            if (electrician == null || plumber == null || convenienceFee == null) {
                                // Keep invalid values visible; ViewModel reports validation for numeric bounds.
                            } else {
                                onSave(electrician, plumber, convenienceFee)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = DeepBlue),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isEnglish) "Save commission rules" else "कमीशन नियम सेव करें", fontWeight = FontWeight.Bold)
                    }
                    if (commissionStatus.isNotBlank()) {
                        Text(
                            commissionStatus,
                            fontSize = 12.sp,
                            color = if (commissionStatus.contains("failed", ignoreCase = true) || commissionStatus.contains("not saved", ignoreCase = true)) Color(0xFFDC2626) else TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ReviewsTab(bookings: List<Booking>) {
    val reviews = bookings.filter { it.reviewRating != null && it.reviewComment.isNotBlank() }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Ratings and Customer Reviews (${reviews.size})", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
        }
        if (reviews.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "अभी किसी Booking में सत्यापित Customer Review उपलब्ध नहीं है। यहाँ केवल Firestore से मिले वास्तविक Reviews दिखेंगे।",
                        modifier = Modifier.padding(16.dp),
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
            }
        }
        items(reviews, key = { it.id }) { booking ->
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(booking.customerName, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = TextPrimary)
                        Text("★ ${booking.reviewRating}/5", fontWeight = FontWeight.Bold, color = Color(0xFFD97706), fontSize = 12.sp)
                    }
                    Text("${booking.serviceTitle} • Booking ${booking.id}", fontSize = 11.sp, color = TextSecondary)
                    Text(booking.reviewComment, fontSize = 12.sp, color = TextPrimary)
                    if (booking.reviewTags.isNotEmpty()) {
                        Text(booking.reviewTags.joinToString(" • "), fontSize = 10.sp, color = BrandBlue)
                    }
                    if (booking.reviewAdminReply.isNotBlank()) {
                        Text("KamXApp response: ${booking.reviewAdminReply}", fontSize = 11.sp, color = BrandBlue)
                    }
                }
            }
        }
    }
}

@Composable
fun FirestoreTab(status: String, commissionStatus: String, onSync: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = CardBg),
            shape = RoundedCornerShape(12.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Firebase Firestore Connection & Live Sync", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                Text("Verified listeners currently used by this Android app:", fontSize = 12.sp, color = TextSecondary)

                Text("• /users/{uid} — Admin customer and Channel Partner directory", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = BrandBlue)
                Text("• /bookings/{bookingId} — role-filtered live bookings", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = BrandBlue)
                Text("• /rate_cards/{rateCardId} — Admin live rate cards", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = BrandBlue)
                Text("• /system/commission_rules — Admin live commission settings", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = BrandBlue)
                Text("Note: Channel Partner profiles are currently stored in /users. A separate /technicians collection is not enabled for client reads.", fontSize = 12.sp, color = TextSecondary)
                Text(commissionStatus, fontSize = 12.sp, color = if (commissionStatus.contains("failed", ignoreCase = true) || commissionStatus.contains("not saved", ignoreCase = true)) Color(0xFFDC2626) else TextSecondary)

                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onSync,
                    colors = ButtonDefaults.buttonColors(containerColor = DeepBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Ping Firestore Realtime Listener")
                }

                // The previous screen accepted the sync status but never displayed it,
                // making a working ping look like a dead button.
                if (status.isNotBlank()) {
                    Text(
                        text = status,
                        fontSize = 12.sp,
                        color = if (status.contains("failed", ignoreCase = true)) Color(0xFFDC2626)
                            else if (status.contains("reachable", ignoreCase = true)) Color(0xFF059669)
                            else TextSecondary,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun RatesTab(
    rateCards: List<AdminRateCard>,
    services: List<ServiceItem>,
    actionStatus: String,
    isEnglish: Boolean,
    onApprove: (String) -> Unit,
    onRetire: (String) -> Unit,
    onApplyAdjustment: (String, String) -> Unit,
    onCreate: (AdminRateCardDraft) -> Unit
) {
    var state by remember { mutableStateOf("Madhya Pradesh") }
    var district by remember { mutableStateOf("Indore") }
    var city by remember { mutableStateOf("Indore") }
    var tehsil by remember { mutableStateOf("") }
    var selectedServiceId by remember(services) { mutableStateOf(services.firstOrNull()?.id.orEmpty()) }
    val selectedService = services.firstOrNull { it.id == selectedServiceId }
    var serviceMenuExpanded by remember { mutableStateOf(false) }
    fun defaultUnit(service: ServiceItem?): String {
        if (service == null) return "per_visit"
        val title = service.title.lowercase()
        return when {
            service.id == "elec-fan" || service.id == "elec-fan-install" || service.id == "elec-mcb-install" -> "per_piece"
            service.id == "elec-light-install" -> "per_point"
            service.category == "car_wash" -> "per_job"
            service.category == "transport" -> "per_trip"
            service.category == "bike_taxi" -> "per_km"
            service.category == "driver" -> "per_hour"
            service.category == "tourist_guide" -> "per_day"
            service.category == "contractor" || service.category == "painter" -> "per_sqft"
            service.category == "welder" -> "per_kg"
            service.category == "pest_control" || service.category == "house_cleaning" -> "per_job"
            service.category == "kaamkaaj_partner" -> "per_hour"
            service.category == "mechanic" || service.category == "ac_repair" || service.category == "fridge_repair" || service.category == "technician" -> "per_job"
            service.category == "carpenter" || service.category == "gardener" -> "per_job"
            service.category == "electrician" && (title.contains("switch") || title.contains("light")) -> "per_point"
            service.category == "electrician" || service.category == "plumber" -> "per_visit"
            else -> "per_visit"
        }
    }
    var unit by remember(selectedServiceId) { mutableStateOf(defaultUnit(selectedService)) }
    var unitMenuExpanded by remember { mutableStateOf(false) }
    val unitOptions = listOf("per_visit", "per_point", "per_piece", "per_hour", "per_day", "per_sqft", "per_kg", "per_km", "per_trip", "per_job", "quote")
    var rate by remember { mutableStateOf("") }
    var minimumCharge by remember { mutableStateOf("0") }
    var baseFee by remember { mutableStateOf("0") }
    var materialsIncluded by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    val rateValue = rate.trim().toDoubleOrNull()
    val minChargeValue = minimumCharge.trim().toDoubleOrNull()
    val baseFeeValue = baseFee.trim().toDoubleOrNull()
    val canCreate = selectedService != null && state.isNotBlank() && district.isNotBlank() &&
        city.isNotBlank() && tehsil.isNotBlank() && rateValue != null &&
        rateValue > 0.0 && minChargeValue != null && minChargeValue >= 0.0 &&
        baseFeeValue != null && baseFeeValue >= 0.0
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                if (isEnglish) "Local Service Rate Cards" else "स्थानीय सेवा रेट कार्ड",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = TextPrimary
            )
            Text(
                if (isEnglish) "Only Admin-approved cards affect new customer quotes. Existing booking price snapshots never change." else "केवल एडमिन द्वारा मंजूर रेट से नई बुकिंग का भाव बनेगा। पुरानी बुकिंग का रेट नहीं बदलेगा।",
                fontSize = 11.sp,
                color = TextSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
            if (actionStatus.isNotBlank()) {
                Text(actionStatus, fontSize = 11.sp, color = BrandBlue, modifier = Modifier.padding(top = 8.dp))
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (isEnglish) "Create local rate card" else "नया स्थानीय रेट कार्ड बनाएँ", fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 15.sp)
                    Text(
                        if (isEnglish) "Enter the verified local labour rate. This saves a DRAFT only; customers cannot book until you review and approve it." else "जाँचा हुआ स्थानीय काम का रेट भरें। यह पहले ड्राफ्ट बनेगा; जाँचकर मंजूर करने के बाद ही ग्राहक बुकिंग कर सकेंगे।",
                        fontSize = 11.sp, color = TextSecondary
                    )
                    Box {
                        OutlinedButton(onClick = { serviceMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(selectedService?.let { if (isEnglish) it.title else (it.hindiTitle ?: it.title) } ?: if (isEnglish) "Select service" else "सेवा चुनें")
                        }
                        DropdownMenu(expanded = serviceMenuExpanded, onDismissRequest = { serviceMenuExpanded = false }) {
                            services.forEach { service ->
                                DropdownMenuItem(
                                    text = { Text(if (isEnglish) service.title else (service.hindiTitle ?: service.title)) },
                                    onClick = { selectedServiceId = service.id; serviceMenuExpanded = false }
                                )
                            }
                        }
                    }
                    OutlinedTextField(value = state, onValueChange = { state = it }, label = { Text(if (isEnglish) "State" else "राज्य") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = district, onValueChange = { district = it }, label = { Text(if (isEnglish) "District (e.g. Indore)" else "जिला (जैसे इंदौर)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text(if (isEnglish) "City / locality (e.g. Rau)" else "शहर / क्षेत्र (जैसे राऊ)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = tehsil, onValueChange = { tehsil = it }, label = { Text(if (isEnglish) "Tehsil / Taluka" else "तहसील / तालुका") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Box {
                        OutlinedButton(onClick = { unitMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text((if (isEnglish) "Billing unit: " else "रेट की इकाई: ") + unit.replace('_', ' '))
                        }
                        DropdownMenu(expanded = unitMenuExpanded, onDismissRequest = { unitMenuExpanded = false }) {
                            unitOptions.forEach { option ->
                                DropdownMenuItem(text = { Text(option.replace('_', ' ')) }, onClick = { unit = option; unitMenuExpanded = false })
                            }
                        }
                    }
                    OutlinedTextField(value = rate, onValueChange = { rate = it }, label = { Text(if (isEnglish) "One fixed rate (₹)" else "एक तय रेट (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = minimumCharge, onValueChange = { minimumCharge = it }, label = { Text(if (isEnglish) "Minimum visit / job charge (₹)" else "न्यूनतम विजिट / काम शुल्क (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = baseFee, onValueChange = { baseFee = it }, label = { Text(if (isEnglish) "Base fee (₹)" else "बेस फीस (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = materialsIncluded, onCheckedChange = { materialsIncluded = it })
                        Text(if (isEnglish) "Materials included in this rate" else "इस रेट में सामग्री शामिल है", fontSize = 12.sp, color = TextPrimary)
                    }
                    OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text(if (isEnglish) "Rate source / notes (optional)" else "रेट का स्रोत / नोट (वैकल्पिक)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                    Button(
                        onClick = {
                            val service = selectedService ?: return@Button
                            onCreate(AdminRateCardDraft(
                                state = state, district = district, city = city, tehsil = tehsil,
                                serviceCategory = service.category, serviceId = service.id, unit = unit,
                                rate = rateValue ?: 0.0,
                                minimumCharge = minChargeValue ?: 0.0, baseFee = baseFeeValue ?: 0.0,
                                materialsIncluded = materialsIncluded, notes = notes
                            ))
                        },
                        enabled = canCreate,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = DeepBlue)
                    ) {
                        Text(if (isEnglish) "Save & publish rate" else "रेट सेव करके तुरंत प्रकाशित करें")
                    }
                }
            }
        }
        if (rateCards.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (isEnglish) "No rate cards found" else "अभी कोई रेट कार्ड नहीं है", fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text(
                            if (isEnglish) "Rates entered and saved by Admin are approved and published immediately. The percentage adjustment controls appear on the saved rate card." else "एडमिन द्वारा तय रेट सेव करते ही तुरंत मंजूर और प्रकाशित होगा। सेव रेट कार्ड पर प्रतिशत घटाने-बढ़ाने का विकल्प मिलेगा।",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
        items(rateCards, key = { it.id }) { card ->
            // Re-seed the editor whenever the Firestore listener reports a newly saved adjustment.
            var adjustment by remember(card.id, card.percentageAdjustment) { mutableStateOf(card.percentageAdjustment.toString()) }
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                border = androidx.compose.foundation.BorderStroke(1.dp, BorderColor),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val workName = services.firstOrNull { it.id == card.serviceId }?.let {
                            if (isEnglish) it.title else (it.hindiTitle ?: it.title)
                        } ?: card.serviceId.replace('_', ' ').replaceFirstChar { it.uppercase() }
                        Text(
                            workName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            if (card.approvalStatus == "approved") {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF059669), modifier = Modifier.size(13.dp))
                            }
                            Text(
                                if (card.approvalStatus == "approved") {
                                    if (isEnglish) "PUBLISHED" else "प्रकाशित"
                                } else card.approvalStatus.uppercase(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = when (card.approvalStatus) {
                                    "approved" -> Color(0xFF059669)
                                    "retired" -> TextSecondary
                                    else -> Color(0xFFB45309)
                                }
                            )
                        }
                    }
                    val locality = listOf(card.tehsil, card.city, card.district, card.state)
                        .filter { it.isNotBlank() }.distinct().joinToString(", ")
                    Text(locality, fontSize = 11.sp, color = TextSecondary)
                    val appliedPercent = card.percentageAdjustment.coerceIn(-100.0, 500.0)
                    val effectiveRate = card.rate * (1.0 + appliedPercent / 100.0)
                    if (card.rate > 0.0) {
                        Text(
                            (if (isEnglish) "Base rate: " else "मूल रेट: ") + "₹" + String.format(java.util.Locale.US, "%.2f", card.rate) + " / ${card.unit}",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                        Text(
                            (if (isEnglish) "Current applied rate: " else "अभी लागू रेट: ") + "₹" + String.format(java.util.Locale.US, "%.2f", effectiveRate) + " / ${card.unit}",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = BrandBlue
                        )
                        val changeAmount = effectiveRate - card.rate
                        Text(
                            (if (isEnglish) "Saved adjustment: " else "सेव किया बदलाव: ") +
                                (if (appliedPercent > 0) "+" else "") + String.format(java.util.Locale.US, "%.1f", appliedPercent) + "% (" +
                                (if (changeAmount > 0) "+" else "") + "₹" + String.format(java.util.Locale.US, "%.2f", changeAmount) + ")",
                            fontSize = 11.sp,
                            color = if (appliedPercent < 0) Color(0xFFDC2626) else if (appliedPercent > 0) Color(0xFF059669) else TextSecondary
                        )
                    } else {
                        Text("पुराना रेट रेंज है — Edit करके एक तय रेट भरें", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = BrandBlue)
                    }
                    Text(
                        if (isEnglish) "Minimum charge ₹${card.minimumCharge.toInt()} • Base fee ₹${card.baseFee.toInt()}" else "न्यूनतम शुल्क ₹${card.minimumCharge.toInt()} • बेस फीस ₹${card.baseFee.toInt()}",
                        fontSize = 10.sp,
                        color = TextSecondary
                    )
                    Text(
                        if (card.materialsIncluded) {
                            if (isEnglish) "Materials included" else "सामग्री शामिल"
                        } else {
                            if (isEnglish) "Materials are customer's responsibility" else "सामग्री ग्राहक की जिम्मेदारी होगी"
                        },
                        fontSize = 11.sp,
                        color = TextPrimary
                    )
                    if (card.sourceName.isNotBlank()) Text("Source: ${card.sourceName}", fontSize = 10.sp, color = TextSecondary)
                    if (card.notes.isNotBlank()) Text(card.notes, fontSize = 10.sp, color = TextSecondary)
                    if (card.approvalStatus != "retired") {
                        Text(
                            if (isEnglish) "Change the rate easily:" else "रेट आसानी से बदलें:",
                            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary
                        )
                        OutlinedTextField(
                            value = adjustment,
                            onValueChange = { raw -> adjustment = raw.filter { it.isDigit() || it == '.' }.take(6) },
                            label = { Text(if (isEnglish) "Enter percentage (e.g. 10)" else "कितने प्रतिशत? (जैसे 10)") },
                            suffix = { Text("%") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        val changeAmount = adjustment.toDoubleOrNull()
                        val validDecrease = changeAmount != null && changeAmount.isFinite() && changeAmount in 0.0..100.0
                        val validIncrease = changeAmount != null && changeAmount.isFinite() && changeAmount in 0.0..500.0
                        if (card.rate > 0.0 && changeAmount != null) {
                            val decreasePreview = card.rate * (1.0 - changeAmount.coerceIn(0.0, 100.0) / 100.0)
                            val increasePreview = card.rate * (1.0 + changeAmount.coerceIn(0.0, 500.0) / 100.0)
                            Text(
                                (if (isEnglish) "After decrease: " else "घटाने पर: ") + "₹" + String.format(java.util.Locale.US, "%.2f", decreasePreview) +
                                    "   |   " + (if (isEnglish) "After increase: " else "बढ़ाने पर: ") + "₹" + String.format(java.util.Locale.US, "%.2f", increasePreview),
                                fontSize = 11.sp, color = BrandBlue
                            )
                        } else if (card.rate <= 0.0) {
                            Text(
                                if (isEnglish) "Edit and save one fixed rate first." else "पहले Edit में एक तय रेट सेव करें।",
                                fontSize = 10.sp, color = Color(0xFFB45309)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onApplyAdjustment(card.id, "-${adjustment}") },
                                enabled = card.rate > 0.0 && validDecrease,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDC2626))
                            ) {
                                Text(if (isEnglish) "Decrease rate (%)" else "रेट % घटाएँ")
                            }
                            Button(
                                onClick = { onApplyAdjustment(card.id, adjustment) },
                                enabled = card.rate > 0.0 && validIncrease,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669))
                            ) {
                                Text(if (isEnglish) "Increase rate (%)" else "रेट % बढ़ाएँ")
                            }
                        }
                    }
                    if (card.approvalStatus == "draft") {
                        Button(
                            onClick = { onApprove(card.id) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = DeepBlue)
                        ) {
                            Text(if (isEnglish) "Approve and publish rate" else "रेट मंजूर करके प्रकाशित करें")
                        }
                    } else if (card.approvalStatus == "approved") {
                        OutlinedButton(
                            onClick = { onRetire(card.id) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isEnglish) "Retire rate card" else "रेट कार्ड बंद करें")
                        }
                    }
                }
            }
        }
    }
}
