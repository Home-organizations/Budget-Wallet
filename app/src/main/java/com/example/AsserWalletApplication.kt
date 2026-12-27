package com.example

import android.app.Application
import com.example.auth.AppCheckHelper
import com.example.auth.diagnoseFirebaseState
import com.example.diagnostics.CrashReportManager
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger

class AsserWalletApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.init(this)
        CrashReportManager.install(this)

        val fbDiag = diagnoseFirebaseState(this)
        if (fbDiag.firebaseReady) {
            AppCheckHelper.installIfReady(this)
        }

        DiagnosticLogger.log(
            DiagnosticCategory.AUTH,
            "Startup auth state: firebaseReady=${fbDiag.firebaseReady} googleSignInConfigured=${fbDiag.googleSignInReady} appId=${fbDiag.hasGoogleAppId} webClientId=${fbDiag.hasWebClientId} reason=${fbDiag.reason}"
        )
        DiagnosticLogger.log(
            DiagnosticCategory.NAV,
            "App started v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        )
    }
}
