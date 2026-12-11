package com.example

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.example.data.ProfilePreferences

class WAPowerKitApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val prefs = ProfilePreferences(this)
        val nightMode = if (prefs.isDarkMode()) {
            AppCompatDelegate.MODE_NIGHT_YES
        } else {
            AppCompatDelegate.MODE_NIGHT_NO
        }
        AppCompatDelegate.setDefaultNightMode(nightMode)
    }
}
