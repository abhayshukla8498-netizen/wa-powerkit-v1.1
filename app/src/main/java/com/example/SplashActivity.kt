package com.example

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.LinearGradient
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.view.animation.AnimationUtils
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.example.data.ProfilePreferences
import com.example.databinding.ActivitySplashBinding
import com.example.util.applyFadeTransitionLegacy
import com.example.util.registerFadeTransitions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@SuppressLint("CustomSplashScreen")
class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private lateinit var profilePreferences: ProfilePreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerFadeTransitions()
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        profilePreferences = ProfilePreferences(this)

        applyEdgeToEdgeInsets()
        applyTitleGradient()
        playEntranceAnimations()
        scheduleNavigation()
    }

    private fun applyEdgeToEdgeInsets() {
        val initialBottomMargin =
            (binding.llOfflineBadge.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams).bottomMargin
        ViewCompat.setOnApplyWindowInsetsListener(binding.splashRoot) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val params =
                binding.llOfflineBadge.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
            params.bottomMargin = initialBottomMargin + systemBars.bottom
            binding.llOfflineBadge.layoutParams = params
            binding.splashRoot.updatePadding(top = systemBars.top)
            insets
        }
    }

    private fun applyTitleGradient() {
        binding.tvAppName.post {
            val width = binding.tvAppName.paint.measureText(binding.tvAppName.text.toString())
            if (width > 0f) {
                val emerald = ContextCompat.getColor(this, R.color.emerald_vibrant)
                val teal = ContextCompat.getColor(this, R.color.teal_electric)
                val white = ContextCompat.getColor(this, R.color.text_primary_dark)
                binding.tvAppName.paint.shader = LinearGradient(
                    0f, 0f, width, 0f,
                    intArrayOf(white, teal, emerald),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                binding.tvAppName.invalidate()
            }
        }
    }

    private fun playEntranceAnimations() {
        val iconAnim = AnimationUtils.loadAnimation(this, R.anim.splash_icon_enter)
        val textAnim = AnimationUtils.loadAnimation(this, R.anim.splash_text_enter)
        val taglineAnim = AnimationUtils.loadAnimation(this, R.anim.splash_tagline_enter)
        val glowPulseAnim = AnimationUtils.loadAnimation(this, R.anim.splash_glow_pulse)

        binding.ivSplashLogo.startAnimation(iconAnim)
        binding.tvAppName.startAnimation(textAnim)
        binding.tvTagline.startAnimation(taglineAnim)
        binding.llOfflineBadge.startAnimation(taglineAnim)
        binding.glowOrbCenter.startAnimation(glowPulseAnim)
    }

    private fun scheduleNavigation() {
        lifecycleScope.launch {
            delay(SPLASH_DURATION_MS)
            val destination = when {
                !profilePreferences.isOnboardingCompleted() -> OnboardingActivity::class.java
                profilePreferences.isAppLockEnabled() -> AppLockActivity::class.java
                else -> MainActivity::class.java
            }
            startActivity(Intent(this@SplashActivity, destination))
            applyFadeTransitionLegacy()
            finish()
        }
    }

    companion object {
        private const val SPLASH_DURATION_MS = 1800L
    }
}
