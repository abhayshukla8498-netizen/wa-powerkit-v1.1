package com.example.util

import android.app.Activity
import android.os.Build
import com.example.R

@Suppress("DEPRECATION")
fun Activity.registerSlideTransitions() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_OPEN,
            R.anim.slide_in_right,
            R.anim.slide_out_left
        )
        overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_CLOSE,
            R.anim.slide_in_left,
            R.anim.slide_out_right
        )
    }
}

@Suppress("DEPRECATION")
fun Activity.registerFadeTransitions() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_OPEN,
            R.anim.activity_fade_in,
            R.anim.activity_fade_out
        )
        overrideActivityTransition(
            Activity.OVERRIDE_TRANSITION_CLOSE,
            R.anim.activity_fade_in,
            R.anim.activity_fade_out
        )
    }
}

@Suppress("DEPRECATION")
fun Activity.applyForwardSlideTransitionLegacy() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
    }
}

@Suppress("DEPRECATION")
fun Activity.applyBackSlideTransitionLegacy() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
    }
}

@Suppress("DEPRECATION")
fun Activity.applyFadeTransitionLegacy() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overridePendingTransition(R.anim.activity_fade_in, R.anim.activity_fade_out)
    }
}
