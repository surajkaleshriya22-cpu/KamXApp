package com.kamxapp.app.viewmodel

import com.kamxapp.app.network.ApiConfig

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.kamxapp.app.data.model.AdminMasterPaymentConfig
import com.kamxapp.app.data.model.Booking
import com.kamxapp.app.data.model.BookingLineItem
import com.kamxapp.app.data.model.CommissionSettings
import com.kamxapp.app.data.model.PayoutRecord
import com.kamxapp.app.data.model.ServiceItem
import com.kamxapp.app.data.model.User
import com.kamxapp.app.data.model.UserRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await

private fun bookingFieldText(value: Any?): String = when (value) {
    is com.google.firebase.Timestamp -> java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(value.toDate())
    is java.util.Date -> java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(value)
    is String -> value
    else -> ""
}

data class AdminRateCard(
    val id: String,
    val state: String,
    val district: String,
    val city: String,
    val tehsil: String,
    val serviceCategory: String,
    val serviceId: String,
    val unit: String,
    val rate: Double,
    val minimumRate: Double,
    val maximumRate: Double,
    val minimumCharge: Double,
    val baseFee: Double,
    val percentageAdjustment: Double,
    val materialsIncluded: Boolean,
    val approvalStatus: String,
    val effectiveFrom: String,
    val sourceName: String,
    val sourceUrl: String,
    val sourceCheckedAt: String,
    val approvedBy: String,
    val approvedAt: String,
    val notes: String,
    val effectiveTo: String = ""
)

data class AdminRateCardDraft(
    val state: String,
    val district: String,
    val city: String,
    val tehsil: String,
    val serviceCategory: String,
    val serviceId: String,
    val unit: String,
    val rate: Double,
    val minimumCharge: Double,
    val baseFee: Double,
    val materialsIncluded: Boolean,
    val notes: String
)

data class CustomerAvailablePartner(
    val id: String,
    val name: String,
    val city: String,
    val categories: List<String>,
    val rating: Double? = null,
    val completedJobs: Int = 0,
    val dispatchRadiusKm: Int = 5
)

data class CustomerBookingQuote(
    val quoteAvailable: Boolean,
    val pricingStatus: String,
    val serviceTitle: String,
    val billingUnit: String,
    val quantity: Double,
    val minimum: Double = 0.0,
    val maximum: Double = 0.0,
    val materialsIncluded: Boolean = false,
    val rateSourceName: String = "",
    val appliedAdjustmentPercent: Double = 0.0
)


data class PartnerLiveLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double? = null,
    val updatedAt: String = "",
    val ageSeconds: Int = 0
)

data class PartnerJobLineItem(
    val serviceTitle: String,
    val quantity: Double,
    val billingUnit: String,
    val unitRateMinimum: Double = 0.0,
    val unitRateMaximum: Double = 0.0,
    val lineTotalMinimum: Double,
    val lineTotalMaximum: Double,
    val appliedAdjustmentPercent: Double = 0.0
)

data class PartnerJob(
    val id: String,
    val serviceTitle: String,
    val category: String,
    val customerName: String,
    val price: Int,
    val totalAmount: Int,
    val status: String = "requested",
    val lineItems: List<PartnerJobLineItem> = emptyList(),
    val customerPhone: String = "",
    val customerAddress: String = "",
    val city: String = "",
    val pincode: String = "",
    val state: String = "",
    val district: String = "",
    val tehsil: String = "",
    val scheduledDate: String = "",
    val scheduledTimeSlot: String = "",
    val paymentMethod: String = "",
    val paymentStatus: String = "pending",
    val pricingStatus: String = "",
    val notes: String = "",
    val quoteMinimum: Double = 0.0,
    val quoteMaximum: Double = 0.0,
    val acceptedAt: String = "",
    val serviceDeadline: String = ""
)

data class AdminMetrics(
    val totalCustomers: Int = 0,
    val totalElectricians: Int = 0,
    val totalPlumbers: Int = 0,
    val totalBookings: Int = 0,
    val totalRevenueGmv: Int = 0,
    val totalCommission: Int = 0,
    val totalDisbursed: Int = 0
)

