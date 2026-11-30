package com.kamxapp.app.data.model

enum class UserRole {
    CUSTOMER,
    CHANNEL_PARTNER,
    // Legacy role retained so existing TECHNICIAN profiles continue to sign in.
    TECHNICIAN,
    ADMIN
}

data class User(
    val uid: String = "",
    val quickFixId: String = "",
    val phoneNumber: String = "",
    val displayName: String = "",
    val email: String = "",
    val role: UserRole = UserRole.CUSTOMER,
    // One Firebase identity may have both Customer and Channel Partner access.
    val roles: List<String> = emptyList(),
    // Set only when the user explicitly selected Partner Registration before OTP.
    val isPartnerRegistration: Boolean = false,
    val address: String = "",
    val city: String = "Bengaluru",
    val pincode: String = "560034",
    // Partner specific
    val trades: List<String> = emptyList(), // "electrician", "plumber"
    val experienceYears: Int = 0,
    val kycDocType: String = "",
    val kycDocNumber: String = "",
    val qualificationType: String = "ITI Trade Certificate", // "ITI Trade Certificate", "Skill India / NSDC Certified", "State Wireman/Plumber License", "Govt Polytechnic Diploma"
    val qualificationRegNumber: String = "",
    val qualificationInstitute: String = "",
    val approvalStatus: String = "pending_audit", // "approved", "pending_audit", "rejected"
    val rejectionReason: String? = null,
    val isVerified: Boolean = false,
    val isOnline: Boolean = false,
    val isSuspended: Boolean = false,
    val serviceArea: Map<String, String> = emptyMap(),
    val dispatchRadiusKm: Int = 5,
    val upiId: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

sealed class AuthState {
    object Idle : AuthState()
    object Loading : AuthState()
    data class OtpSent(val verificationId: String, val phoneNumber: String) : AuthState()
    data class Authenticated(val user: User) : AuthState()
    data class Error(val message: String) : AuthState()
}
