package com.example.auth

import android.content.Context
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.google.firebase.FirebaseApp

/**
 * Resolves the Firebase-generated Web Client ID dynamically from resources so
 * zero OAuth client IDs are ever hardcoded in Kotlin source code.
 */
fun resolveDefaultWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier(
        "default_web_client_id",
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId).trim() }
        .getOrNull()
        ?.takeIf { it.isNotBlank() && it != "null" }
}

/**
 * Returns true only when FirebaseApp has been initialized (e.g. from google-services.json).
 * Never crashes in standalone builds where google-services.json is absent.
 */
fun isFirebaseReady(context: Context): Boolean {
    return try {
        val ready = FirebaseApp.getApps(context.applicationContext).isNotEmpty() ||
            runCatching { FirebaseApp.initializeApp(context.applicationContext) != null }.getOrDefault(false)
        ready
    } catch (e: Throwable) {
        DiagnosticLogger.log(
            DiagnosticCategory.AUTH,
            "Firebase availability check failed: ${e.javaClass.simpleName}: ${e.message}"
        )
        false
    }
}

/**
 * Returns true only when both FirebaseApp and default_web_client_id are available
 * for Google Sign-In via Credential Manager.
 */
fun isGoogleSignInConfigured(context: Context): Boolean {
    return isFirebaseReady(context) && resolveDefaultWebClientId(context) != null
}
