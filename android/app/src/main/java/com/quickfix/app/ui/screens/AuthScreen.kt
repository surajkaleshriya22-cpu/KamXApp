package com.kamxapp.app.ui.screens

import android.app.Activity
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.kamxapp.app.data.model.AuthState
import com.kamxapp.app.data.model.User
import com.kamxapp.app.data.model.UserRole
import com.kamxapp.app.viewmodel.AuthViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
    navController: NavController,
    authViewModel: AuthViewModel,
    initialRole: UserRole = UserRole.CUSTOMER
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val authState by authViewModel.authState.collectAsState()
    val isEnglish = LocalQuickFixLanguage.current.value == "en"

    var selectedRole by remember { mutableStateOf(initialRole) }
    var isSignUp by remember { mutableStateOf(false) }

    // Customer / Common Fields
    var phone by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var rememberMe by remember { mutableStateOf(true) }

    // Partner specific
    val selectedTrades = remember { mutableStateListOf("electrician") }
    var experienceYears by remember { mutableStateOf("7") }
    var qualificationType by remember { mutableStateOf("Experience-based practical assessment") }
    var qualificationRegNumber by remember { mutableStateOf("") }
    var qualificationInstitute by remember { mutableStateOf("") }
    
    

    // OTP
    var otpCode by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = com.kamxapp.app.R.drawable.kamxapp_brand_mark),
                            contentDescription = "KamXApp logo",
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text("KamXApp", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1E3A8A))
                            Text(if (isEnglish) "Secure sign-in and account setup" else "सुरक्षित लॉगिन और खाता सेटअप", fontSize = 10.sp, color = Color.Gray)
                        }
                    }
                },
                actions = { QuickFixLanguageSelector() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFFF8FAFC))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Role Switcher Tabs
            if (authState !is AuthState.OtpSent) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    shadowElevation = 1.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TabRoleButton(
                            title = if (isEnglish) "Customer" else "ग्राहक",
                            isSelected = selectedRole == UserRole.CUSTOMER,
                            onClick = { selectedRole = UserRole.CUSTOMER },
                            modifier = Modifier.weight(1f)
                        )
                        TabRoleButton(
                            title = if (isEnglish) "Partner" else "पार्टनर",
                            isSelected = selectedRole == UserRole.CHANNEL_PARTNER,
                            onClick = { selectedRole = UserRole.CHANNEL_PARTNER },
                            modifier = Modifier.weight(1f)
                        )
                        TabRoleButton(
                            title = if (isEnglish) "Admin" else "एडमिन",
                            isSelected = selectedRole == UserRole.ADMIN,
                            onClick = { selectedRole = UserRole.ADMIN },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Status feedback / Error
            when (val state = authState) {
                is AuthState.Loading -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Color(0xFF2563EB))
                }
                is AuthState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFFFEF2F2),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF87171))
                    ) {
                        Text(
                            text = state.message,
                            color = Color(0xFFDC2626),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                is AuthState.Authenticated -> {
                    LaunchedEffect(state.user) {
                        when (state.user.role) {
                            UserRole.CUSTOMER -> navController.navigate("customer_home")
                            UserRole.CHANNEL_PARTNER, UserRole.TECHNICIAN -> navController.navigate("technician_portal")
                            UserRole.ADMIN -> navController.navigate("admin_dashboard")
                        }
                    }
                }
                else -> {}
            }

            // Auth Input Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (authState is AuthState.OtpSent) {
                        // OTP VERIFICATION VIEW
                        Text(
                            text = "Enter Firebase SMS OTP",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color(0xFF1E293B)
                        )
                        Text(
                            text = "Enter the SMS code sent by Firebase. No demo or fixed OTP is accepted.",
                            fontSize = 11.sp,
                            color = Color(0xFF2563EB)
                        )

                        OutlinedTextField(
                            value = otpCode,
                            onValueChange = { value -> otpCode = value.filter { it.isDigit() }.take(6) },
                            label = { Text(if (isEnglish) "Verification OTP" else "ओटीपी सत्यापन") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            enabled = otpCode.length == 6,
                            onClick = {
                                val pendingUser = User(
                                    phoneNumber = "+91 $phone",
                                    displayName = displayName,
                                    email = email,
                                    role = selectedRole,
                                    isPartnerRegistration = selectedRole == UserRole.CHANNEL_PARTNER && isSignUp,
                                    address = address,
                                    city = city,
                                    trades = if (selectedRole == UserRole.CHANNEL_PARTNER) selectedTrades.toList() else emptyList(),
                                    experienceYears = experienceYears.toIntOrNull() ?: 5,
                                    qualificationType = if (selectedRole == UserRole.CHANNEL_PARTNER) qualificationType else "",
                                    qualificationRegNumber = if (selectedRole == UserRole.CHANNEL_PARTNER) qualificationRegNumber.trim() else "",
                                    qualificationInstitute = if (selectedRole == UserRole.CHANNEL_PARTNER) qualificationInstitute.trim() else "",
                                )
                                authViewModel.verifyOtp(otpCode, pendingUser) { verifiedUser ->
                                    when (verifiedUser.role) {
                                        UserRole.CUSTOMER -> navController.navigate("customer_home")
                                        UserRole.CHANNEL_PARTNER, UserRole.TECHNICIAN -> navController.navigate("technician_portal")
                                        UserRole.ADMIN -> navController.navigate("admin_dashboard")
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isEnglish) "Verify OTP & Login" else "ओटीपी जाँचें और लॉगिन करें", fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            enabled = activity != null && phone.filter { it.isDigit() }.length == 10,
                            onClick = {
                                otpCode = ""
                                val pendingUser = User(
                                    phoneNumber = "+91 $phone",
                                    displayName = displayName,
                                    email = email,
                                    role = selectedRole,
                                    isPartnerRegistration = selectedRole == UserRole.CHANNEL_PARTNER && isSignUp,
                                    address = address,
                                    city = city,
                                    trades = if (selectedRole == UserRole.CHANNEL_PARTNER) selectedTrades.toList() else emptyList(),
                                    experienceYears = experienceYears.toIntOrNull() ?: 5,
                                    qualificationType = if (selectedRole == UserRole.CHANNEL_PARTNER) qualificationType else "",
                                    qualificationRegNumber = if (selectedRole == UserRole.CHANNEL_PARTNER) qualificationRegNumber.trim() else "",
                                    qualificationInstitute = if (selectedRole == UserRole.CHANNEL_PARTNER) qualificationInstitute.trim() else "",
                                )
                                activity?.let { act ->
                                    authViewModel.sendOtp("+91 $phone", act, pendingUser)
                                }
                            },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text(if (isEnglish) "Resend OTP" else "ओटीपी दोबारा भेजें", color = Color(0xFF2563EB), fontWeight = FontWeight.SemiBold)
                        }

                    } else if (selectedRole == UserRole.ADMIN) {
                        // Admin access is based only on an existing Firebase session
                        // carrying an Admin SDK-issued custom claim. No client passcode is accepted.
                        Text(if (isEnglish) "Admin Secure Login" else "एडमिन सुरक्षित लॉगिन", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            "Admin access requires an already authenticated, authorized Firebase account with the server-issued admin permission. A passcode or phone number entered here cannot grant admin access.",
                            fontSize = 12.sp,
                            color = Color(0xFF64748B)
                        )
                        Button(
                            onClick = { authViewModel.verifyAdminPasscode("", "") { adminUser ->
                                navController.navigate("admin_dashboard") {
                                    popUpTo("auth") { inclusive = true }
                                }
                            } },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E3A8A)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isEnglish) "Check Existing Admin Session" else "मौजूदा एडमिन सत्र जाँचें", fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "If you are not already signed in, sign in through the authorized Firebase account first. Admin permission must be assigned securely by the project administrator.",
                            fontSize = 11.sp,
                            color = Color(0xFF92400E)
                        )
                    } else {
                        // CUSTOMER & PARTNER FORM
                        Text(
                            text = if (selectedRole == UserRole.CUSTOMER) {
                                if (isSignUp) "Customer Registration" else "Customer Sign In"
                            } else {
                                if (isSignUp) "Channel Partner Registration" else "Channel Partner Login"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )

                        if (isSignUp && selectedRole == UserRole.CHANNEL_PARTNER) {
                            Text(
                                "Customer और Partner के लिए एक ही मोबाइल नंबर इस्तेमाल कर सकते हैं। आपका Customer अकाउंट बना रहेगा; Partner आवेदन अलग से जाँचा जाएगा।",
                                fontSize = 11.sp,
                                color = Color(0xFF047857)
                            )
                        }

                        if (isSignUp) {
                            OutlinedTextField(
                                value = displayName,
                                onValueChange = { displayName = it },
                                label = { Text(if (isEnglish) "Full Name" else "पूरा नाम") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                label = { Text(if (isEnglish) "Email Address" else "ईमेल पता") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = address,
                                onValueChange = { address = it },
                                label = { Text(if (isEnglish) "Service Address" else "सेवा का पता") },
                                modifier = Modifier.fillMaxWidth()
                            )

                            Text(if (isEnglish) "Operating City (choose city):" else "काम का शहर चुनें:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                val availableCities = listOf("Indore", "Bhopal", "Dewas", "Ujjain", "Bengaluru", "Mumbai", "Delhi-NCR")
                                availableCities.forEach { cityName ->
                                    FilterChip(
                                        selected = city == cityName,
                                        onClick = { city = cityName },
                                        label = { Text(cityName, fontSize = 11.sp) }
                                    )
                                }
                            }

                            if (selectedRole == UserRole.CHANNEL_PARTNER) {
                                Text(if (isEnglish) "No reserve or security deposit is required or collected during registration. Trade verification is reviewed separately before partner activation." else "पंजीकरण के समय कोई रिज़र्व या सिक्योरिटी डिपॉज़िट नहीं देना है। पार्टनर सक्रिय होने से पहले ट्रेड वेरिफिकेशन अलग से जाँचा जाएगा।", fontSize = 11.sp, color = Color(0xFF92400E))
                                Text(if (isEnglish) "Select Channel Partner services (you can choose more than one):" else "चैनल पार्टनर की सेवाएँ चुनें (एक से अधिक चुन सकते हैं):", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                val partnerTrades = listOf(
                                    "electrician" to "इलेक्ट्रीशियन (बिजली मिस्त्री)",
                                    "plumber" to "प्लंबर (नलसाज़)",
                                    "technician" to "एसी / फ्रिज मैकेनिक",
                                    "welder" to "वेल्डर / फैब्रिकेटर",
                                    "mechanic" to "मैकेनिक (वाहन मिस्त्री)",
                                    "driver" to "ड्राइवर",
                                    "tourist_guide" to "पर्यटक गाइड",
                                    "contractor" to "ठेकेदार",
                                    "bike_taxi" to "KamXApp बाइक टैक्सी कैप्टन",
                                    "kaamkaaj_partner" to "कामकाज पार्टनर (सभी घरेलू काम)",
                                    "carpenter" to "बढ़ई",
                                    "painter" to "पेंटर (रंगाई-पुताई)",
                                    "gardener" to "माली",
                                    "pest_control" to "कीट नियंत्रण सेवा",
                                    "house_shifting" to "घर शिफ्टिंग सेवा",
                                    "car_wash" to "कार / बाइक वॉश पार्टनर",
                                    "transport" to "ट्रांसपोर्ट / सामान डिलीवरी पार्टनर"

                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    partnerTrades.chunked(2).forEach { rowTrades ->
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            rowTrades.forEach { (tradeId, tradeLabel) ->
                                                FilterChip(
                                                    selected = tradeId in selectedTrades,
                                                    onClick = {
                                                        if (tradeId in selectedTrades) selectedTrades.remove(tradeId)
                                                        else selectedTrades.add(tradeId)
                                                    },
                                                    label = { Text(tradeLabel, fontSize = 11.sp) }
                                                )
                                            }
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = experienceYears,
                                    onValueChange = { experienceYears = it.filter { ch -> ch.isDigit() }.take(2) },
                                    label = { Text(if (isEnglish) "Work Experience (years)" else "काम का अनुभव (वर्ष)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(if (isEnglish) "Trade Qualification Type" else "ट्रेड योग्यता का प्रकार", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                val qualificationOptions = listOf(
                                    "Experience-based practical assessment",
                                    "ITI Trade Certificate",
                                    "Skill India / NSDC Certified",
                                    "State Wireman/Plumber License",
                                    "Govt Polytechnic Diploma"
                                )
                                qualificationOptions.forEach { option ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(
                                            selected = qualificationType == option,
                                            onClick = { qualificationType = option }
                                        )
                                        Text(
                                            if (isEnglish) option else when (option) {
                                                "Experience-based practical assessment" -> "अनुभव आधारित व्यावहारिक जाँच"
                                                "ITI Trade Certificate" -> "ITI ट्रेड प्रमाणपत्र"
                                                "Skill India / NSDC Certified" -> "स्किल इंडिया / NSDC प्रमाणित"
                                                "State Wireman/Plumber License" -> "राज्य वायरमैन / प्लंबर लाइसेंस"
                                                else -> "सरकारी पॉलिटेक्निक डिप्लोमा"
                                            },
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = qualificationRegNumber,
                                    onValueChange = { qualificationRegNumber = it.take(80) },
                                    label = { Text(if (isEnglish) "Certificate / Registration Number (optional)" else "प्रमाणपत्र / पंजीकरण संख्या (वैकल्पिक)") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = qualificationInstitute,
                                    onValueChange = { qualificationInstitute = it.take(160) },
                                    label = { Text(if (isEnglish) "Institute / Training Centre (optional)" else "संस्थान / प्रशिक्षण केंद्र (वैकल्पिक)") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (selectedTrades.isEmpty()) {
                                    Text(if (isEnglish) "Select at least one service." else "कम से कम एक सेवा चुनें।", color = Color(0xFFDC2626), fontSize = 11.sp)
                                }
                                Text(
                                    if (isEnglish) "Trade qualification details are sent for Admin review. Aadhaar/PAN, KYC documents, UPI ID and any security deposit are not collected here. KYC review is separate and required before job acceptance." else "ट्रेड योग्यता की जानकारी एडमिन जाँच के लिए भेजी जाएगी। यहाँ Aadhaar/PAN, KYC दस्तावेज़, UPI ID या सिक्योरिटी डिपॉज़िट नहीं लिया जाता। काम स्वीकार करने से पहले KYC जाँच अलग से जरूरी है।",
                                    fontSize = 11.sp,
                                    color = Color(0xFF92400E)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = phone,
                            onValueChange = { value -> phone = value.filter { it.isDigit() }.take(10) },
                            label = { Text(if (isEnglish) "Mobile Number for OTP (+91)" else "ओटीपी के लिए मोबाइल नंबर (+91)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(checked = rememberMe, onCheckedChange = { rememberMe = it })
                            Text(if (isEnglish) "Keep me signed in" else "मुझे लॉगिन रखें", fontSize = 12.sp, color = Color.Gray)
                        }

                        Button(
                            enabled = phone.filter { it.isDigit() }.length == 10 &&
                                (!isSignUp || selectedRole == UserRole.ADMIN || city.isNotBlank()) &&
                                (!isSignUp || (displayName.trim().length >= 2 &&
                                    email.contains("@") &&
                                    (selectedRole != UserRole.CHANNEL_PARTNER || selectedTrades.isNotEmpty()))),
                            onClick = {
                                activity?.let { act ->
                                    val pendingUser = User(
                                        phoneNumber = "+91 $phone",
                                        displayName = displayName,
                                        email = email,
                                        role = selectedRole,
                                        address = address,
                                        city = city,
                                        trades = if (selectedRole == UserRole.CHANNEL_PARTNER) selectedTrades.toList() else emptyList(),
                                        experienceYears = experienceYears.toIntOrNull() ?: 5,
                                    qualificationType = if (selectedRole == UserRole.CHANNEL_PARTNER) qualificationType else "",
                                    qualificationRegNumber = if (selectedRole == UserRole.CHANNEL_PARTNER) qualificationRegNumber.trim() else "",
                                    qualificationInstitute = if (selectedRole == UserRole.CHANNEL_PARTNER) qualificationInstitute.trim() else "",
                                    )
                                    authViewModel.sendOtp("+91 $phone", act, pendingUser)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (isEnglish) "Send Mobile OTP" else "मोबाइल पर ओटीपी भेजें", fontWeight = FontWeight.Bold)
                        }

                        TextButton(
                            onClick = { isSignUp = !isSignUp },
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text(
                                if (isSignUp) "Already have an account? Sign In" else "New to KamXApp? Register Here",
                                fontSize = 12.sp,
                                color = Color(0xFF2563EB)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TabRoleButton(
    title: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() },
        color = if (isSelected) Color(0xFF2563EB) else Color.Transparent
    ) {
        Box(
            modifier = Modifier.padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) Color.White else Color(0xFF64748B)
            )
        }
    }
}
