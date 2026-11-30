package com.example.stocktrace.backend.rankings

import com.google.auth.oauth2.AccessToken
import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import java.util.Date

internal object FirebaseViewer {
    private val auth by lazy {
        val project = requireNotNull(System.getenv("GOOGLE_CLOUD_PROJECT")).also { require(it.isNotBlank()) }
        val emulator = System.getenv("FIREBASE_AUTH_EMULATOR_HOST")
        val credentials = if (emulator == null) GoogleCredentials.getApplicationDefault() else {
            require(project.startsWith("demo-") && emulator.matches(Regex("127\\.0\\.0\\.1:[0-9]+")))
            GoogleCredentials.create(AccessToken("owner", Date(Long.MAX_VALUE)))
        }
        val options = FirebaseOptions.builder().setProjectId(project).setCredentials(credentials).build()
        FirebaseAuth.getInstance(FirebaseApp.initializeApp(options, "stock-views"))
    }

    fun account(token: String): String? {
        val decoded = try { auth.verifyIdToken(token) } catch (e: FirebaseAuthException) {
            if (e.authErrorCode?.name in setOf("INVALID_ID_TOKEN", "EXPIRED_ID_TOKEN", "REVOKED_ID_TOKEN")) return null
            throw e
        }
        val provider = (decoded.claims["firebase"] as? Map<*, *>)?.get("sign_in_provider") as? String
        return decoded.uid.takeIf { !provider.isNullOrBlank() && provider != "anonymous" }
    }
}