class QuickFixViewModel : ViewModel() {

    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()

    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private var bookingsListener: ListenerRegistration? = null
    private var usersListener: ListenerRegistration? = null
    private var rateCardsListener: ListenerRegistration? = null
    private var publishedRateCardsListener: ListenerRegistration? = null
    private var commissionRulesListener: ListenerRegistration? = null

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        observeSignedInAccount(firebaseAuth)
    }

    private fun observeSignedInAccount(firebaseAuth: FirebaseAuth) {
        bookingsListener?.remove()
        usersListener?.remove()
        rateCardsListener?.remove()
        publishedRateCardsListener?.remove()
        commissionRulesListener?.remove()
        bookingsListener = null
        usersListener = null
        rateCardsListener = null
        publishedRateCardsListener = null
        commissionRulesListener = null

        val firebaseUser = firebaseAuth.currentUser
        _bookings.value = emptyList()
        _customers.value = emptyList()
        _technicians.value = emptyList()
        _rateCards.value = emptyList()
        _publishedRateCards.value = emptyList()
        _rateCardActionStatus.value = ""
        _customerStartOtps.value = emptyMap()
        _customerStartOtpStatus.value = emptyMap()

        if (firebaseUser == null) {
            _firestoreSyncStatus.value = "Sign in to load account data."
            return
        }

        // Live customer-safe feed: the Firestore query is constrained to approved
        // documents, matching the read rule. Draft and retired cards never leave Admin.
        publishedRateCardsListener = firestore.collection("rate_cards")
            .whereEqualTo("approvalStatus", "approved")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    _publishedRateCards.value = emptyList()
                    return@addSnapshotListener
                }
                _publishedRateCards.value = snapshot?.documents?.map { document ->
                    val data = document.data.orEmpty()
                    AdminRateCard(
                        id = document.id,
                        state = data["state"] as? String ?: "",
                        district = data["district"] as? String ?: "",
                        city = data["city"] as? String ?: "",
                        tehsil = data["tehsil"] as? String ?: "",
                        serviceCategory = data["serviceCategory"] as? String ?: "",
                        serviceId = data["serviceId"] as? String ?: "",
                        unit = data["unit"] as? String ?: "",
                        rate = (data["rate"] as? Number)?.toDouble() ?: run {
                            val oldMin = (data["minimumRate"] as? Number)?.toDouble() ?: 0.0
                            val oldMax = (data["maximumRate"] as? Number)?.toDouble() ?: 0.0
                            if (oldMin == oldMax) oldMin else 0.0
                        },
                        minimumRate = (data["minimumRate"] as? Number)?.toDouble() ?: 0.0,
                        maximumRate = (data["maximumRate"] as? Number)?.toDouble() ?: 0.0,
                        minimumCharge = (data["minimumCharge"] as? Number)?.toDouble() ?: 0.0,
                        baseFee = (data["baseFee"] as? Number)?.toDouble() ?: 0.0,
                        percentageAdjustment = (data["percentageAdjustment"] as? Number)?.toDouble() ?: 0.0,
                        materialsIncluded = data["materialsIncluded"] as? Boolean ?: false,
                        approvalStatus = data["approvalStatus"] as? String ?: "draft",
                        effectiveFrom = data["effectiveFrom"] as? String ?: "",
                        sourceName = data["sourceName"] as? String ?: "",
                        sourceUrl = data["sourceUrl"] as? String ?: "",
                        sourceCheckedAt = data["sourceCheckedAt"] as? String ?: "",
                        approvedBy = data["approvedBy"] as? String ?: "",
                        approvedAt = data["approvedAt"] as? String ?: "",
                        notes = data["notes"] as? String ?: "",
                        effectiveTo = data["effectiveTo"] as? String ?: ""
                    )
                }.orEmpty()
            }

        viewModelScope.launch {
            try {
                val token = firebaseUser.getIdToken(true).await()
                val isAdmin = token.claims["admin"] == true
                val ownProfile = firestore.collection("users").document(firebaseUser.uid).get().await()
                val ownRole = ownProfile.getString("role")?.uppercase().orEmpty()
                val isTechnician = ownRole == "CHANNEL_PARTNER" || ownRole == "TECHNICIAN"
                // Keep directory errors visible even when the booking listener emits later.
                var adminDirectoryLoadError: String? = null
                val bookingQuery = when {
                    isAdmin -> firestore.collection("bookings")
                    isTechnician -> firestore.collection("bookings").whereEqualTo("technicianUid", firebaseUser.uid)
                    else -> firestore.collection("bookings").whereEqualTo("customerUid", firebaseUser.uid)
                }

                bookingsListener = bookingQuery.addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        _firestoreSyncStatus.value = "Booking load failed: " + (error.localizedMessage ?: "permission/network error")
                        return@addSnapshotListener
                    }
                    _bookings.value = snapshot?.documents?.mapNotNull { document ->
                        val data = document.data ?: return@mapNotNull null
                        Booking(
                            id = data["id"] as? String ?: document.id,
                            serviceTitle = data["serviceTitle"] as? String ?: "",
                            category = data["category"] as? String ?: "",
                            customerName = data["customerName"] as? String ?: "",
                            customerAddress = data["customerAddress"] as? String ?: "",
                            status = data["status"] as? String ?: "requested",
                            technicianName = data["technicianName"] as? String,
                            customerLatitude = ((data["customerLocation"] as? Map<*, *>)?.get("latitude") as? Number)?.toDouble(),
                            customerLongitude = ((data["customerLocation"] as? Map<*, *>)?.get("longitude") as? Number)?.toDouble(),
                            startOtp = data["startOtp"] as? String ?: "",
                            price = (data["price"] as? Number)?.toInt() ?: 0,
                            totalAmount = (data["totalAmount"] as? Number)?.toInt() ?: 0,
                            technicianPayout = (data["technicianPayout"] as? Number)?.toInt() ?: 0,
                            adminCommission = (data["adminCommission"] as? Number)?.toInt() ?: 0,
                            paymentStatus = data["paymentStatus"] as? String ?: "pending",
                            escrowStatus = data["escrowStatus"] as? String ?: "not_funded",
                            lineItems = ((data["lineItems"] as? List<*>) ?: ((data["quoteRange"] as? Map<*, *>)?.get("lineItems") as? List<*>))?.mapNotNull { raw ->
                                val line = raw as? Map<*, *> ?: return@mapNotNull null
                                BookingLineItem(
                                    serviceId = line["serviceId"] as? String ?: "",
                                    serviceTitle = line["serviceTitle"] as? String ?: "Service item",
                                    category = line["category"] as? String ?: "",
                                    quantity = (line["quantity"] as? Number)?.toDouble() ?: 0.0,
                                    billingUnit = line["billingUnit"] as? String ?: "",
                                    pricingStatus = line["pricingStatus"] as? String ?: "quote_required",
                                    unitRateMinimum = (line["unitRateMinimum"] as? Number)?.toDouble() ?: 0.0,
                                    unitRateMaximum = (line["unitRateMaximum"] as? Number)?.toDouble() ?: 0.0,
                                    baseFee = (line["baseFee"] as? Number)?.toDouble() ?: 0.0,
                                    minimumCharge = (line["minimumCharge"] as? Number)?.toDouble() ?: 0.0,
                                    appliedAdjustmentPercent = (line["appliedAdjustmentPercent"] as? Number)?.toDouble() ?: 0.0,
                                    lineTotalMinimum = (line["lineTotalMinimum"] as? Number)?.toDouble() ?: 0.0,
                                    lineTotalMaximum = (line["lineTotalMaximum"] as? Number)?.toDouble() ?: 0.0,
                                    materialsIncluded = line["materialsIncluded"] as? Boolean ?: false,
                                    rateSourceName = line["rateSourceName"] as? String ?: ""
                                )
                            } ?: emptyList(),
                            customerUid = data["customerUid"] as? String ?: "",
                            technicianUid = data["technicianUid"] as? String ?: "",
                            customerPhone = data["customerPhone"] as? String ?: "",
                            technicianPhone = data["technicianPhone"] as? String ?: "",
                            notes = data["notes"] as? String ?: "",
                            acceptedAt = bookingFieldText(data["acceptedAt"]),
                            serviceDeadline = bookingFieldText(data["serviceDeadline"]),
                            city = data["city"] as? String ?: "",
                            pincode = data["pincode"] as? String ?: "",
                            state = (data["serviceArea"] as? Map<*, *>)?.get("state") as? String ?: "",
                            district = (data["serviceArea"] as? Map<*, *>)?.get("district") as? String ?: "",
                            tehsil = (data["serviceArea"] as? Map<*, *>)?.get("tehsil") as? String ?: "",
                            scheduledDate = data["scheduledDate"] as? String ?: "",
                            scheduledTimeSlot = data["scheduledTimeSlot"] as? String ?: "",
                            paymentMethod = data["paymentMethod"] as? String ?: "",
                            pricingStatus = data["pricingStatus"] as? String ?: "quote_required",
                            quoteMinimum = ((data["quoteRange"] as? Map<*, *>)?.get("minimum") as? Number)?.toDouble() ?: 0.0,
                            quoteMaximum = ((data["quoteRange"] as? Map<*, *>)?.get("maximum") as? Number)?.toDouble() ?: 0.0,
                            priceConsentAccepted = (data["priceConsent"] as? Map<*, *>)?.get("accepted") as? Boolean ?: false,
                            createdAt = bookingFieldText(data["createdAt"]),
                            updatedAt = bookingFieldText(data["updatedAt"]),
                            reviewRating = ((data["review"] as? Map<*, *>)?.get("rating") as? Number)?.toInt(),
                            reviewComment = (data["review"] as? Map<*, *>)?.get("comment") as? String ?: "",
                            reviewTags = ((data["review"] as? Map<*, *>)?.get("tags") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                            reviewCreatedAt = bookingFieldText((data["review"] as? Map<*, *>)?.get("createdAt")),
                            reviewAdminReply = (data["review"] as? Map<*, *>)?.get("adminReply") as? String ?: ""
                        )
                    } ?: emptyList()
                    if (isAdmin) {
                        val directoryStatus = adminDirectoryLoadError?.let { " Admin directory error: $it" }
                            ?: " Customers: ${_customers.value.size}; Channel Partners: ${_technicians.value.size}."
                        _firestoreSyncStatus.value = "Bookings loaded: ${_bookings.value.size}.$directoryStatus"
                    } else {
                        _firestoreSyncStatus.value =
                            "Admin access not detected (admin claim missing). Showing only this account's bookings; customer and marketplace totals are not available."
                    }
                }

                if (isAdmin) {
                    commissionRulesListener = firestore.collection("system").document("commission_rules")
                        .addSnapshotListener { snapshot, error ->
                            if (error != null) {
                                _commissionSettingsStatus.value = "Commission rules load failed: " + (error.localizedMessage ?: "permission/network error")
                                return@addSnapshotListener
                            }
                            val data = snapshot?.data
                            if (data == null) {
                                _commissionSettingsStatus.value = "No saved commission rules yet; showing default values until Admin saves them."
                                return@addSnapshotListener
                            }
                            val current = _commissionSettings.value
                            _commissionSettings.value = CommissionSettings(
                                electricianCommissionPct = (data["electricianCommissionPct"] as? Number)?.toInt() ?: current.electricianCommissionPct,
                                plumberCommissionPct = (data["plumberCommissionPct"] as? Number)?.toInt() ?: current.plumberCommissionPct,
                                convenienceFee = (data["convenienceFee"] as? Number)?.toInt() ?: current.convenienceFee,
                                gstPct = (data["gstPct"] as? Number)?.toInt() ?: current.gstPct
                            )
                            _commissionSettingsStatus.value = "Commission rules synced live from Firestore."
                        }
                    rateCardsListener = firestore.collection("rate_cards").addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            _rateCardActionStatus.value = "Rate cards could not be loaded: " + (error.localizedMessage ?: "permission/network error")
                            return@addSnapshotListener
                        }
                        _rateCards.value = snapshot?.documents?.map { document ->
                            val data = document.data.orEmpty()
                            AdminRateCard(
                                id = document.id,
                                state = data["state"] as? String ?: "",
                                district = data["district"] as? String ?: "",
                                city = data["city"] as? String ?: "",
                                tehsil = data["tehsil"] as? String ?: "",
                                serviceCategory = data["serviceCategory"] as? String ?: "",
                                serviceId = data["serviceId"] as? String ?: "",
                                unit = data["unit"] as? String ?: "",
                                rate = (data["rate"] as? Number)?.toDouble() ?: run { val oldMin = (data["minimumRate"] as? Number)?.toDouble() ?: 0.0; val oldMax = (data["maximumRate"] as? Number)?.toDouble() ?: 0.0; if (oldMin == oldMax) oldMin else 0.0 },
                                minimumRate = (data["minimumRate"] as? Number)?.toDouble() ?: 0.0,
                                maximumRate = (data["maximumRate"] as? Number)?.toDouble() ?: 0.0,
                                minimumCharge = (data["minimumCharge"] as? Number)?.toDouble() ?: 0.0,
                                baseFee = (data["baseFee"] as? Number)?.toDouble() ?: 0.0,
                                percentageAdjustment = (data["percentageAdjustment"] as? Number)?.toDouble() ?: 0.0,
                                materialsIncluded = data["materialsIncluded"] as? Boolean ?: false,
                                approvalStatus = data["approvalStatus"] as? String ?: "draft",
                                effectiveFrom = data["effectiveFrom"] as? String ?: "",
                                sourceName = data["sourceName"] as? String ?: "",
                                sourceUrl = data["sourceUrl"] as? String ?: "",
                                sourceCheckedAt = data["sourceCheckedAt"] as? String ?: "",
                                approvedBy = data["approvedBy"] as? String ?: "",
                                approvedAt = data["approvedAt"] as? String ?: "",
                                notes = data["notes"] as? String ?: ""
                            )
                        }?.sortedWith(compareBy<AdminRateCard> { it.approvalStatus }.thenBy { it.serviceCategory }.thenBy { it.city })
                            ?: emptyList()
                    }
                    usersListener = firestore.collection("users").addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            adminDirectoryLoadError = error.localizedMessage ?: "permission/network error"
                            _firestoreSyncStatus.value = "Admin directory load failed: $adminDirectoryLoadError"
                            return@addSnapshotListener
                        }
                        adminDirectoryLoadError = null
                        val users = snapshot?.documents?.mapNotNull { document ->
                            val data = document.data ?: return@mapNotNull null
                            val rawRole = (data["role"] as? String)?.trim()?.uppercase().orEmpty()
                            val roleMemberships = ((data["roles"] as? List<*>)?.filterIsInstance<String>() ?: emptyList())
                                .map { it.trim().uppercase() }.filter { it.isNotBlank() }.toSet() + rawRole
                            val role = when {
                                roleMemberships.contains("CHANNEL_PARTNER") -> UserRole.CHANNEL_PARTNER
                                roleMemberships.contains("TECHNICIAN") -> UserRole.TECHNICIAN
                                roleMemberships.contains("CUSTOMER") -> UserRole.CUSTOMER
                                else -> return@mapNotNull null
                            }
                            User(
                                uid = document.id,
                                quickFixId = (data["customerQuickFixId"] as? String)
                                    ?: (data["quickFixId"] as? String) ?: "",
                                phoneNumber = data["phoneNumber"] as? String ?: "",
                                displayName = data["displayName"] as? String ?: "",
                                email = data["email"] as? String ?: "",
                                role = role,
                                roles = roleMemberships.filter { it.isNotBlank() }.sorted(),
                                address = data["address"] as? String ?: "",
                                city = data["city"] as? String ?: "",
                                pincode = data["pincode"] as? String ?: "",
                                trades = (data["trades"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                                experienceYears = (data["experienceYears"] as? Number)?.toInt() ?: 0,
                                kycDocType = data["kycDocType"] as? String ?: "",
                                kycDocNumber = data["kycDocNumber"] as? String ?: "",
                                isVerified = data["isVerified"] as? Boolean ?: false,
                                isOnline = data["isOnline"] as? Boolean ?: false,
                                isSuspended = data["isSuspended"] as? Boolean ?: false,
                                approvalStatus = data["approvalStatus"] as? String ?: "pending_audit",
                                serviceArea = (data["serviceArea"] as? Map<*, *>)?.mapNotNull { (key, value) ->
                                    val areaKey = key as? String ?: return@mapNotNull null
                                    val areaValue = value as? String ?: return@mapNotNull null
                                    areaKey to areaValue
                                }?.toMap() ?: emptyMap(),
                                dispatchRadiusKm = (data["dispatchRadiusKm"] as? Number)?.toInt() ?: 5,
                                upiId = data["upiId"] as? String ?: ""
                            )
                        } ?: emptyList()
                        // A single account can have both Customer and Channel Partner access.
                        // Count it in both directories instead of dropping its customer membership.
                        _customers.value = users.filter { user ->
                            user.roles.any { it.equals("CUSTOMER", ignoreCase = true) } || user.role == UserRole.CUSTOMER
                        }
                        _technicians.value = users.filter { user ->
                            user.roles.any { it.equals("CHANNEL_PARTNER", ignoreCase = true) || it.equals("TECHNICIAN", ignoreCase = true) } ||
                                user.role == UserRole.CHANNEL_PARTNER || user.role == UserRole.TECHNICIAN
                        }
                        _firestoreSyncStatus.value =
                            "Admin directory loaded: ${_customers.value.size} customers, ${_technicians.value.size} Channel Partners; ${_bookings.value.size} bookings."
                    }
                }
                _firestoreSyncStatus.value = if (isAdmin) {
                    "Admin Firestore listeners active."
                } else {
                    "Customer booking listener active."
                }
            } catch (error: Exception) {
                _firestoreSyncStatus.value = "Firestore access failed: " + (error.localizedMessage ?: "unknown error")
            }
        }
    }

    override fun onCleared() {
        bookingsListener?.remove()
        usersListener?.remove()
        rateCardsListener?.remove()
        publishedRateCardsListener?.remove()
        commissionRulesListener?.remove()
        auth.removeAuthStateListener(authStateListener)
        super.onCleared()
    }


    private val _commissionSettings = MutableStateFlow(
        CommissionSettings(
            electricianCommissionPct = 12,
            plumberCommissionPct = 15,
            convenienceFee = 29,
            gstPct = 18
        )
    )
    val commissionSettings: StateFlow<CommissionSettings> = _commissionSettings.asStateFlow()

    // Admin and customer lists start empty and are populated from authenticated Firestore listeners.
    private val _customers = MutableStateFlow<List<User>>(emptyList())
    val customers: StateFlow<List<User>> = _customers.asStateFlow()

    private val _technicians = MutableStateFlow<List<User>>(emptyList())
    val technicians: StateFlow<List<User>> = _technicians.asStateFlow()

    private val _customerStartOtps = MutableStateFlow<Map<String, String>>(emptyMap())
    val customerStartOtps: StateFlow<Map<String, String>> = _customerStartOtps.asStateFlow()
    private val _customerStartOtpStatus = MutableStateFlow<Map<String, String>>(emptyMap())
    val customerStartOtpStatus: StateFlow<Map<String, String>> = _customerStartOtpStatus.asStateFlow()

    private val _bookings = MutableStateFlow<List<Booking>>(emptyList())
    val bookings: StateFlow<List<Booking>> = _bookings.asStateFlow()

    private val _partnerJobs = MutableStateFlow<List<PartnerJob>>(emptyList())
    val partnerJobs: StateFlow<List<PartnerJob>> = _partnerJobs.asStateFlow()

    private val _partnerJobsStatus = MutableStateFlow("Available jobs have not been refreshed.")
    val partnerJobsStatus: StateFlow<String> = _partnerJobsStatus.asStateFlow()

    private val _partnerLocationStatus = MutableStateFlow("Live location sharing is off.")
    val partnerLocationStatus: StateFlow<String> = _partnerLocationStatus.asStateFlow()

    private val _partnerLiveLocations = MutableStateFlow<Map<String, PartnerLiveLocation>>(emptyMap())
    val partnerLiveLocations: StateFlow<Map<String, PartnerLiveLocation>> = _partnerLiveLocations.asStateFlow()

    private val _partnerJobsCursor = MutableStateFlow<String?>(null)
    private val _partnerJobsHasMore = MutableStateFlow(false)
    val partnerJobsHasMore: StateFlow<Boolean> = _partnerJobsHasMore.asStateFlow()

    private val _adminPaymentConfig = MutableStateFlow(AdminMasterPaymentConfig())
    val adminPaymentConfig: StateFlow<AdminMasterPaymentConfig> = _adminPaymentConfig.asStateFlow()

    // Payout records remain unavailable until a server-owned ledger is deployed.
    private val _payouts = MutableStateFlow<List<PayoutRecord>>(emptyList())
    val payouts: StateFlow<List<PayoutRecord>> = _payouts.asStateFlow()


    private val _firestoreSyncStatus = MutableStateFlow("Not checked")
    val firestoreSyncStatus: StateFlow<String> = _firestoreSyncStatus.asStateFlow()
    private val _commissionSettingsStatus = MutableStateFlow("Commission rules have not been loaded.")
    val commissionSettingsStatus: StateFlow<String> = _commissionSettingsStatus.asStateFlow()

    private val _bookingAssignmentStatus = MutableStateFlow("")
    val bookingAssignmentStatus: StateFlow<String> = _bookingAssignmentStatus.asStateFlow()

    private val _rateCards = MutableStateFlow<List<AdminRateCard>>(emptyList())
    val rateCards: StateFlow<List<AdminRateCard>> = _rateCards.asStateFlow()
    private val _publishedRateCards = MutableStateFlow<List<AdminRateCard>>(emptyList())
    val publishedRateCards: StateFlow<List<AdminRateCard>> = _publishedRateCards.asStateFlow()
    private val _rateCardActionStatus = MutableStateFlow("")
    val rateCardActionStatus: StateFlow<String> = _rateCardActionStatus.asStateFlow()

    private suspend fun adminRateCardRequest(path: String, method: String, payload: org.json.JSONObject): org.json.JSONObject {
        val user = auth.currentUser ?: throw SecurityException("Admin Firebase session missing. Please sign in again.")
        val token = user.getIdToken(true).await().token
            ?: throw SecurityException("Could not obtain a refreshed Firebase Admin token.")
        return withContext(Dispatchers.IO) {
            val connection = java.net.URL("${ApiConfig.BASE_URL}${path}").openConnection() as java.net.HttpURLConnection
            try {
                connection.requestMethod = method
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Accept", "application/json")
                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                if (method != "GET") {
                    connection.doOutput = true
                    connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val result = org.json.JSONObject(body)
                if (status !in 200..299 || !result.optBoolean("success")) {
                    throw SecurityException(result.optString("error").ifBlank { "Secure Admin rate request failed (HTTP $status)." })
                }
                result
            } finally {
                connection.disconnect()
            }
        }
    }

    fun createRateCard(draft: AdminRateCardDraft) {
        val user = auth.currentUser ?: run {
            _rateCardActionStatus.value = "Authorized Admin sign-in required."
            return
        }
        val state = draft.state.trim()
        val district = draft.district.trim()
        val city = draft.city.trim()
        val tehsil = draft.tehsil.trim()
        val service = _services.value.firstOrNull { it.id == draft.serviceId && it.category == draft.serviceCategory }
        val validUnits = setOf("per_visit", "per_point", "per_piece", "per_hour", "per_day", "per_sqft", "per_kg", "per_km", "per_trip", "per_job", "quote")
        if (state.isBlank() || district.isBlank() ||
            service == null || draft.unit !in validUnits ||
            !draft.rate.isFinite() || draft.rate <= 0.0 ||
            !draft.minimumCharge.isFinite() || draft.minimumCharge < 0.0 ||
            !draft.baseFee.isFinite() || draft.baseFee < 0.0) {
            _rateCardActionStatus.value = "Choose a service, state, district and one positive fixed rate."
            return
        }
        viewModelScope.launch {
            runCatching {
                val today = java.time.LocalDate.now().toString()
                val payload = org.json.JSONObject().apply {
                    put("action", "create_draft")
                    put("state", state)
                    put("district", district)
                    put("city", if (city.isBlank()) org.json.JSONObject.NULL else city)
                    put("tehsil", if (tehsil.isBlank()) org.json.JSONObject.NULL else tehsil)
                    put("serviceCategory", service.category)
                    put("serviceId", service.id)
                    put("unit", if (draft.unit == "quote") "per_job" else draft.unit)
                    put("rate", draft.rate)
                    put("minimumCharge", draft.minimumCharge)
                    put("baseFee", draft.baseFee)
                    put("effectiveFrom", today)
                    put("effectiveTo", org.json.JSONObject.NULL)
                    put("sourceName", "Admin-entered local rate")
                    put("sourceUrl", "")
                    put("notes", draft.notes.trim())
                }
                adminRateCardRequest("/api/admin/rate-cards", "POST", payload)
                "Rate approved and published immediately. Use the percentage field below to increase or decrease it for new bookings."
            }.onSuccess {
                _rateCardActionStatus.value = it
                triggerFirestoreSync()
            }.onFailure {
                _rateCardActionStatus.value = it.localizedMessage ?: "Rate card could not be saved."
            }
        }
    }

    fun approveRateCard(rateCardId: String) = updateRateCardStatus(rateCardId, "approved")

    fun retireRateCard(rateCardId: String) = updateRateCardStatus(rateCardId, "retired")

    private fun updateRateCardStatus(rateCardId: String, status: String) {
        val card = _rateCards.value.firstOrNull { it.id == rateCardId }
        if (card == null) {
            _rateCardActionStatus.value = "Rate card was not found."
            return
        }
        if (status == "approved" && card.approvalStatus != "draft") {
            _rateCardActionStatus.value = "Only draft rate cards can be approved."
            return
        }
        if (status == "retired" && card.approvalStatus != "approved") {
            _rateCardActionStatus.value = "Only approved rate cards can be retired."
            return
        }
        viewModelScope.launch {
            runCatching {
                val payload = org.json.JSONObject().put("action", "status").put("status", status)
                adminRateCardRequest("/api/admin/rate-cards/${java.net.URLEncoder.encode(rateCardId, "UTF-8")}", "POST", payload)
                if (status == "approved") "Rate card approved. It is now active for new customer quotes."
                else "Rate card retired. Existing booking price snapshots are unchanged."
            }.onSuccess {
                _rateCardActionStatus.value = it
                triggerFirestoreSync()
            }.onFailure {
                _rateCardActionStatus.value = it.localizedMessage ?: "Rate card update failed."
            }
        }
    }

    fun applyRateCardAdjustment(rateCardId: String, percentageText: String) {
        val percent = percentageText.trim().toDoubleOrNull()
        if (percent == null || !percent.isFinite() || percent < -100.0 || percent > 500.0) {
            _rateCardActionStatus.value = "Percentage change must be between -100% and +500%."
            return
        }
        val user = auth.currentUser ?: run {
            _rateCardActionStatus.value = "Authorized Admin sign-in required."
            return
        }
        viewModelScope.launch {
            runCatching {
                // The secure Admin API verifies the refreshed token and, when needed,
                // checks the authoritative Firebase Auth custom claim server-side.
                val card = _rateCards.value.firstOrNull { it.id == rateCardId } ?: error("Rate card was not found.")
                if (card.approvalStatus == "retired") error("Retired rate cards cannot be adjusted.")
                if (card.rate <= 0.0) error("This older card has a rate range. Set one fixed rate in the Web Admin Rate Manager before adjusting it.")
                adminRateCardRequest(
                    "/api/admin/rate-cards/${java.net.URLEncoder.encode(rateCardId, "UTF-8")}",
                    "POST",
                    org.json.JSONObject().put("action", "adjustment").put("percentageAdjustment", percent)
                )
                val effectiveRate = card.rate * (1.0 + percent / 100.0)
                "${if (percent < 0) "Rate decreased" else if (percent > 0) "Rate increased" else "Rate reset"} and saved in Firestore. Base: ₹${"%.2f".format(java.util.Locale.US, card.rate)}; applied rate: ₹${"%.2f".format(java.util.Locale.US, effectiveRate)} (${if (percent > 0) "+" else ""}${"%.1f".format(java.util.Locale.US, percent)}%). New quotes use this rate; existing bookings stay unchanged."
            }.onSuccess { _rateCardActionStatus.value = it; triggerFirestoreSync() }
             .onFailure { _rateCardActionStatus.value = it.localizedMessage ?: "Rate adjustment failed." }
        }
    }

    init {
        auth.addAuthStateListener(authStateListener)
    }

    fun updateAdminPaymentConfig(updated: AdminMasterPaymentConfig) {
        _firestoreSyncStatus.value = "Use the secure Admin bank account form to save verified bank details."
    }

    fun loadAdminBankDetails() {
        val user = auth.currentUser ?: run { _firestoreSyncStatus.value = "Authorized Admin sign-in required."; return }
        viewModelScope.launch {
            runCatching {
                val token = user.getIdToken(true).await().token ?: error("Secure sign-in token unavailable.")
                withContext(Dispatchers.IO) {
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/admin/payment-bank").openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "GET"
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val result = org.json.JSONObject(body)
                        if (status !in 200..299 || !result.optBoolean("success")) error(result.optString("error").ifBlank { "Bank details could not be loaded (HTTP $status)." })
                        if (!result.optBoolean("configured")) {
                            _adminPaymentConfig.value = AdminMasterPaymentConfig()
                            "No admin bank account configured yet."
                        } else {
                            val bank = result.optString("bankName")
                            val holder = result.optString("accountHolderName")
                            val last4 = result.optString("accountLast4")
                            val ifsc = result.optString("ifsc")
                            _adminPaymentConfig.value = _adminPaymentConfig.value.copy(
                                receivingBankName = bank,
                                accountNumberMasked = if (last4.isNotBlank()) "••••••••$last4" else "Configured",
                                ifscCode = ifsc,
                                accountHolderName = holder,
                                bankAccountType = result.optString("accountType").ifBlank { "savings" }
                            )
                            "Saved admin bank loaded •••• $last4"
                        }
                    } finally { connection.disconnect() }
                }
            }.onSuccess { _firestoreSyncStatus.value = it }
                .onFailure { _firestoreSyncStatus.value = it.message ?: "Bank details could not be loaded." }
        }
    }

    fun saveAdminBankDetails(bankName: String, accountType: String, accountHolderName: String, accountNumber: String, ifsc: String) {
        val user = auth.currentUser ?: run { _firestoreSyncStatus.value = "Authorized Admin sign-in required."; return }
        val cleanAccount = accountNumber.filterNot { it.isWhitespace() }
        val cleanIfsc = ifsc.trim().uppercase()
        if (bankName.isBlank() || accountType !in setOf("savings", "current") || accountHolderName.trim().length < 2 ||
            !cleanAccount.matches(Regex("\\d{9,18}")) || !cleanIfsc.matches(Regex("[A-Z]{4}0[A-Z0-9]{6}"))) {
            _firestoreSyncStatus.value = "Enter bank, account holder, valid 9–18 digit account number and IFSC."
            return
        }
        viewModelScope.launch {
            _firestoreSyncStatus.value = "Saving bank details securely..."
            runCatching {
                val token = user.getIdToken(true).await().token ?: error("Secure sign-in token unavailable.")
                withContext(Dispatchers.IO) {
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/admin/payment-bank").openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "PUT"
                        connection.doOutput = true
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.setRequestProperty("Content-Type", "application/json")
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        val payload = org.json.JSONObject().put("bankName", bankName.trim()).put("accountType", accountType)
                            .put("accountHolderName", accountHolderName.trim()).put("accountNumber", cleanAccount).put("ifsc", cleanIfsc)
                        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val result = org.json.JSONObject(body)
                        if (status !in 200..299 || !result.optBoolean("success")) error(result.optString("error").ifBlank { "Bank save failed (HTTP $status)." })
                        "Bank account securely updated •••• " + result.optString("accountLast4")
                    } finally { connection.disconnect() }
                }
            }.onSuccess {
                val result = it
                val savedLast4 = result.substringAfterLast("•••• ").trim()
                _adminPaymentConfig.value = _adminPaymentConfig.value.copy(
                    receivingBankName = bankName.trim(),
                    accountNumberMasked = if (savedLast4.isNotBlank()) "••••••••$savedLast4" else "Configured",
                    ifscCode = cleanIfsc,
                    accountHolderName = accountHolderName.trim(),
                    bankAccountType = accountType
                )
                _firestoreSyncStatus.value = result
            }
                .onFailure { _firestoreSyncStatus.value = it.message ?: "Bank details save failed." }
        }
    }

    fun adminApprovePayout(payoutId: String) {
        _firestoreSyncStatus.value = "Payout not approved or released: trusted ledger and verified payment-provider backend are not configured. No money moved."
    }

    fun adminHoldPayout(payoutId: String, reason: String) {
        _firestoreSyncStatus.value = "Payout hold not recorded: trusted server ledger is not configured. No funds were changed."
    }

    fun adminIssueCustomerRefund(bookingId: String, amount: Int, reason: String) {
        _firestoreSyncStatus.value = "Refund not issued: trusted payment-provider backend is not configured. No money was refunded."
    }

    fun updateCommissionSettings(electricianPct: Int, plumberPct: Int, convenienceFee: Int) {
        val user = auth.currentUser ?: run {
            _commissionSettingsStatus.value = "Authorized Admin sign-in required."
            return
        }
        if (electricianPct !in 0..100 || plumberPct !in 0..100 || convenienceFee < 0) {
            _commissionSettingsStatus.value = "Enter commission percentages from 0 to 100 and a non-negative convenience fee."
            return
        }
        viewModelScope.launch {
            runCatching {
                val token = user.getIdToken(true).await()
                if (token.claims["admin"] != true) error("Admin custom claim is missing.")
                firestore.collection("system").document("commission_rules").set(
                    mapOf(
                        "electricianCommissionPct" to electricianPct,
                        "plumberCommissionPct" to plumberPct,
                        "convenienceFee" to convenienceFee,
                        "gstPct" to _commissionSettings.value.gstPct,
                        "updatedBy" to user.uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                "Commission settings saved. Waiting for live listener confirmation."
            }.onSuccess { _commissionSettingsStatus.value = it }
                .onFailure { error -> _commissionSettingsStatus.value = "Commission settings not saved: " + (error.localizedMessage ?: "unknown error") }
        }
    }

    fun approveTechnicianKyc(techUid: String) {
        _firestoreSyncStatus.value = "KYC approval not applied: trusted admin backend is not configured."
    }

    fun rejectTechnicianKyc(techUid: String) {
        _firestoreSyncStatus.value = "KYC decision not applied: trusted admin backend is not configured."
    }

    fun reassignBooking(bookingId: String, partnerUid: String) {
        val user = auth.currentUser ?: run {
            _bookingAssignmentStatus.value = "Authorized Admin sign-in required."
            return
        }
        if (bookingId.isBlank() || partnerUid.isBlank()) {
            _bookingAssignmentStatus.value = "Select a valid booking and Channel Partner."
            return
        }
        viewModelScope.launch {
            runCatching {
                val token = user.getIdToken(true).await().token ?: error("Secure Admin token unavailable.")
                withContext(Dispatchers.IO) {
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/admin/bookings/${bookingId}/assign")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "POST"
                        connection.doOutput = true
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.setRequestProperty("Content-Type", "application/json")
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        val payload = org.json.JSONObject().put("partnerUid", partnerUid)
                        connection.outputStream.bufferedWriter().use { it.write(payload.toString()) }
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val result = org.json.JSONObject(body)
                        if (status !in 200..299 || !result.optBoolean("success")) {
                            error(result.optString("error").ifBlank { "Booking assignment failed (HTTP $status)." })
                        }
                        result.optString("message").ifBlank { "Verified Channel Partner assigned successfully." }
                    } finally {
                        connection.disconnect()
                    }
                }
            }.onSuccess { message ->
                _bookingAssignmentStatus.value = message
                _firestoreSyncStatus.value = message
            }.onFailure { error ->
                _bookingAssignmentStatus.value = error.localizedMessage ?: "Booking assignment failed securely."
                _firestoreSyncStatus.value = _bookingAssignmentStatus.value
            }
        }
    }

    fun markJobEnRoute(bookingId: String, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        val user = auth.currentUser
        if (user == null) {
            onResult(false, "पहले sign in करें.")
            return
        }
        viewModelScope.launch {
            runCatching {
                val token = user.getIdToken(true).await().token
                    ?: throw SecurityException("Secure sign-in token unavailable.")
                withContext(Dispatchers.IO) {
                    val encodedId = java.net.URLEncoder.encode(bookingId, "UTF-8")
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/partners/bookings/$encodedId/en-route")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "POST"
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        connection.doOutput = true
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.setRequestProperty("Content-Type", "application/json")
                        connection.outputStream.use { it.write("{}" .toByteArray(Charsets.UTF_8)) }
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val json = org.json.JSONObject(body)
                        if (status !in 200..299 || !json.optBoolean("success")) {
                            error(json.optString("error").ifBlank { "Travel status update failed (HTTP $status)." })
                        }
                        json.optString("message").ifBlank { "आपका रास्ते में होना ग्राहक को दिखाया जा रहा है।" }
                    } finally {
                        connection.disconnect()
                    }
                }
            }.onSuccess { message ->
                _firestoreSyncStatus.value = message
                refreshPartnerJobs()
                onResult(true, message)
            }.onFailure { error ->
                val message = error.localizedMessage ?: "Travel status update failed securely."
                _firestoreSyncStatus.value = message
                onResult(false, message)
            }
        }
    }

    fun updateBookingStatus(bookingId: String, newStatus: String) {
        _firestoreSyncStatus.value = "Booking status not changed: trusted server workflow is not configured."
    }

    private val _currentCity = MutableStateFlow("")
    val currentCity: StateFlow<String> = _currentCity.asStateFlow()

    fun setCity(city: String) {
        _currentCity.value = city
    }

    // Android mirrors the canonical service catalogue in src/data/mockData.ts.
    // Keep service IDs identical so the booking API receives known catalogue IDs.
    private val _services = MutableStateFlow<List<ServiceItem>>(
        listOf(
            ServiceItem(id = "elec-fan", category = "electrician", title = "Ceiling Fan Repair & Installation", hindiTitle = "पंखा मरम्मत और फिटिंग", startingPrice = 199, rating = 4.88, warrantyDays = 30),
            ServiceItem(id = "elec-switch", category = "electrician", title = "Switch, Socket & Board Repair", hindiTitle = "स्विच और सॉकेट मरम्मत", startingPrice = 149, rating = 4.82, warrantyDays = 30),
            ServiceItem(id = "elec-mcb", category = "electrician", title = "MCB Tripping & Short Circuit Fix", hindiTitle = "एमसीबी ट्रिपिंग और शॉर्ट सर्किट", startingPrice = 349, rating = 4.93, warrantyDays = 60),
            ServiceItem(id = "elec-inverter", category = "electrician", title = "Inverter & Battery Wiring Setup", hindiTitle = "इन्वर्टर और बैटरी वायरिंग", startingPrice = 499, rating = 4.89, warrantyDays = 90),
            ServiceItem(id = "elec-light", category = "electrician", title = "LED Concealed Lights & Chandeliers", hindiTitle = "झूमर और फॉल्स सीलिंग लाइट फिटिंग", startingPrice = 299, rating = 4.79, warrantyDays = 30),
            ServiceItem(id = "plumb-tap", category = "plumber", title = "Tap, Faucet & Mixer Repair", hindiTitle = "नल और मिक्सर मरम्मत", startingPrice = 199, rating = 4.91, warrantyDays = 30),
            ServiceItem(id = "plumb-toilet", category = "plumber", title = "Toilet Cistern & Flush Valve Fix", hindiTitle = "टॉयलेट सिस्टर्न और फ्लश मरम्मत", startingPrice = 299, rating = 4.84, warrantyDays = 45),
            ServiceItem(id = "plumb-block", category = "plumber", title = "Drain & Kitchen Sink Unclogging", hindiTitle = "नाली और सिंक की रुकावट हटाना", startingPrice = 349, rating = 4.87, warrantyDays = 30),
            ServiceItem(id = "plumb-leak", category = "plumber", title = "Concealed Pipe Leakage Detection", hindiTitle = "दीवार में पाइप लीकेज की जांच", startingPrice = 599, rating = 4.94, warrantyDays = 90),
            ServiceItem(id = "plumb-tank", category = "plumber", title = "Overhead Water Tank & Motor Plumbing", hindiTitle = "पानी की टंकी और मोटर फिटिंग", startingPrice = 449, rating = 4.86, warrantyDays = 60),
            ServiceItem(id = "ac-jet-clean", category = "ac_repair", title = "Split / Window AC Deep Jet Service", hindiTitle = "एसी जेट वाश और केमिकल सर्विस", startingPrice = 499, rating = 4.92, warrantyDays = 30),
            ServiceItem(id = "ac-gas-charge", category = "ac_repair", title = "AC Gas Leak Check & Full Charge (R32/R410A)", hindiTitle = "एसी गैस लीकेज चेक व रीफिल", startingPrice = 1499, rating = 4.88, warrantyDays = 60),
            ServiceItem(id = "ac-pcb-repair", category = "ac_repair", title = "Inverter AC Motherboard & PCB Circuit Fix", hindiTitle = "इन्वर्टर एसी पीसीबी बोर्ड मरम्मत", startingPrice = 799, rating = 4.85, warrantyDays = 45),
            ServiceItem(id = "ac-install-shift", category = "ac_repair", title = "AC Uninstallation & Heavy Bracket Installation", hindiTitle = "एसी फिटिंग और शिफ्टिंग", startingPrice = 899, rating = 4.89, warrantyDays = 60),
            ServiceItem(id = "fridge-cooling-fix", category = "fridge_repair", title = "Refrigerator Not Cooling / Compressor Check", hindiTitle = "फ्रिज कूलिंग व कंप्रेसर जांच", startingPrice = 299, rating = 4.87, warrantyDays = 30),
            ServiceItem(id = "fridge-gas-charge", category = "fridge_repair", title = "Single/Double Door Refrigerator Gas Charging", hindiTitle = "फ्रिज गैस चार्जिंग (R134a/R600a)", startingPrice = 1199, rating = 4.91, warrantyDays = 90),
            ServiceItem(id = "fridge-defrost-timer", category = "fridge_repair", title = "Freezer Excessive Ice / Defrost Timer & Bi-metal Fix", hindiTitle = "फ्रीजर बर्फ जमना और डीफ्रॉस्ट हीटर ठीक करना", startingPrice = 449, rating = 4.83, warrantyDays = 60),
            ServiceItem(id = "fridge-inverter-board", category = "fridge_repair", title = "Inverter Refrigerator PCB Circuit Board Repair", hindiTitle = "इन्वर्टर फ्रिज पीसीबी बोर्ड रिपेयर", startingPrice = 699, rating = 4.86, warrantyDays = 45),
            ServiceItem(id = "ac-water-leak", category = "ac_repair", title = "AC water leakage repair", hindiTitle = "एसी से पानी टपकना", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "ac-fan-motor", category = "ac_repair", title = "AC fan motor and swing repair", hindiTitle = "एसी फैन मोटर और स्विंग रिपेयर", startingPrice = 499, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "ac-compressor", category = "ac_repair", title = "AC compressor diagnosis and repair", hindiTitle = "एसी कंप्रेसर जांच और मरम्मत", startingPrice = 499, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "ac-sensor", category = "ac_repair", title = "AC sensor and remote fault repair", hindiTitle = "एसी सेंसर और रिमोट समस्या", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "fridge-water-leak", category = "fridge_repair", title = "Fridge water leakage and drain repair", hindiTitle = "फ्रिज में पानी रिसाव", startingPrice = 249, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "fridge-fan-motor", category = "fridge_repair", title = "Fridge fan motor repair", hindiTitle = "फ्रिज फैन मोटर रिपेयर", startingPrice = 399, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "fridge-thermostat", category = "fridge_repair", title = "Fridge thermostat and sensor repair", hindiTitle = "फ्रिज थर्मोस्टेट और सेंसर", startingPrice = 349, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "fridge-door-seal", category = "fridge_repair", title = "Fridge door gasket replacement", hindiTitle = "फ्रिज डोर रबर बदलना", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "washing-machine", category = "appliance_repair", title = "Washing machine repair", hindiTitle = "वॉशिंग मशीन रिपेयर", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "microwave-repair", category = "appliance_repair", title = "Microwave and oven repair", hindiTitle = "माइक्रोवेव और ओवन रिपेयर", startingPrice = 349, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "geyser-repair", category = "appliance_repair", title = "Geyser and water heater repair", hindiTitle = "गीजर और वॉटर हीटर रिपेयर", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "ro-repair", category = "appliance_repair", title = "RO water purifier service and repair", hindiTitle = "आरओ वाटर प्यूरिफायर सर्विस", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "chimney-repair", category = "appliance_repair", title = "Kitchen chimney service and repair", hindiTitle = "किचन चिमनी सर्विस", startingPrice = 399, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "dishwasher-repair", category = "appliance_repair", title = "Dishwasher repair", hindiTitle = "डिशवॉशर रिपेयर", startingPrice = 399, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "tv-repair", category = "appliance_repair", title = "LED / Smart TV diagnosis and repair", hindiTitle = "एलईडी और स्मार्ट टीवी रिपेयर", startingPrice = 399, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "mixer-repair", category = "appliance_repair", title = "Mixer grinder and small appliance repair", hindiTitle = "मिक्सर ग्राइंडर रिपेयर", startingPrice = 199, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "elec-house-wiring", category = "electrician", title = "House wiring and rewiring", hindiTitle = "घर की वायरिंग और री-वायरिंग", startingPrice = 499, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "elec-inverter-repair", category = "electrician", title = "Inverter repair and battery replacement", hindiTitle = "इन्वर्टर रिपेयर और बैटरी", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "elec-meter", category = "electrician", title = "Electrical meter and main supply fault", hindiTitle = "बिजली मीटर और मेन सप्लाई समस्या", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "elec-earthing", category = "electrician", title = "Earthing and electrical safety check", hindiTitle = "अर्थिंग और बिजली सुरक्षा जांच", startingPrice = 399, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "elec-water-pump", category = "electrician", title = "Water pump motor electrical repair", hindiTitle = "पानी की मोटर की इलेक्ट्रिकल मरम्मत", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "plumb-bathroom", category = "plumber", title = "Bathroom fittings installation and repair", hindiTitle = "बाथरूम फिटिंग लगाना और मरम्मत", startingPrice = 249, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "plumb-pipeline", category = "plumber", title = "New pipeline installation and repair", hindiTitle = "नई पाइपलाइन लगाना और मरम्मत", startingPrice = 499, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "plumb-motor", category = "plumber", title = "Water pump installation and repair", hindiTitle = "पानी की मोटर लगाना और मरम्मत", startingPrice = 399, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "plumb-tank-clean", category = "plumber", title = "Water tank cleaning", hindiTitle = "पानी की टंकी की सफाई", startingPrice = 499, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "welder-gate", category = "welder", title = "Gate, grill and railing fabrication", hindiTitle = "गेट, ग्रिल और रेलिंग बनवाना", startingPrice = 499, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "welder-repair", category = "welder", title = "Metal gate and shutter repair", hindiTitle = "लोहे के गेट और शटर की मरम्मत", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "welder-shed", category = "welder", title = "Shed and staircase fabrication", hindiTitle = "शेड और सीढ़ी फैब्रिकेशन", startingPrice = 999, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "mechanic-bike", category = "mechanic", title = "Two-wheeler servicing and repair", hindiTitle = "बाइक और स्कूटर सर्विसिंग", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "mechanic-car", category = "mechanic", title = "Car breakdown and repair", hindiTitle = "कार खराबी और मरम्मत", startingPrice = 399, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "mechanic-puncture", category = "mechanic", title = "Tyre puncture and replacement", hindiTitle = "टायर पंचर और बदलना", startingPrice = 149, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "mechanic-battery", category = "mechanic", title = "Vehicle battery and electrical repair", hindiTitle = "वाहन बैटरी और इलेक्ट्रिकल रिपेयर", startingPrice = 199, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "driver-local", category = "driver", title = "Local driver by hour", hindiTitle = "स्थानीय ड्राइवर प्रति घंटा", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "driver-full-day", category = "driver", title = "Full-day driver booking", hindiTitle = "पूरे दिन के लिए ड्राइवर", startingPrice = 999, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "driver-outstation", category = "driver", title = "Outstation driver booking", hindiTitle = "शहर से बाहर ड्राइवर", startingPrice = 1499, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "guide-city", category = "tourist_guide", title = "City sightseeing guide", hindiTitle = "शहर घूमने के लिए गाइड", startingPrice = 499, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "guide-language", category = "tourist_guide", title = "Language-specific private guide", hindiTitle = "भाषा के अनुसार निजी गाइड", startingPrice = 599, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "contractor-renovation", category = "contractor", title = "Home renovation and repair contract", hindiTitle = "घर का रिनोवेशन और मरम्मत", startingPrice = 999, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "contractor-civil", category = "contractor", title = "Civil construction and masonry", hindiTitle = "सिविल निर्माण और राजमिस्त्री काम", startingPrice = 999, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "contractor-waterproof", category = "contractor", title = "Roof and bathroom waterproofing", hindiTitle = "छत और बाथरूम वॉटरप्रूफिंग", startingPrice = 699, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "bike-local", category = "bike_taxi", title = "Local bike taxi ride", hindiTitle = "स्थानीय बाइक टैक्सी यात्रा", startingPrice = 49, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "bike-parcel", category = "bike_taxi", title = "Bike parcel pickup and drop", hindiTitle = "बाइक से पार्सल पिकअप और डिलीवरी", startingPrice = 49, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "kaam-dusting", category = "kaamkaaj_partner", title = "Dusting and home cleaning", hindiTitle = "डस्टिंग और घर की सफाई", startingPrice = 199, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "kaam-utensils", category = "kaamkaaj_partner", title = "Utensil washing", hindiTitle = "बर्तन धोना", startingPrice = 149, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "kaam-cooking", category = "kaamkaaj_partner", title = "Daily cooking and meal preparation", hindiTitle = "रोज खाना बनाना", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "kaam-laundry", category = "kaamkaaj_partner", title = "Laundry, folding and ironing", hindiTitle = "कपड़े धोना, तह और इस्त्री", startingPrice = 199, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "kaam-bathroom", category = "kaamkaaj_partner", title = "Bathroom and toilet cleaning", hindiTitle = "बाथरूम और टॉयलेट सफाई", startingPrice = 199, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "kaam-kitchen", category = "kaamkaaj_partner", title = "Kitchen cleaning", hindiTitle = "किचन की सफाई", startingPrice = 199, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "kaam-elder", category = "kaamkaaj_partner", title = "Non-medical daily assistance for elders", hindiTitle = "बुजुर्गों के रोजमर्रा कामों में मदद", startingPrice = 249, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "kaam-child", category = "kaamkaaj_partner", title = "Supervised child-minding assistance", hindiTitle = "बच्चों की सामान्य देखरेख में मदद", startingPrice = 249, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "carpenter-door", category = "carpenter", title = "Door, lock and hinge repair", hindiTitle = "दरवाजा, ताला और कब्जे की मरम्मत", startingPrice = 249, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "carpenter-furniture", category = "carpenter", title = "Furniture repair and assembly", hindiTitle = "फर्नीचर मरम्मत और फिटिंग", startingPrice = 299, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "carpenter-kitchen", category = "carpenter", title = "Modular kitchen and cabinet work", hindiTitle = "मॉड्यूलर किचन और कैबिनेट काम", startingPrice = 499, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "painter-interior", category = "painter", title = "Interior wall painting", hindiTitle = "घर के अंदर पेंटिंग", startingPrice = 599, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "painter-exterior", category = "painter", title = "Exterior wall painting", hindiTitle = "बाहरी दीवारों की पेंटिंग", startingPrice = 699, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "painter-polish", category = "painter", title = "Wood and metal painting / polish", hindiTitle = "लकड़ी और लोहे की पेंटिंग / पॉलिश", startingPrice = 399, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "gardener-lawn", category = "gardener", title = "Lawn mowing and garden maintenance", hindiTitle = "लॉन और बगीचे की देखभाल", startingPrice = 249, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "gardener-prune", category = "gardener", title = "Plant pruning and repotting", hindiTitle = "पौधों की कटाई और गमला बदलना", startingPrice = 199, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "pest-cockroach", category = "pest_control", title = "Cockroach and general pest treatment", hindiTitle = "कॉकरोच और सामान्य कीट नियंत्रण", startingPrice = 499, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "pest-termite", category = "pest_control", title = "Termite inspection and treatment", hindiTitle = "दीमक जांच और उपचार", startingPrice = 999, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "pest-mosquito", category = "pest_control", title = "Mosquito and bedbug treatment", hindiTitle = "मच्छर और खटमल नियंत्रण", startingPrice = 599, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "shift-local", category = "house_shifting", title = "Local home shifting", hindiTitle = "स्थानीय घर शिफ्टिंग", startingPrice = 999, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "shift-packing", category = "house_shifting", title = "Packing and unpacking", hindiTitle = "सामान पैकिंग और खोलना", startingPrice = 499, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "shift-office", category = "house_shifting", title = "Office and shop shifting", hindiTitle = "ऑफिस और दुकान शिफ्टिंग", startingPrice = 1499, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "car-wash-exterior", category = "car_wash", title = "Doorstep car washing", hindiTitle = "घर पर कार वॉश", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "car-wash-bike", category = "car_wash", title = "Bike and scooter washing", hindiTitle = "बाइक और स्कूटर वॉश", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "car-wash-interior", category = "car_wash", title = "Car interior deep cleaning", hindiTitle = "कार की अंदरूनी डीप क्लीनिंग", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "car-wash-detailing", category = "car_wash", title = "Car polishing and detailing", hindiTitle = "कार पॉलिशिंग और डिटेलिंग", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-shop-delivery", category = "transport", title = "Shop-to-home goods delivery", hindiTitle = "दुकान से घर सामान पहुँचाना", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-parcel", category = "transport", title = "Parcel and local delivery", hindiTitle = "पार्सल और लोकल डिलीवरी", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-three-wheeler", category = "transport", title = "E-rickshaw / three-wheeler goods", hindiTitle = "ई-रिक्शा / तीन पहिया माल वाहन", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-mini-pickup", category = "transport", title = "Mini pickup / Tata Ace", hindiTitle = "मिनी पिकअप / टाटा ऐस", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-tempo", category = "transport", title = "Tempo / small truck", hindiTitle = "टेंपो / छोटा ट्रक", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-house-shifting", category = "transport", title = "Room / house shifting vehicle", hindiTitle = "कमरा / घर शिफ्टिंग वाहन", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-large-truck", category = "transport", title = "Large truck / intercity goods", hindiTitle = "बड़ा ट्रक / शहरों के बीच सामान", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "car-wash-full-service", category = "car_wash", title = "Complete car wash", hindiTitle = "कार की पूरी धुलाई", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-small-parcel", category = "transport", title = "Small parcel and document delivery", hindiTitle = "छोटा पार्सल और दस्तावेज डिलीवरी", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-furniture-appliance", category = "transport", title = "Single furniture or appliance transport", hindiTitle = "एक फर्नीचर या उपकरण पहुँचाना", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-auto-loader", category = "transport", title = "Auto / three-wheeler goods transport", hindiTitle = "ऑटो / तीन पहिया माल वाहन", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-pickup", category = "transport", title = "Pickup / Tata Ace goods transport", hindiTitle = "पिकअप / टाटा ऐस से सामान ढुलाई", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-mini-truck", category = "transport", title = "Mini truck and house shifting transport", hindiTitle = "मिनी ट्रक से घर का सामान शिफ्ट करना", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-full-truck", category = "transport", title = "Large truck and intercity goods transport", hindiTitle = "बड़े ट्रक से शहरों के बीच सामान ढुलाई", startingPrice = 0, rating = 4.8, warrantyDays = 7),
            ServiceItem(id = "transport-office-shop-shifting", category = "transport", title = "Office and shop shifting transport", hindiTitle = "ऑफिस और दुकान का सामान शिफ्ट करना", startingPrice = 0, rating = 4.8, warrantyDays = 7)
        )
    )
    val services: StateFlow<List<ServiceItem>> = _services.asStateFlow()

    suspend fun getCustomerAvailablePartners(
        city: String, latitude: Double, longitude: Double
    ): List<CustomerAvailablePartner> {
        val user = auth.currentUser ?: throw SecurityException("Please sign in to find Channel Partners.")
        require(city.isNotBlank() && latitude.isFinite() && longitude.isFinite()) { "City and GPS location are required." }
        val token = user.getIdToken(true).await().token ?: throw SecurityException("Secure sign-in token unavailable.")
        val params = listOf("city" to city.trim(), "lat" to latitude.toString(), "lng" to longitude.toString())
            .joinToString("&") { (key, value) -> java.net.URLEncoder.encode(key, "UTF-8") + "=" + java.net.URLEncoder.encode(value, "UTF-8") }
        val body = withContext(Dispatchers.IO) {
            val connection = java.net.URL("${ApiConfig.BASE_URL}/api/customer/available-partners?$params").openConnection() as java.net.HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status !in 200..299) throw IllegalStateException(runCatching { org.json.JSONObject(response).optString("error") }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Channel Partners could not be loaded.")
                response
            } finally { connection.disconnect() }
        }
        val json = org.json.JSONObject(body)
        if (!json.optBoolean("success")) throw IllegalStateException(json.optString("error", "Channel Partners could not be loaded."))
        val rows = json.optJSONArray("partners") ?: org.json.JSONArray()
        return (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val categories = row.optJSONArray("categories") ?: org.json.JSONArray()
            CustomerAvailablePartner(
                id = row.optString("id"),
                name = row.optString("name", "Verified Channel Partner"),
                city = row.optString("city", city),
                categories = (0 until categories.length()).map { categories.optString(it) }.filter { it.isNotBlank() },
                rating = if (row.isNull("rating")) null else row.optDouble("rating"),
                completedJobs = row.optInt("completedJobs", 0),
                dispatchRadiusKm = row.optInt("dispatchRadiusKm", 5)
            ).takeIf { it.id.isNotBlank() && it.categories.isNotEmpty() }
        }
    }

    suspend fun getCustomerBookingQuote(
        serviceId: String, serviceCategory: String, billingUnit: String,
        quantity: Double, state: String, district: String, tehsil: String, city: String, date: String
    ): CustomerBookingQuote {
        val user = auth.currentUser ?: throw SecurityException("Please sign in before checking the local service rate.")
        val serverServiceId = when (serviceId) { "plumb-drain" -> "plumb-block"; "plumb-flush" -> "plumb-toilet"; else -> serviceId }
        val token = user.getIdToken(true).await().token ?: throw SecurityException("Secure sign-in token unavailable.")
        val params = listOf(
            "serviceId" to serverServiceId, "serviceCategory" to serviceCategory,
            "unit" to billingUnit, "quantity" to quantity.toString(), "state" to state,
            "district" to district, "tehsil" to tehsil, "city" to city, "date" to date
        ).joinToString("&") { (key, value) ->
            java.net.URLEncoder.encode(key, "UTF-8") + "=" + java.net.URLEncoder.encode(value, "UTF-8")
        }
        val body = withContext(Dispatchers.IO) {
            val connection = java.net.URL("${ApiConfig.BASE_URL}/api/rates/quote?$params")
                .openConnection() as java.net.HttpURLConnection
            try {
                connection.requestMethod = "GET"
                connection.setRequestProperty("Authorization", "Bearer $token")
                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status !in 200..299) {
                    val message = runCatching { org.json.JSONObject(response).optString("error") }.getOrNull()
                    throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Rate lookup failed (HTTP $status).")
                }
                response
            } finally { connection.disconnect() }
        }
        val json = org.json.JSONObject(body)
        if (!json.optBoolean("success")) throw IllegalStateException(json.optString("error", "Rate lookup failed."))
        val quote = json.optJSONObject("quote")
        val source = json.optJSONObject("source")
        return CustomerBookingQuote(
            quoteAvailable = json.optBoolean("quoteAvailable"),
            pricingStatus = if (json.optBoolean("quoteAvailable")) "fixed_rate" else "inspection_quote_required",
            serviceTitle = services.value.firstOrNull { it.id == serviceId }?.title ?: "Service",
            billingUnit = quote?.optString("unit", billingUnit) ?: billingUnit,
            quantity = quote?.optDouble("quantity", quantity) ?: quantity,
            minimum = quote?.optDouble("totalMinimum", 0.0) ?: 0.0,
            maximum = quote?.optDouble("totalMaximum", 0.0) ?: 0.0,
            materialsIncluded = quote?.optBoolean("materialsIncluded", false) ?: false,
            rateSourceName = source?.optString("name", "") ?: "",
            appliedAdjustmentPercent = quote?.optDouble("appliedAdjustmentPercent", 0.0) ?: 0.0
        )
    }


    suspend fun createBooking(
        serviceId: String,
        serviceTitle: String,
        category: String,
        city: String,
        customerAddress: String,
        scheduledDate: String,
        scheduledTimeSlot: String,
        state: String,
        district: String,
        tehsil: String,
        notes: String = "",
        quantity: Double = 1.0,
        customerLatitude: Double? = null,
        customerLongitude: Double? = null,
        paymentMethod: String = "cash",
        priceConsentAccepted: Boolean = false,
        acceptedQuoteMinimum: Double = 0.0,
        acceptedQuoteMaximum: Double = 0.0,
        preferredTechnicianUid: String,
        lineItems: List<Pair<String, Double>> = listOf(serviceId to quantity)
    ): Booking {
        val firebaseUser = auth.currentUser
            ?: throw SecurityException("Please sign in with your mobile number before creating a booking.")
        require(customerAddress.isNotBlank()) { "Please enter your complete service address." }
        require(scheduledDate.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) { "Date must be in YYYY-MM-DD format." }
        require(scheduledTimeSlot.isNotBlank()) { "Please select a service time slot." }
        require(quantity.isFinite() && quantity > 0.0 && quantity <= 100000.0) { "Please enter a valid service quantity." }
        require(paymentMethod in setOf("cash", "upi", "card", "netbanking")) { "Please choose a valid payment method." }
        require(preferredTechnicianUid.isNotBlank()) { "Please choose a Channel Partner first." }
        require(lineItems.isNotEmpty() && lineItems.size <= 20 && lineItems.all { it.first.isNotBlank() && it.second.isFinite() && it.second > 0.0 }) { "Please choose at least one valid work item." }

        // Keep Android's legacy service IDs compatible with the trusted server catalogue.
        val serverServiceId = when (serviceId) {
            "plumb-drain" -> "plumb-block"
            "plumb-flush" -> "plumb-toilet"
            else -> serviceId
        }
        val idToken = firebaseUser.getIdToken(true).await().token
            ?: throw SecurityException("Could not obtain a secure sign-in token.")

        val responseBody = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val connection = java.net.URL("${ApiConfig.BASE_URL}/api/bookings")
                .openConnection() as java.net.HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Authorization", "Bearer $idToken")
                val payload = org.json.JSONObject()
                    .put("serviceId", serverServiceId)
                    .put("preferredTechnicianUid", preferredTechnicianUid)
                    .put("lineItems", org.json.JSONArray().apply {
                        lineItems.forEach { (selectedId, selectedQuantity) ->
                            val canonicalId = when (selectedId) { "plumb-drain" -> "plumb-block"; "plumb-flush" -> "plumb-toilet"; else -> selectedId }
                            put(org.json.JSONObject().put("serviceId", canonicalId).put("quantity", selectedQuantity))
                        }
                    })
                    .put("scheduledDate", scheduledDate)
                    .put("scheduledTimeSlot", scheduledTimeSlot)
                    .put("paymentMethod", paymentMethod)
                    .put("city", city.trim())
                    .put("address", customerAddress.trim())
                    .put("serviceArea", org.json.JSONObject()
                        .put("state", state.trim())
                        .put("district", district.trim())
                        .put("tehsil", tehsil.trim()))
                    .put("notes", notes.trim())
                    .apply {
                        if (priceConsentAccepted) put("priceConsent", org.json.JSONObject()
                            .put("accepted", true)
                            .put("quoteMinimum", acceptedQuoteMinimum)
                            .put("quoteMaximum", acceptedQuoteMaximum))
                    }
                if (customerLatitude != null && customerLongitude != null) {
                    payload.put("customerLocation", org.json.JSONObject()
                        .put("latitude", customerLatitude)
                        .put("longitude", customerLongitude))
                }
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (status !in 200..299) {
                    val message = runCatching {
                        val errorJson = org.json.JSONObject(body)
                        val base = errorJson.optString("error")
                        val fields = errorJson.optJSONArray("invalidFields")
                        val details = if (fields != null && fields.length() > 0) {
                            (0 until fields.length()).joinToString(", ") { fields.optString(it) }
                        } else ""
                        if (details.isNotBlank()) "$base ($details)" else base
                    }.getOrNull()
                    throw IllegalStateException(message?.takeIf { it.isNotBlank() }
                        ?: "Secure booking service returned HTTP $status.")
                }
                body
            } finally {
                connection.disconnect()
            }
        }

        val result = org.json.JSONObject(responseBody)
        val bookingId = result.optString("bookingId")
        if (!result.optBoolean("success") || bookingId.isBlank()) {
            throw IllegalStateException("Server did not confirm the booking. Please retry.")
        }

        // Do not perform a second Firestore read after the server has created the booking:
        // a profile-read failure must not make the customer retry and create a duplicate booking.
        val newBooking = Booking(
            id = bookingId,
            serviceTitle = serviceTitle,
            category = category,
            customerName = firebaseUser.displayName ?: "KamXApp Customer",
            customerAddress = customerAddress.trim(),
            status = "requested",
            technicianName = null,
            startOtp = "",
            price = 0,
            totalAmount = 0,
            technicianPayout = 0,
            adminCommission = 0,
            paymentStatus = "pending",
            escrowStatus = "not_funded"
        )
        // The Firestore listener remains the source of the server-calculated price and booking state.
        _bookings.value = listOf(newBooking) + _bookings.value
        return newBooking
    }

    private val _partnerDispatchRadiusKm = MutableStateFlow(5)
    val partnerDispatchRadiusKm: StateFlow<Int> = _partnerDispatchRadiusKm.asStateFlow()

    fun loadPartnerDispatchSettings() {
        val user = auth.currentUser ?: return
        viewModelScope.launch {
            runCatching {
                val token = user.getIdToken(true).await().token ?: error("Secure sign-in token unavailable.")
                withContext(Dispatchers.IO) {
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/partners/dispatch-settings")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "GET"
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        if (status !in 200..299) error("Partner settings load failed (HTTP $status).")
                        org.json.JSONObject(body).optInt("dispatchRadiusKm", 5)
                    } finally {
                        connection.disconnect()
                    }
                }
            }.onSuccess { radius ->
                if (radius in listOf(1, 3, 5, 10, 15)) _partnerDispatchRadiusKm.value = radius
            }
        }
    }

    fun savePartnerDispatchSettings(radiusKm: Int, latitude: Double, longitude: Double) {
        val user = auth.currentUser ?: run {
            _partnerJobsStatus.value = "पहले sign in करें."
            return
        }
        if (radiusKm !in listOf(1, 3, 5, 10, 15) ||
            !latitude.isFinite() || latitude !in -90.0..90.0 ||
            !longitude.isFinite() || longitude !in -180.0..180.0) {
            _partnerJobsStatus.value = "दूरी या GPS location सही नहीं है."
            return
        }
        viewModelScope.launch {
            try {
                val token = user.getIdToken(true).await().token
                    ?: error("Secure sign-in token unavailable.")
                val payload = org.json.JSONObject()
                    .put("dispatchRadiusKm", radiusKm)
                    .put("dispatchLocation", org.json.JSONObject()
                        .put("latitude", latitude)
                        .put("longitude", longitude))
                val message = withContext(Dispatchers.IO) {
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/partners/dispatch-settings")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "PUT"
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        connection.doOutput = true
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.setRequestProperty("Content-Type", "application/json")
                        connection.outputStream.use {
                            it.write(payload.toString().toByteArray(Charsets.UTF_8))
                        }
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val result = org.json.JSONObject(body)
                        if (status !in 200..299 || !result.optBoolean("success")) {
                            error(result.optString("error").ifBlank { "Settings save failed (HTTP $status)." })
                        }
                        "आपकी $radiusKm km booking distance और GPS location सेव हो गई."
                    } finally {
                        connection.disconnect()
                    }
                }
                _partnerDispatchRadiusKm.value = radiusKm
                _partnerJobsStatus.value = message
                refreshPartnerJobs()
            } catch (error: Exception) {
                _partnerJobsStatus.value = error.localizedMessage ?: "दूरी सेटिंग सेव नहीं हुई."
            }
        }
    }

    fun refreshPartnerJobs(loadMore: Boolean = false) {
        val user = auth.currentUser
        if (user == null) {
            _partnerJobs.value = emptyList()
            _partnerJobsStatus.value = "Available jobs देखने के लिए पहले sign in करें."
            return
        }
        val cursor = if (loadMore) _partnerJobsCursor.value else null
        if (!loadMore) {
            _partnerJobs.value = emptyList()
            _partnerJobsCursor.value = null
            _partnerJobsHasMore.value = false
        }
        _partnerJobsStatus.value = if (loadMore) "और काम लोड हो रहे हैं..." else "Available jobs लोड हो रहे हैं..."
        viewModelScope.launch {
            try {
                val token = user.getIdToken(true).await().token
                    ?: throw SecurityException("Secure sign-in token unavailable.")
                val body = withContext(Dispatchers.IO) {
                    val cursorQuery = cursor?.let { "?cursor=" + java.net.URLEncoder.encode(it, "UTF-8") }.orEmpty()
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/partners/bookings$cursorQuery")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "GET"
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.setRequestProperty("Accept", "application/json")
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        if (status !in 200..299) {
                            val message = runCatching { org.json.JSONObject(response).optString("error") }.getOrNull()
                            throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Job feed returned HTTP $status.")
                        }
                        response
                    } finally {
                        connection.disconnect()
                    }
                }
                val json = org.json.JSONObject(body)
                if (!json.optBoolean("success")) throw IllegalStateException("Server did not confirm the job feed.")
                _partnerJobsCursor.value = json.optString("nextCursor").takeIf { it.isNotBlank() && it != "null" }
                _partnerJobsHasMore.value = json.optBoolean("hasMore")
                val items = json.optJSONArray("bookings")
                val assignedItems = json.optJSONArray("assignedBookings")
                val jobs = buildList {
                    if (items != null) for (index in 0 until items.length()) {
                        val item = items.optJSONObject(index) ?: continue
                        val id = item.optString("id")
                        if (id.isBlank()) continue
                        add(PartnerJob(
                            id = id,
                            serviceTitle = item.optString("serviceTitle", "Service request"),
                            category = item.optString("category", ""),
                            customerName = item.optString("customerName", "Customer"),
                            customerPhone = item.optString("customerPhone", ""),
                            customerAddress = item.optString("customerAddress", ""),
                            city = item.optString("city", ""),
                            pincode = item.optString("pincode", ""),
                            state = item.optString("state", ""),
                            district = item.optString("district", ""),
                            tehsil = item.optString("tehsil", ""),
                            scheduledDate = item.optString("scheduledDate", ""),
                            scheduledTimeSlot = item.optString("scheduledTimeSlot", ""),
                            paymentMethod = item.optString("paymentMethod", ""),
                            paymentStatus = item.optString("paymentStatus", "pending"),
                            pricingStatus = item.optString("pricingStatus", ""),
                            notes = item.optString("notes", ""),
                            quoteMinimum = item.optJSONObject("quoteRange")?.optDouble("minimum", 0.0) ?: 0.0,
                            quoteMaximum = item.optJSONObject("quoteRange")?.optDouble("maximum", 0.0) ?: 0.0,
                            acceptedAt = item.optString("acceptedAt", ""),
                            serviceDeadline = item.optString("serviceDeadline", ""),
                            price = item.optInt("price", 0),
                            totalAmount = item.optInt("totalAmount", 0),
                            status = "requested",
                            lineItems = item.optJSONArray("lineItems")?.let { rows ->
                                (0 until rows.length()).mapNotNull { rowIndex ->
                                    rows.optJSONObject(rowIndex)?.let { row ->
                                        PartnerJobLineItem(
                                            serviceTitle = row.optString("serviceTitle", "Service item"),
                                            quantity = row.optDouble("quantity", 0.0),
                                            billingUnit = row.optString("billingUnit", ""),
                                            unitRateMinimum = row.optDouble("unitRateMinimum", 0.0),
                                            unitRateMaximum = row.optDouble("unitRateMaximum", 0.0),
                                            lineTotalMinimum = row.optDouble("lineTotalMinimum", 0.0),
                                            lineTotalMaximum = row.optDouble("lineTotalMaximum", 0.0),
                                            appliedAdjustmentPercent = row.optDouble("appliedAdjustmentPercent", 0.0)
                                        )
                                    }
                                }
                            } ?: emptyList()
                        ))
                    }
                    if (assignedItems != null) for (index in 0 until assignedItems.length()) {
                        val item = assignedItems.optJSONObject(index) ?: continue
                        val id = item.optString("id")
                        if (id.isBlank()) continue
                        add(PartnerJob(
                            id = id,
                            serviceTitle = item.optString("serviceTitle", "Service request"),
                            category = item.optString("category", ""),
                            customerName = item.optString("customerName", "Customer"),
                            customerPhone = item.optString("customerPhone", ""),
                            customerAddress = item.optString("customerAddress", ""),
                            city = item.optString("city", ""),
                            pincode = item.optString("pincode", ""),
                            state = item.optString("state", ""),
                            district = item.optString("district", ""),
                            tehsil = item.optString("tehsil", ""),
                            scheduledDate = item.optString("scheduledDate", ""),
                            scheduledTimeSlot = item.optString("scheduledTimeSlot", ""),
                            paymentMethod = item.optString("paymentMethod", ""),
                            paymentStatus = item.optString("paymentStatus", "pending"),
                            pricingStatus = item.optString("pricingStatus", ""),
                            notes = item.optString("notes", ""),
                            quoteMinimum = item.optJSONObject("quoteRange")?.optDouble("minimum", 0.0) ?: 0.0,
                            quoteMaximum = item.optJSONObject("quoteRange")?.optDouble("maximum", 0.0) ?: 0.0,
                            acceptedAt = item.optString("acceptedAt", ""),
                            serviceDeadline = item.optString("serviceDeadline", ""),
                            price = item.optInt("price", 0),
                            totalAmount = item.optInt("totalAmount", 0),
                            status = item.optString("status", "assigned"),
                            lineItems = item.optJSONArray("lineItems")?.let { rows ->
                                (0 until rows.length()).mapNotNull { rowIndex ->
                                    rows.optJSONObject(rowIndex)?.let { row ->
                                        PartnerJobLineItem(
                                            serviceTitle = row.optString("serviceTitle", "Service item"),
                                            quantity = row.optDouble("quantity", 0.0),
                                            billingUnit = row.optString("billingUnit", ""),
                                            unitRateMinimum = row.optDouble("unitRateMinimum", 0.0),
                                            unitRateMaximum = row.optDouble("unitRateMaximum", 0.0),
                                            lineTotalMinimum = row.optDouble("lineTotalMinimum", 0.0),
                                            lineTotalMaximum = row.optDouble("lineTotalMaximum", 0.0),
                                            appliedAdjustmentPercent = row.optDouble("appliedAdjustmentPercent", 0.0)
                                        )
                                    }
                                }
                            } ?: emptyList()
                        ))
                    }
                }
                _partnerJobs.value = if (loadMore) {
                    (_partnerJobs.value + jobs).distinctBy { it.id }
                } else {
                    jobs.distinctBy { it.id }
                }
                val availableCount = _partnerJobs.value.count { it.status == "requested" }
                val assignedCount = _partnerJobs.value.size - availableCount
                _partnerJobsStatus.value = "$availableCount नए काम · $assignedCount पहले से assigned काम."
            } catch (error: Exception) {
                if (!loadMore) _partnerJobs.value = emptyList()
                _partnerJobsStatus.value = error.localizedMessage ?: "Available jobs लोड नहीं हो सके."
            }
        }
    }

    fun loadMorePartnerJobs() {
        if (_partnerJobsHasMore.value) refreshPartnerJobs(loadMore = true)
    }

    /** Accepts a requested job through the authenticated, server-side atomic claim endpoint. */
    fun acceptPartnerJob(bookingId: String, onFinished: () -> Unit = {}) {
        val user = auth.currentUser
        if (user == null) {
            _partnerJobsStatus.value = "Booking accept karne ke liye pehle sign in karein."
            onFinished()
            return
        }
        viewModelScope.launch {
            try {
                val token = user.getIdToken(true).await().token
                    ?: throw SecurityException("Secure sign-in token unavailable.")
                val responseBody = withContext(Dispatchers.IO) {
                    val encodedId = java.net.URLEncoder.encode(bookingId, "UTF-8")
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/partners/bookings/$encodedId/accept")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "POST"
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        connection.doOutput = true
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.setRequestProperty("Content-Type", "application/json")
                        connection.outputStream.use { it.write("{}".toByteArray(Charsets.UTF_8)) }
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        if (status !in 200..299) {
                            val message = runCatching { org.json.JSONObject(body).optString("error") }.getOrNull()
                            throw IllegalStateException(message?.takeIf { it.isNotBlank() }
                                ?: "Job acceptance failed (HTTP $status).")
                        }
                        body
                    } finally {
                        connection.disconnect()
                    }
                }
                val result = org.json.JSONObject(responseBody)
                if (!result.optBoolean("success") || result.optString("status") != "assigned") {
                    throw IllegalStateException("Server did not confirm job assignment.")
                }
                _partnerJobsStatus.value = "काम स्वीकार हो गया। 1 घंटे की service SLA शुरू हो गई है."
                refreshPartnerJobs()
            } catch (error: Exception) {
                _partnerJobsStatus.value = error.localizedMessage ?: "काम स्वीकार नहीं हो सका. दोबारा कोशिश करें."
                refreshPartnerJobs()
            } finally {
                onFinished()
            }
        }
    }

    fun loadCustomerStartOtp(bookingId: String) {
        val user = auth.currentUser
        if (user == null) {
            _customerStartOtpStatus.value = _customerStartOtpStatus.value + (bookingId to "पहले sign in करें.")
            return
        }
        _customerStartOtpStatus.value = _customerStartOtpStatus.value + (bookingId to "OTP लोड हो रहा है...")
        viewModelScope.launch {
            runCatching {
                val token = user.getIdToken(true).await().token ?: error("Secure sign-in token unavailable.")
                withContext(Dispatchers.IO) {
                    val encodedId = java.net.URLEncoder.encode(bookingId, "UTF-8")
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/customer/bookings/$encodedId/start-otp")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "GET"
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val json = org.json.JSONObject(body)
                        if (status !in 200..299 || !json.optBoolean("success")) error(json.optString("error").ifBlank { "OTP अभी उपलब्ध नहीं है." })
                        json.optString("startOtp")
                    } finally { connection.disconnect() }
                }
            }.onSuccess { otp ->
                if (otp.length == 6 && otp.all { it in '0'..'9' }) {
                    _customerStartOtps.value = _customerStartOtps.value + (bookingId to otp)
                    _customerStartOtpStatus.value = _customerStartOtpStatus.value + (bookingId to "OTP उपलब्ध है")
                } else {
                    _customerStartOtps.value = _customerStartOtps.value - bookingId
                    _customerStartOtpStatus.value = _customerStartOtpStatus.value + (bookingId to "सर्वर से सही 6-digit OTP नहीं मिला.")
                }
            }.onFailure { error ->
                _customerStartOtps.value = _customerStartOtps.value - bookingId
                _customerStartOtpStatus.value = _customerStartOtpStatus.value + (bookingId to (error.localizedMessage ?: "OTP लोड नहीं हो सका."))
            }
        }
    }

    fun verifyStartOtp(bookingId: String, enteredOtp: String, onResult: (Boolean, String) -> Unit) {
        if (enteredOtp.length != 6 || !enteredOtp.all { it in '0'..'9' }) {
            onResult(false, "कृपया ग्राहक से मिला 6 अंकों का OTP दर्ज करें.")
            return
        }
        val user = auth.currentUser
        if (user == null) { onResult(false, "पहले sign in करें."); return }
        viewModelScope.launch {
            runCatching {
                val token = user.getIdToken(true).await().token ?: error("Secure sign-in token unavailable.")
                withContext(Dispatchers.IO) {
                    val encodedId = java.net.URLEncoder.encode(bookingId, "UTF-8")
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/partners/bookings/$encodedId/start")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "POST"
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        connection.doOutput = true
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.setRequestProperty("Content-Type", "application/json")
                        connection.outputStream.use { it.write(org.json.JSONObject().put("otp", enteredOtp).toString().toByteArray(Charsets.UTF_8)) }
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val json = org.json.JSONObject(body)
                        if (status !in 200..299 || !json.optBoolean("success")) error(json.optString("error").ifBlank { "OTP verification failed." })
                        true
                    } finally { connection.disconnect() }
                }
            }.onSuccess {
                _firestoreSyncStatus.value = "OTP verified. Service started."
                refreshPartnerJobs()
                onResult(true, "OTP सही है। काम शुरू हो गया.")
            }.onFailure { error ->
                _firestoreSyncStatus.value = error.localizedMessage ?: "OTP verification failed."
                onResult(false, error.localizedMessage ?: "OTP verification failed.")
            }
        }
    }

    fun completeJob(bookingId: String, onResult: (Boolean, String) -> Unit = { _, _ -> }) {
        val user = auth.currentUser
        if (user == null) { onResult(false, "पहले sign in करें."); return }
        viewModelScope.launch {
            runCatching {
                val token = user.getIdToken(true).await().token ?: error("Secure sign-in token unavailable.")
                withContext(Dispatchers.IO) {
                    val encodedId = java.net.URLEncoder.encode(bookingId, "UTF-8")
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/partners/bookings/$encodedId/complete")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "POST"
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        connection.doOutput = true
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.setRequestProperty("Content-Type", "application/json")
                        connection.outputStream.use { it.write("{}".toByteArray(Charsets.UTF_8)) }
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val json = org.json.JSONObject(body)
                        if (status !in 200..299 || !json.optBoolean("success")) error(json.optString("error").ifBlank { "Completion failed." })
                        json.optString("message", "Service completion recorded.")
                    } finally { connection.disconnect() }
                }
            }.onSuccess { message ->
                _firestoreSyncStatus.value = message
                refreshPartnerJobs()
                onResult(true, message)
            }.onFailure { error ->
                _firestoreSyncStatus.value = error.localizedMessage ?: "Completion failed."
                onResult(false, error.localizedMessage ?: "Completion failed.")
            }
        }
    }

    fun submitBookingSafetyReport(
        bookingId: String,
        incidentType: String = "safety_concern",
        message: String = "",
        onResult: (Boolean, String) -> Unit
    ) {
        val user = auth.currentUser
        if (user == null) { onResult(false, "कृपया verified mobile number से फिर sign in करें."); return }
        if (!bookingId.matches(Regex("[A-Za-z0-9_-]{8,150}"))) { onResult(false, "Booking ID सही नहीं है."); return }
        if (incidentType !in setOf("safety_concern", "medical_emergency", "harassment", "other") || message.length > 500) {
            onResult(false, "Report details सही नहीं हैं."); return
        }
        viewModelScope.launch {
            runCatching {
                val token = user.getIdToken(true).await().token ?: error("Secure sign-in token unavailable.")
                withContext(Dispatchers.IO) {
                    val encodedId = java.net.URLEncoder.encode(bookingId, "UTF-8")
                    val payload = org.json.JSONObject()
                        .put("requestId", java.util.UUID.randomUUID().toString())
                        .put("incidentType", incidentType)
                        .put("message", message.trim())
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/bookings/$encodedId/sos")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "POST"
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        connection.doOutput = true
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.setRequestProperty("Content-Type", "application/json")
                        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val json = org.json.JSONObject(body)
                        if (status !in 200..299 || !json.optBoolean("success")) {
                            error(json.optString("error").ifBlank { "Safety report save नहीं हो सका (HTTP $status)." })
                        }
                        when (json.optString("adminSmsStatus")) {
                            "sent" -> "Safety report save हो गई। Twilio ने KamXApp Admin SMS request स्वीकार की है; handset delivery की गारंटी नहीं है। यह emergency dispatch नहीं है। तत्काल खतरे में 112 call करें।"
                            "failed" -> "Safety report save हो गई, लेकिन Admin SMS नहीं भेजा जा सका। तत्काल खतरे में 112 call करें।"
                            else -> "Safety report save हो गई। Admin SMS configure नहीं है। तत्काल खतरे में 112 call करें।"
                        }
                    } finally { connection.disconnect() }
                }
            }.onSuccess { result -> onResult(true, result) }
                .onFailure { error -> onResult(false, error.localizedMessage ?: "SOS report save नहीं हो सकी. तुरंत खतरे में 112 call करें.") }
        }
    }

    fun updatePartnerLiveLocation(latitude: Double, longitude: Double, accuracyMeters: Float? = null) {
        val user = auth.currentUser ?: run {
            _partnerLocationStatus.value = "Live location भेजने के लिए पहले sign in करें."
            return
        }
        if (!latitude.isFinite() || latitude !in -90.0..90.0 || !longitude.isFinite() || longitude !in -180.0..180.0 ||
            (accuracyMeters != null && (!accuracyMeters.isFinite() || accuracyMeters < 0f || accuracyMeters > 1000f))) {
            _partnerLocationStatus.value = "GPS coordinates सही नहीं हैं."
            return
        }
        viewModelScope.launch {
            runCatching {
                val token = user.getIdToken(true).await().token ?: error("Secure sign-in token unavailable.")
                withContext(Dispatchers.IO) {
                    val payload = org.json.JSONObject()
                        .put("shareLocation", true)
                        .put("latitude", latitude)
                        .put("longitude", longitude)
                    if (accuracyMeters != null) payload.put("accuracyMeters", accuracyMeters.toDouble())
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/partners/location")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "POST"
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        connection.doOutput = true
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.setRequestProperty("Content-Type", "application/json")
                        connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val json = org.json.JSONObject(body)
                        if (status !in 200..299 || !json.optBoolean("success")) {
                            error(json.optString("error").ifBlank { "Live location update failed (HTTP $status)." })
                        }
                        json.optInt("updatedBookings", 0)
                    } finally { connection.disconnect() }
                }
            }.onSuccess { count ->
                _partnerLocationStatus.value = "Live location customer के साथ साझा है ($count active booking)."
            }.onFailure { error ->
                _partnerLocationStatus.value = error.localizedMessage ?: "Live location update नहीं हो सका."
            }
        }
    }

    fun refreshCustomerPartnerLocation(bookingId: String) {
        val user = auth.currentUser ?: return
        if (!bookingId.matches(Regex("[A-Za-z0-9_-]{1,150}"))) return
        viewModelScope.launch {
            runCatching {
                val token = user.getIdToken(true).await().token ?: error("Secure sign-in token unavailable.")
                withContext(Dispatchers.IO) {
                    val encodedId = java.net.URLEncoder.encode(bookingId, "UTF-8")
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/customer/bookings/$encodedId/partner-location")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "GET"
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val json = org.json.JSONObject(body)
                        if (status !in 200..299 || !json.optBoolean("success")) {
                            error(json.optString("error").ifBlank { "Partner location unavailable (HTTP $status)." })
                        }
                        if (!json.optBoolean("available")) return@withContext null
                        val point = json.optJSONObject("location") ?: return@withContext null
                        PartnerLiveLocation(
                            latitude = point.getDouble("latitude"),
                            longitude = point.getDouble("longitude"),
                            accuracyMeters = if (point.has("accuracyMeters")) point.optDouble("accuracyMeters") else null,
                            updatedAt = point.optString("updatedAt"),
                            ageSeconds = json.optInt("ageSeconds", 0)
                        )
                    } finally { connection.disconnect() }
                }
            }.onSuccess { location ->
                _partnerLiveLocations.value = if (location == null) _partnerLiveLocations.value - bookingId
                    else _partnerLiveLocations.value + (bookingId to location)
            }.onFailure {
                _partnerLiveLocations.value = _partnerLiveLocations.value - bookingId
            }
        }
    }

    fun stopPartnerLiveLocation() {
        val user = auth.currentUser ?: run {
            _partnerLocationStatus.value = "पहले sign in करें."
            return
        }
        viewModelScope.launch {
            runCatching {
                val token = user.getIdToken(true).await().token ?: error("Secure sign-in token unavailable.")
                withContext(Dispatchers.IO) {
                    val connection = java.net.URL("${ApiConfig.BASE_URL}/api/partners/location")
                        .openConnection() as java.net.HttpURLConnection
                    try {
                        connection.requestMethod = "POST"
                        connection.connectTimeout = 15000
                        connection.readTimeout = 20000
                        connection.doOutput = true
                        connection.setRequestProperty("Authorization", "Bearer $token")
                        connection.setRequestProperty("Content-Type", "application/json")
                        connection.outputStream.use { it.write(org.json.JSONObject().put("shareLocation", false).toString().toByteArray(Charsets.UTF_8)) }
                        val status = connection.responseCode
                        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                        val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val json = org.json.JSONObject(body)
                        if (status !in 200..299 || !json.optBoolean("success")) error(json.optString("error").ifBlank { "Stop sharing failed." })
                    } finally { connection.disconnect() }
                }
            }.onSuccess {
                _partnerLocationStatus.value = "Live location sharing बंद है; saved live pins साफ कर दिए गए."
            }.onFailure { error ->
                _partnerLocationStatus.value = error.localizedMessage ?: "Location sharing बंद नहीं हो सका."
            }
        }
    }

    fun requestTechnicianPayout(techId: String, techName: String, amount: Int, upiId: String) {
        // Deliberately fail closed: a client must not create a payout or debit a
        // wallet without the trusted backend ledger and payment-provider workflow.
        _firestoreSyncStatus.value = "Payouts unavailable: secure payment backend is not configured."
    }

    fun triggerFirestoreSync() {
        _firestoreSyncStatus.value = "Checking Firestore connection..."
        viewModelScope.launch {
            val startedAt = System.nanoTime()
            try {
                firestore.collection("_quickfix_health").document("ping").get().await()
                val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
                _firestoreSyncStatus.value = "Firestore reachable (" + elapsedMs + "ms)."
            } catch (error: Exception) {
                val reason = error.localizedMessage ?: "Unknown connection or permission error"
                _firestoreSyncStatus.value = "Firestore check failed: " + reason
            }
        }
    }
}
