package com.example

import android.app.Application
import com.example.diagnostics.CrashReportManager
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger

class AsserWalletApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.init(this)
        CrashReportManager.install(this)
        DiagnosticLogger.log(
            DiagnosticCategory.NAV,
            "App started v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
        )
    }
}
