package com.example

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.biometric.BiometricManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.example.data.PreferredWhatsApp
import com.example.data.ProfilePreferences
import com.example.databinding.ActivitySettingsBinding
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var profilePreferences: ProfilePreferences
    private var suppressSwitchCallbacks = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        profilePreferences = ProfilePreferences(this)

        applyEdgeToEdgeInsets()
        bindCurrentState()
        setupListeners()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.settingsScroll.paddingTop
        val baseBottom = binding.settingsScroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.settingsRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.settingsScroll.updatePadding(
                left = bars.left,
                top = bars.top + baseTop,
                right = bars.right,
                bottom = bars.bottom + baseBottom
            )
            insets
        }
    }

    private fun bindCurrentState() {
        suppressSwitchCallbacks = true
        val nightModeFlags = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        binding.switchDarkMode.isChecked = nightModeFlags == Configuration.UI_MODE_NIGHT_YES

        when (profilePreferences.getPreferredWhatsApp()) {
            PreferredWhatsApp.AUTO -> binding.chipWaAuto.isChecked = true
            PreferredWhatsApp.WHATSAPP -> binding.chipWaOnly.isChecked = true
            PreferredWhatsApp.WHATSAPP_BUSINESS -> binding.chipW4bOnly.isChecked = true
        }

        val lockEnabled = profilePreferences.isAppLockEnabled()
        binding.switchPinLock.isChecked = lockEnabled
        binding.btnChangePin.visibility = if (lockEnabled) View.VISIBLE else View.GONE
        binding.llBiometricRow.visibility = if (lockEnabled) View.VISIBLE else View.GONE
        binding.switchBiometric.isChecked = profilePreferences.isBiometricEnabled()
        suppressSwitchCallbacks = false
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnEditProfile.setOnClickListener {
            val intent = Intent(this, OnboardingActivity::class.java).apply {
                putExtra(OnboardingActivity.EXTRA_IS_EDIT_MODE, true)
            }
            startActivity(intent)
        }

        binding.switchDarkMode.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            profilePreferences.setDarkMode(isChecked)
            AppCompatDelegate.setDefaultNightMode(
                if (isChecked) AppCompatDelegate.MODE_NIGHT_YES
                else AppCompatDelegate.MODE_NIGHT_NO
            )
        }

        binding.chipGroupPreferredWa.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val pref = when (id) {
                R.id.chipWaOnly -> PreferredWhatsApp.WHATSAPP
                R.id.chipW4bOnly -> PreferredWhatsApp.WHATSAPP_BUSINESS
                else -> PreferredWhatsApp.AUTO
            }
            profilePreferences.setPreferredWhatsApp(pref)
        }

        binding.switchPinLock.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            if (isChecked) {
                if (profilePreferences.getAppLockPin().length == 4) {
                    profilePreferences.setAppLockEnabled(true)
                    bindCurrentState()
                } else {
                    showSetPinDialog()
                }
            } else {
                showVerifyPinDialog {
                    profilePreferences.setAppLockEnabled(false)
                    profilePreferences.setBiometricEnabled(false)
                    bindCurrentState()
                }
            }
        }

        binding.btnChangePin.setOnClickListener {
            if (profilePreferences.getAppLockPin().length == 4) {
                showVerifyPinDialog { showSetPinDialog() }
            } else {
                showSetPinDialog()
            }
        }

        binding.switchBiometric.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallbacks) return@setOnCheckedChangeListener
            if (isChecked) {
                val canAuth = BiometricManager.from(this).canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
                if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) {
                    profilePreferences.setBiometricEnabled(true)
                } else {
                    suppressSwitchCallbacks = true
                    binding.switchBiometric.isChecked = false
                    suppressSwitchCallbacks = false
                    Toast.makeText(
                        this,
                        getString(R.string.settings_biometric_unavailable),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                profilePreferences.setBiometricEnabled(false)
            }
        }

        binding.btnClearChatHistory.setOnClickListener {
            profilePreferences.clearDirectChatHistory()
            Toast.makeText(this, getString(R.string.settings_cleared_toast), Toast.LENGTH_SHORT)
                .show()
        }

        binding.btnResetStatusFolder.setOnClickListener {
            profilePreferences.clearStatusFolderUri()
            Toast.makeText(this, getString(R.string.settings_cleared_toast), Toast.LENGTH_SHORT)
                .show()
        }

        binding.btnPrivacyPolicy.setOnClickListener {
            startActivity(Intent(this, PrivacyPolicyActivity::class.java))
        }

        binding.llContactUs.setOnClickListener {
            val email = getString(R.string.support_email)
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("mailto:$email")
                putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.contact_email_subject))
            }
            try {
                startActivity(Intent.createChooser(intent, getString(R.string.contact_chooser_title)))
            } catch (_: ActivityNotFoundException) {
                WhatsAppHelper.copyToClipboard(
                    context = this,
                    label = getString(R.string.settings_contact_us_title),
                    text = email,
                    toastMessage = getString(R.string.contact_email_copied_toast)
                )
            }
        }

        binding.btnCopySupportEmail.setOnClickListener {
            WhatsAppHelper.copyToClipboard(
                context = this,
                label = getString(R.string.settings_contact_us_title),
                text = getString(R.string.support_email),
                toastMessage = getString(R.string.contact_email_copied_toast)
            )
        }
    }

    private fun showVerifyPinDialog(onVerified: () -> Unit) {
        val input = EditText(this).apply {
            hint = getString(R.string.settings_verify_pin_hint)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(4))
        }
        val container = FrameLayout(this).apply {
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_verify_pin_title)
            .setView(container)
            .setOnCancelListener { bindCurrentState() }
            .setNegativeButton(R.string.rate_dialog_later) { _, _ ->
                bindCurrentState()
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val entered = input.text?.toString().orEmpty().trim()
                if (entered == profilePreferences.getAppLockPin()) {
                    onVerified()
                } else {
                    Toast.makeText(
                        this,
                        getString(R.string.settings_wrong_current_pin),
                        Toast.LENGTH_SHORT
                    ).show()
                    bindCurrentState()
                }
            }
            .show()
    }

    private fun showSetPinDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.settings_pin_dialog_hint)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(4))
        }
        val container = FrameLayout(this).apply {
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_pin_dialog_title)
            .setView(container)
            .setOnCancelListener { bindCurrentState() }
            .setNegativeButton(R.string.rate_dialog_later) { _, _ ->
                bindCurrentState()
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val pin = input.text?.toString().orEmpty().trim()
                if (pin.length == 4 && pin.all { it.isDigit() }) {
                    profilePreferences.saveAppLockPin(pin)
                    Toast.makeText(
                        this,
                        getString(R.string.settings_pin_saved),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        this,
                        getString(R.string.settings_pin_error),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                bindCurrentState()
            }
            .show()
    }

}
