package com.example.auth

import android.content.Context
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.google.firebase.FirebaseApp

data class FirebaseDiagState(
    val hasGoogleAppId: Boolean,
    val hasWebClientId: Boolean,
    val firebaseAppsCount: Int,
    val firebaseReady: Boolean,
    val googleSignInReady: Boolean,
    val reason: String
)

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

private fun resolveGoogleAppId(context: Context): String? {
    val resId = context.resources.getIdentifier(
        "google_app_id",
        "string",
        context.packageName
    )
    if (resId == 0) return null
    return runCatching { context.getString(resId).trim() }
        .getOrNull()
        ?.takeIf { it.isNotBlank() && it != "null" }
}

/**
 * Inspects exact Firebase & Google Sign-In readiness so diagnostic logs clearly pinpoint
 * missing google-services.json resources vs missing default_web_client_id vs init errors.
 */
fun diagnoseFirebaseState(context: Context): FirebaseDiagState {
    val appCtx = context.applicationContext
    val hasAppId = resolveGoogleAppId(appCtx) != null
    val hasWebClientId = resolveDefaultWebClientId(appCtx) != null
    var initError: String? = null
    val appsCount = try {
        val existing = FirebaseApp.getApps(appCtx)
        if (existing.isEmpty()) {
            FirebaseApp.initializeApp(appCtx)
        }
        FirebaseApp.getApps(appCtx).size
    } catch (e: Throwable) {
        initError = "${e.javaClass.simpleName}: ${e.message}"
        runCatching { FirebaseApp.getApps(appCtx).size }.getOrDefault(0)
    }
    val ready = appsCount > 0
    val reason = when {
        ready && hasWebClientId -> "OK (google_app_id & default_web_client_id present)"
        !hasAppId -> "missing google-services.json resources (google_app_id not generated)"
        initError != null -> "FirebaseApp init error: $initError"
        !ready -> "FirebaseApp.initializeApp returned null despite google_app_id"
        !hasWebClientId -> "missing default_web_client_id (check Web OAuth client type 3 in google-services.json)"
        else -> "unknown"
    }
    return FirebaseDiagState(
        hasGoogleAppId = hasAppId,
        hasWebClientId = hasWebClientId,
        firebaseAppsCount = appsCount,
        firebaseReady = ready,
        googleSignInReady = ready && hasWebClientId,
        reason = reason
    )
}

/**
 * Returns true only when FirebaseApp has been initialized (e.g. from google-services.json).
 * Never crashes in standalone builds where google-services.json is absent.
 */
fun isFirebaseReady(context: Context): Boolean {
    return try {
        FirebaseApp.getApps(context.applicationContext).isNotEmpty() ||
            runCatching { FirebaseApp.initializeApp(context.applicationContext) != null }.getOrDefault(false)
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
