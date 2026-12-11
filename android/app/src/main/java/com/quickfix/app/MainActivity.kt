package com.kamxapp.app

import android.os.Bundle
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.kamxapp.app.data.model.AuthState
import com.kamxapp.app.ui.screens.*
import com.kamxapp.app.viewmodel.AuthViewModel
import com.kamxapp.app.viewmodel.QuickFixViewModel
import com.razorpay.PaymentData
import com.razorpay.PaymentResultWithDataListener
import com.kamxapp.app.ui.screens.PartnerRechargePaymentResult
import com.kamxapp.app.ui.screens.LocalQuickFixLanguage

class MainActivity : ComponentActivity(), PaymentResultWithDataListener {
    private var notificationBookingId by mutableStateOf<String?>(null)

    private fun readBookingNotification(source: android.content.Intent?) {
        val id = source?.takeIf { it.action == "com.kamxapp.app.OPEN_JOB_FEED" }
            ?.getStringExtra("bookingId")
            ?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,150}")) }
        if (id != null) notificationBookingId = id
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readBookingNotification(intent)
    }
    override fun onPaymentSuccess(razorpayPaymentID: String?, paymentData: PaymentData?) {
        val paymentId = razorpayPaymentID ?: paymentData?.paymentId
        val orderId = paymentData?.orderId
        val signature = paymentData?.signature
        if (CustomerBookingPaymentResult.hasPending()) {
            if (!paymentId.isNullOrBlank() && !orderId.isNullOrBlank() && !signature.isNullOrBlank()) {
                CustomerBookingPaymentResult.success(paymentId, orderId, signature)
            } else {
                CustomerBookingPaymentResult.failure("Razorpay payment response incomplete; booking remains unpaid.")
            }
        } else if (!paymentId.isNullOrBlank() && !orderId.isNullOrBlank() && !signature.isNullOrBlank()) {
            PartnerRechargePaymentResult.success(paymentId, orderId, signature)
        } else {
            PartnerRechargePaymentResult.failure("Razorpay payment response incomplete; subscription not activated.")
        }
    }

    override fun onPaymentError(code: Int, response: String?, paymentData: PaymentData?) {
        val message = response ?: "Payment cancelled or failed (code $code)."
        if (CustomerBookingPaymentResult.hasPending()) {
            CustomerBookingPaymentResult.failure(message)
        } else {
            PartnerRechargePaymentResult.failure(message)
        }
    }

    private val quickFixViewModel: QuickFixViewModel by viewModels()
    private val authViewModel: AuthViewModel by viewModels()

    private fun loadSavedLanguage(): String {
        val current = getSharedPreferences("kamxapp_preferences", MODE_PRIVATE)
        val legacy = getSharedPreferences("quickfix_preferences", MODE_PRIVATE)
        val saved = current.getString("app_language", null)
        if (saved != null) return saved
        val migrated = legacy.getString("app_language", "hi") ?: "hi"
        current.edit().putString("app_language", migrated).apply()
        legacy.edit().remove("app_language").apply()
        return migrated
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readBookingNotification(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "kamxapp_job_alerts",
                "KamXApp service requests",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for new nearby customer service requests"
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        setContent {
            val languageState = remember { mutableStateOf(loadSavedLanguage()) }
            CompositionLocalProvider(LocalQuickFixLanguage provides languageState) {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    QuickFixNavHost(
                        quickFixViewModel = quickFixViewModel,
                        authViewModel = authViewModel,
                        notificationBookingId = notificationBookingId,
                        onNotificationBookingHandled = { notificationBookingId = null }
                    )
                }
            }
            }
        }
    }
}

