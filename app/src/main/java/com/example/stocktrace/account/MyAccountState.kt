package com.example.stocktrace.account

internal data class MyAccountState(
    val signedIn: Boolean,
    val displayName: String? = null,
    val email: String? = null,
    val photoUrl: String? = null,
    val signingIn: Boolean = false,
    val configured: Boolean = true,
    val error: String? = null
) {
    val loginEnabled: Boolean get() = configured && !signedIn && !signingIn
}
