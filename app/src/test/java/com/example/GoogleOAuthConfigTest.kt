package com.example

import com.example.utils.GoogleOAuthConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleOAuthConfigTest {

    @Test
    fun validatesProperGoogleWebClientIdFormat() {
        assertTrue(
            GoogleOAuthConfig.isValidWebClientId(
                "967255969170-abc123def456.apps.googleusercontent.com"
            )
        )
        assertTrue(
            GoogleOAuthConfig.isValidWebClientId(
                "  967255969170-xyz_789.apps.googleusercontent.com  "
            )
        )
    }

    @Test
    fun rejectsInvalidWebClientIds() {
        assertFalse(GoogleOAuthConfig.isValidWebClientId(""))
        assertFalse(GoogleOAuthConfig.isValidWebClientId("   "))
        assertFalse(GoogleOAuthConfig.isValidWebClientId("short.apps.googleusercontent.com"))
        assertFalse(GoogleOAuthConfig.isValidWebClientId("967255969170-abc123.example.com"))
        assertFalse(GoogleOAuthConfig.isValidWebClientId("967255969170 abc123.apps.googleusercontent.com"))
    }
}

