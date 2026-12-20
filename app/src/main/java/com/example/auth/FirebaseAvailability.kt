package com.example.auth

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp

private const val FIREBASE_AVAIL_TAG = "FirebaseAvailability"

/**
 * Safely checks whether FirebaseApp is configured and initialized in this process.
 * Returns false (without crashing) when the APK was built without google-services.json.
 */
fun isFirebaseReady(context: Context): Boolean {
    return try {
        val appContext = context.applicationContext
        if (FirebaseApp.getApps(appContext).isNotEmpty()) {
            true
        } else {
            FirebaseApp.initializeApp(appContext) != null
        }
    } catch (e: Throwable) {
        Log.w(FIREBASE_AVAIL_TAG, "FirebaseApp unavailable: ${e.message}")
        false
    }
}
