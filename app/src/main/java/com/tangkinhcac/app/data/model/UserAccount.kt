package com.tangkinhcac.app.data.model

data class UserAccount(
    val id: Long,
    val fullName: String,
    val username: String,
    // Accounts created through Google or Facebook may have none of these three.
    val birthDate: String?,
    val phoneNumber: String?,
    val email: String?,
    val role: String,
    val isVip: Boolean,
    val avatarUrl: String? = null,
    val coverUrl: String? = null,
)
