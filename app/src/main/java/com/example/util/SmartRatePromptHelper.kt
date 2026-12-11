package com.example.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.R
import com.example.data.ProfilePreferences
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object SmartRatePromptHelper {

    fun maybeShowSmartPrompt(activity: Activity, prefs: ProfilePreferences) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (!prefs.shouldShowSmartRatePrompt()) return

        prefs.markRatePromptShownNow()
        val savedCount = prefs.getSuccessfulActionCount()

        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.smart_rate_title)
            .setMessage(activity.getString(R.string.smart_rate_message, savedCount))
            .setNegativeButton(R.string.smart_rate_negative, null)
            .setNeutralButton(R.string.smart_rate_neutral) { _, _ ->
                shareApp(activity)
            }
            .setPositiveButton(R.string.smart_rate_positive) { _, _ ->
                prefs.markAppRated()
                openStoreForRating(activity)
            }
            .show()
    }

    fun openStoreForRating(activity: Activity) {
        val pkg = activity.packageName
        try {
            activity.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
            )
        } catch (_: ActivityNotFoundException) {
            try {
                activity.startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/apps/details?id=$pkg")
                    )
                )
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(
                    activity,
                    activity.getString(R.string.rate_thanks_toast),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun shareApp(activity: Activity) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, activity.getString(R.string.app_name))
            putExtra(Intent.EXTRA_TEXT, activity.getString(R.string.share_app_text))
        }
        try {
            activity.startActivity(
                Intent.createChooser(shareIntent, activity.getString(R.string.share_chooser_title))
            )
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                activity,
                activity.getString(R.string.direct_chat_no_app),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}
