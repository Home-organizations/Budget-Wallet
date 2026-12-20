package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.auth.configureAppCheck
import com.example.ui.AsserWalletAppRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Required before setContent, ViewModels, or any Firebase operation.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            AsserWalletAppRoot()
        }
    }
}
