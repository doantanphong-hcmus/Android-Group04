package com.tangkinhcac.app.data.local.auth

interface AuthTokenStore {
    val token: String?

    var accountId: Long?

    fun save(token: String): Boolean

    fun clear()
}
