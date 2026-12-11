package com.example

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.example.data.ProfilePreferences
import com.example.databinding.ActivityAppLockBinding

class AppLockActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppLockBinding
    private lateinit var profilePreferences: ProfilePreferences
    private val enteredPin = StringBuilder()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityAppLockBinding.inflate(layoutInflater)
        setContentView(binding.root)

        profilePreferences = ProfilePreferences(this)
        if (!profilePreferences.isAppLockEnabled()) {
            unlockToDashboard()
            return
        }

        applyEdgeToEdgeInsets()
        setupKeypad()
        setupBiometric()
    }

    private fun applyEdgeToEdgeInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.lockRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.lockRoot.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right,
                bottom = bars.bottom
            )
            insets
        }
    }

    private fun setupKeypad() {
        val digitButtons = listOf(
            binding.key0 to '0',
            binding.key1 to '1',
            binding.key2 to '2',
            binding.key3 to '3',
            binding.key4 to '4',
            binding.key5 to '5',
            binding.key6 to '6',
            binding.key7 to '7',
            binding.key8 to '8',
            binding.key9 to '9'
        )
        digitButtons.forEach { (button, digit) ->
            button.setOnClickListener { appendDigit(digit) }
        }
        binding.keyBackspace.setOnClickListener {
            if (enteredPin.isNotEmpty()) {
                enteredPin.deleteCharAt(enteredPin.lastIndex)
                updatePinDots()
            }
        }
    }

    private fun appendDigit(digit: Char) {
        if (enteredPin.length >= 4) return
        if (enteredPin.isEmpty()) {
            binding.tvLockSubtitle.setText(R.string.lock_subtitle)
            binding.tvLockSubtitle.setTextColor(
                ContextCompat.getColor(this, R.color.text_secondary_dark)
            )
        }
        enteredPin.append(digit)
        updatePinDots()

        if (enteredPin.length == 4) {
            val savedPin = profilePreferences.getAppLockPin()
            if (enteredPin.toString() == savedPin) {
                unlockToDashboard()
            } else {
                enteredPin.clear()
                updatePinDots()
                binding.tvLockSubtitle.setText(R.string.lock_wrong_pin)
                binding.tvLockSubtitle.setTextColor(ContextCompat.getColor(this, R.color.error_coral))
                binding.llPinDots.animate()
                    .translationX(18f)
                    .setDuration(55L)
                    .withEndAction {
                        binding.llPinDots.animate()
                            .translationX(-18f)
                            .setDuration(55L)
                            .withEndAction {
                                binding.llPinDots.animate().translationX(0f).setDuration(55L).start()
                            }
                            .start()
                    }
                    .start()
            }
        }
    }

    private fun updatePinDots() {
        val dots = listOf(binding.pinDot1, binding.pinDot2, binding.pinDot3, binding.pinDot4)
        dots.forEachIndexed { idx, dot ->
            dot.setBackgroundResource(
                if (idx < enteredPin.length) R.drawable.bg_pin_dot_filled
                else R.drawable.bg_pin_dot_empty
            )
        }
    }

    private fun setupBiometric() {
        val canBiometric = profilePreferences.isBiometricEnabled() &&
            BiometricManager.from(this).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            ) == BiometricManager.BIOMETRIC_SUCCESS

        if (!canBiometric) {
            binding.btnBiometricUnlock.visibility = View.INVISIBLE
            return
        }

        binding.btnBiometricUnlock.visibility = View.VISIBLE
        binding.btnBiometricUnlock.setOnClickListener { showBiometricPrompt() }
        showBiometricPrompt()
    }

    private fun showBiometricPrompt() {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    unlockToDashboard()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.lock_biometric_prompt_title))
            .setSubtitle(getString(R.string.lock_biometric_prompt_sub))
            .setNegativeButtonText(getString(R.string.lock_biometric_cancel))
            .build()
        prompt.authenticate(info)
    }

    private fun unlockToDashboard() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
