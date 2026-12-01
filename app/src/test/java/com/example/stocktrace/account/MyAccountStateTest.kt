package com.example.stocktrace.account

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MyAccountStateTest {
    @Test fun onlyConfiguredIdleGuestsCanStartGoogleLogin() {
        val guest = MyAccountState(signedIn = false)

        assertTrue(guest.loginEnabled)
        assertFalse(guest.copy(signingIn = true).loginEnabled)
        assertFalse(guest.copy(configured = false).loginEnabled)
        assertFalse(guest.copy(signedIn = true).loginEnabled)
        assertTrue(guest.copy(error = "로그인 실패").loginEnabled)
    }
}
