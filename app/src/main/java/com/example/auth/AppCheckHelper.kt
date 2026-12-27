package com.example.auth

import android.content.Context
import com.example.BuildConfig
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.google.firebase.Firebase
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/**
 * Safe App Check initialization helper. Never throws or blocks startup in
 * standalone builds where Firebase is not configured.
 */
object AppCheckHelper {
    @Volatile
    private var initialized = false

    fun installIfReady(context: Context) {
        if (initialized) return
        if (!isFirebaseReady(context)) {
            DiagnosticLogger.log(
                DiagnosticCategory.AUTH,
                "AppCheck skipped: Firebase not initialized (local mode available)"
            )
            return
        }
        try {
            if (BuildConfig.DEBUG) {
                Firebase.appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                DiagnosticLogger.log(DiagnosticCategory.AUTH, "AppCheck debug provider installed")
            }
            initialized = true
        } catch (e: Throwable) {
            DiagnosticLogger.log(
                DiagnosticCategory.AUTH,
                "AppCheck init skipped: ${e.javaClass.simpleName}: ${e.message}"
            )
        }
    }
}
