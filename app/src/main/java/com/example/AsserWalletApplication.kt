package com.example

import android.app.Application
import com.example.auth.AppCheckHelper
import com.example.auth.isFirebaseReady
import com.example.auth.isGoogleSignInConfigured
import com.example.diagnostics.CrashReportManager
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger

class AsserWalletApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.init(this)
        CrashReportManager.install(this)

        val fbReady = isFirebaseReady(this)
        val googleReady = if (fbReady) isGoogleSignInConfigured(this) else false
        if (fbReady) {
            AppCheckHelper.installIfReady(this)
        }

        DiagnosticLogger.log(
            DiagnosticCategory.AUTH,
            "Startup auth state: firebaseReady=$fbReady googleSignInConfigured=$googleReady"
        )
        DiagnosticLogger.log(
            DiagnosticCategory.NAV,
            "App started v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        )
    }
}
