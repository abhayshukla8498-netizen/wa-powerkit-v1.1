package com.example

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.example.databinding.ActivityPrivacyPolicyBinding
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions

class PrivacyPolicyActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPrivacyPolicyBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivityPrivacyPolicyBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyEdgeToEdgeInsets()
        setupListeners()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.privacyScroll.paddingTop
        val baseBottom = binding.privacyScroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.privacyRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.privacyScroll.updatePadding(
                left = bars.left,
                top = bars.top + baseTop,
                right = bars.right,
                bottom = bars.bottom + baseBottom
            )
            insets
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnEmailSupport.setOnClickListener { openSupportEmail() }

        binding.btnCopyEmail.setOnClickListener { copySupportEmail() }
    }

    private fun openSupportEmail() {
        val email = getString(R.string.support_email)
        val subject = getString(R.string.contact_email_subject)
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:$email")
            putExtra(Intent.EXTRA_EMAIL, arrayOf(email))
            putExtra(Intent.EXTRA_SUBJECT, subject)
        }
        try {
            startActivity(Intent.createChooser(intent, getString(R.string.contact_chooser_title)))
        } catch (_: ActivityNotFoundException) {
            copySupportEmail()
        }
    }

    private fun copySupportEmail() {
        val email = getString(R.string.support_email)
        WhatsAppHelper.copyToClipboard(
            context = this,
            label = getString(R.string.settings_contact_us_title),
            text = email,
            toastMessage = getString(R.string.contact_email_copied_toast)
        )
    }

}
