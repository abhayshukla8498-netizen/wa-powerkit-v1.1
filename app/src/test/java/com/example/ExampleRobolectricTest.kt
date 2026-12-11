package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AvatarOption
import com.example.data.ProfilePreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("WA PowerKit", appName)
    }

    @Test
    fun `profile preferences saves and restores local profile`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ProfilePreferences(context)
        prefs.clearProfile()
        assertFalse(prefs.isOnboardingCompleted())

        prefs.saveProfile("Alex Mercer", AvatarOption.AURORA)
        val profile = prefs.getUserProfile()

        assertTrue(profile.isOnboardingCompleted)
        assertEquals("Alex Mercer", profile.displayName)
        assertEquals(AvatarOption.AURORA, profile.avatar)
    }
}