@Composable
fun QuickFixNavHost(
    quickFixViewModel: QuickFixViewModel,
    authViewModel: AuthViewModel,
    notificationBookingId: String? = null,
    onNotificationBookingHandled: () -> Unit = {}
) {
    val navController = rememberNavController()
    val authState by authViewModel.authState.collectAsState()

    // Session restoration is asynchronous. Redirect after Firebase profile loading finishes;
    // otherwise the initial customer browsing route can remain visible for a signed-in partner.
    LaunchedEffect(authState, notificationBookingId) {
        val authenticated = authState as? AuthState.Authenticated ?: return@LaunchedEffect
        val destination = when (authenticated.user.role) {
            com.kamxapp.app.data.model.UserRole.CUSTOMER -> "customer_home"
            com.kamxapp.app.data.model.UserRole.CHANNEL_PARTNER,
            com.kamxapp.app.data.model.UserRole.TECHNICIAN -> "technician_portal"
            com.kamxapp.app.data.model.UserRole.ADMIN -> "admin_dashboard"
        }
        if (authenticated.user.role == com.kamxapp.app.data.model.UserRole.CHANNEL_PARTNER || authenticated.user.role == com.kamxapp.app.data.model.UserRole.TECHNICIAN) {
            val bookingId = notificationBookingId
            if (!bookingId.isNullOrBlank()) {
                navController.navigate("technician_portal?bookingId=$bookingId") {
                    popUpTo(navController.graph.startDestinationId) { inclusive = true }
                    launchSingleTop = true
                }
                onNotificationBookingHandled()
                return@LaunchedEffect
            }
        }
        val currentRoute = navController.currentDestination?.route
        val isPartnerRole = authenticated.user.role == com.kamxapp.app.data.model.UserRole.CHANNEL_PARTNER || authenticated.user.role == com.kamxapp.app.data.model.UserRole.TECHNICIAN
        val alreadyOnPartnerPortal = isPartnerRole && currentRoute?.startsWith("technician_portal") == true
        if (currentRoute != destination && !alreadyOnPartnerPortal) {
            navController.navigate(destination) {
                popUpTo(navController.graph.startDestinationId) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    // Remember logged in users: if authenticated, start at appropriate screen, otherwise auth_screen
    val startDest = when (val state = authState) {
        is AuthState.Authenticated -> when (state.user.role) {
            com.kamxapp.app.data.model.UserRole.CUSTOMER -> "customer_home"
            com.kamxapp.app.data.model.UserRole.CHANNEL_PARTNER,
            com.kamxapp.app.data.model.UserRole.TECHNICIAN -> "technician_portal"
            com.kamxapp.app.data.model.UserRole.ADMIN -> "admin_dashboard"
        }
        else -> "customer_home" // Allows browsing services with auth gate for booking
    }

    NavHost(navController = navController, startDestination = startDest) {
        composable("customer_home") {
            CustomerHomeScreen(
                navController = navController,
                viewModel = quickFixViewModel,
                customerId = (authState as? AuthState.Authenticated)?.user
                    ?.takeIf { it.role == com.kamxapp.app.data.model.UserRole.CUSTOMER }
                    ?.quickFixId.orEmpty()
            )
        }
        composable("auth_screen") {
            AuthScreen(navController = navController, authViewModel = authViewModel)
        }
        composable("profile_screen") {
            val user = (authState as? AuthState.Authenticated)?.user
            if (user != null) {
                ProfileScreen(navController = navController, authViewModel = authViewModel, user = user)
            } else {
                AuthScreen(navController = navController, authViewModel = authViewModel)
            }
        }
        composable("service_booking/{serviceId}") { backStackEntry ->
            val serviceId = backStackEntry.arguments?.getString("serviceId") ?: ""
            // Authenticate before booking check
            if (authState !is AuthState.Authenticated) {
                AuthScreen(navController = navController, authViewModel = authViewModel)
            } else {
                ServiceBookingScreen(serviceId = serviceId, navController = navController, viewModel = quickFixViewModel)
            }
        }
        composable("live_tracking/{bookingId}") { backStackEntry ->
            val bookingId = backStackEntry.arguments?.getString("bookingId") ?: ""
            LiveTrackingScreen(bookingId = bookingId, navController = navController, viewModel = quickFixViewModel)
        }
        composable(
            route = "technician_portal?bookingId={bookingId}",
            arguments = listOf(androidx.navigation.navArgument("bookingId") {
                type = androidx.navigation.NavType.StringType
                nullable = true
                defaultValue = null
            })
        ) { entry ->
            TechnicianScreen(
                navController = navController,
                viewModel = quickFixViewModel,
                authViewModel = authViewModel,
                initialBookingId = entry.arguments?.getString("bookingId")
            )
        }
        composable("admin_login") {
            AdminLoginScreen(navController = navController, authViewModel = authViewModel)
        }
        composable("admin_dashboard") {
            val user = (authState as? AuthState.Authenticated)?.user
            val isWhitelisted = user?.email?.trim()?.lowercase() in listOf("surajkaleshriya22@gmail.com")
            if (user?.role == com.kamxapp.app.data.model.UserRole.ADMIN && isWhitelisted) {
                AdminDashboardScreen(navController = navController, viewModel = quickFixViewModel, authViewModel = authViewModel)
            } else {
                AdminLoginScreen(navController = navController, authViewModel = authViewModel)
            }
        }
    }
}
