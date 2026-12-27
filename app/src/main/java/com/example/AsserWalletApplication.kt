package com.example

import android.app.Application
import com.example.auth.AppCheckHelper
import com.example.auth.diagnoseFirebaseState
import com.example.diagnostics.CrashReportManager
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AsserWalletApplication : Application() {
    companion object {
        val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }

    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.init(this)
        CrashReportManager.install(this)

        if (runCatching { FirebaseApp.getApps(this).isEmpty() }.getOrDefault(true)) {
            runCatching { FirebaseApp.initializeApp(this) }
                .onFailure { err ->
                    DiagnosticLogger.log(
                        DiagnosticCategory.AUTH,
                        "Explicit FirebaseApp.initializeApp failed: ${err.javaClass.simpleName}: ${err.message}"
                    )
                }
        }

        val fbDiag = diagnoseFirebaseState(this)
        if (fbDiag.firebaseReady) {
            AppCheckHelper.installIfReady(this)
        }

        DiagnosticLogger.logFirebaseStartupCheck(
            hasGoogleAppId = fbDiag.hasGoogleAppId,
            hasDefaultWebClientId = fbDiag.hasWebClientId,
            firebaseAppsCount = fbDiag.firebaseAppsCount,
            firebaseReady = fbDiag.firebaseReady,
            googleSignInConfigured = fbDiag.googleSignInReady,
            reason = fbDiag.reason
        )
        DiagnosticLogger.log(
            DiagnosticCategory.NAV,
            "App started v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        )
    }
}
