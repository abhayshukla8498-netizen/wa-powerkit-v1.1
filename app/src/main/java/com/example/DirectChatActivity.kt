package com.example

import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.animation.AnimationUtils
import android.view.animation.OvershootInterpolator
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.data.DirectChatHistoryEntry
import com.example.data.ProfilePreferences
import com.example.databinding.ActivityDirectChatBinding
import com.example.directchat.DirectChatHistoryAdapter
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class DirectChatActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDirectChatBinding
    private lateinit var profilePreferences: ProfilePreferences
    private lateinit var historyAdapter: DirectChatHistoryAdapter

    private data class CountryItem(val flag: String, val name: String, val code: String)

    private val countries = listOf(
        CountryItem("🇮🇳", "India", "+91"),
        CountryItem("🇺🇸", "United States", "+1"),
        CountryItem("🇬🇧", "United Kingdom", "+44"),
        CountryItem("🇦🇪", "UAE", "+971"),
        CountryItem("🇸🇦", "Saudi Arabia", "+966"),
        CountryItem("🇮🇩", "Indonesia", "+62"),
        CountryItem("🇲🇾", "Malaysia", "+60"),
        CountryItem("🇸🇬", "Singapore", "+65"),
        CountryItem("🇦🇺", "Australia", "+61"),
        CountryItem("🇩🇪", "Germany", "+49"),
        CountryItem("🇵🇰", "Pakistan", "+92"),
        CountryItem("🇧🇩", "Bangladesh", "+880"),
        CountryItem("🇧🇷", "Brazil", "+55"),
        CountryItem("🇳🇬", "Nigeria", "+234")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivityDirectChatBinding.inflate(layoutInflater)
        setContentView(binding.root)

        profilePreferences = ProfilePreferences(this)

        applyEdgeToEdgeInsets()
        setupHistoryRecycler()
        setupListeners()
        loadHistory()
        playEntranceAnimation()
    }

    override fun onResume() {
        super.onResume()
        loadHistory()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.directChatScroll.paddingTop
        val baseBottom = binding.directChatScroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.directChatRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            binding.directChatScroll.updatePadding(
                left = bars.left,
                top = bars.top + baseTop,
                right = bars.right,
                bottom = bars.bottom + baseBottom
            )
            insets
        }
    }

    private fun setupHistoryRecycler() {
        historyAdapter = DirectChatHistoryAdapter(
            onFillClick = { entry ->
                binding.etCountryCode.setText("+${entry.countryCode}")
                binding.etPhoneNumber.setText(entry.phoneNumber)
                binding.etDirectMessage.setText(entry.messagePreview)
                syncCountryChip("+${entry.countryCode}")
                binding.directChatScroll.smoothScrollTo(0, 0)
            },
            onSendClick = { entry ->
                openAndSaveChat(entry.countryCode, entry.phoneNumber, entry.messagePreview)
            },
            onDeleteClick = { entry ->
                profilePreferences.removeDirectChatHistory(entry.countryCode, entry.phoneNumber)
                loadHistory()
            }
        )
        binding.rvRecentChats.apply {
            layoutManager = LinearLayoutManager(this@DirectChatActivity)
            adapter = historyAdapter
            itemAnimator = null
        }
    }

    private fun loadHistory() {
        val list = profilePreferences.getDirectChatHistory()
        historyAdapter.submitList(list)
        if (list.isEmpty()) {
            binding.tvHistoryEmpty.visibility = View.VISIBLE
            binding.rvRecentChats.visibility = View.GONE
            binding.btnClearHistory.visibility = View.GONE
        } else {
            binding.tvHistoryEmpty.visibility = View.GONE
            binding.rvRecentChats.visibility = View.VISIBLE
            binding.btnClearHistory.visibility = View.VISIBLE
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.chipCountryPicker.setOnClickListener { showCountryPickerDialog() }

        binding.etCountryCode.doAfterTextChanged { editable ->
            if (binding.tilCountryCode.error != null) {
                binding.tilCountryCode.error = null
            }
            syncCountryChip(editable?.toString().orEmpty())
        }

        binding.etPhoneNumber.doAfterTextChanged {
            if (binding.tilPhoneNumber.error != null) {
                binding.tilPhoneNumber.error = null
            }
        }

        binding.chipTplHi.setOnClickListener { applyTemplate(getString(R.string.direct_chat_tpl_hi)) }
        binding.chipTplCall.setOnClickListener { applyTemplate(getString(R.string.direct_chat_tpl_call)) }
        binding.chipTplLocation.setOnClickListener {
            applyTemplate(getString(R.string.direct_chat_tpl_location))
        }
        binding.chipTplThanks.setOnClickListener {
            applyTemplate(getString(R.string.direct_chat_tpl_thanks))
        }
        binding.chipTplBusy.setOnClickListener { applyTemplate(getString(R.string.direct_chat_tpl_busy)) }

        binding.btnClearHistory.setOnClickListener {
            profilePreferences.clearDirectChatHistory()
            loadHistory()
        }

        attachScaleTouchEffect(binding.btnSendWhatsApp)
        binding.btnSendWhatsApp.setOnClickListener {
            validateAndOpenWhatsApp()
        }
    }

    private fun applyTemplate(text: String) {
        binding.etDirectMessage.setText(text)
        binding.etDirectMessage.setSelection(text.length)
    }

    private fun showCountryPickerDialog() {
        val labels = countries.map { "${it.flag}  ${it.name} (${it.code})" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.direct_chat_country_picker_desc)
            .setItems(labels) { _, which ->
                val chosen = countries[which]
                binding.etCountryCode.setText(chosen.code)
                binding.chipCountryPicker.text = "${chosen.flag} ${chosen.code} ▾"
            }
            .show()
    }

    private fun syncCountryChip(rawCode: String) {
        val digits = rawCode.filter { it.isDigit() }
        if (digits.isEmpty()) {
            binding.chipCountryPicker.text = getString(R.string.direct_chat_country_label) + " ▾"
            return
        }
        val formatted = "+$digits"
        val match = countries.firstOrNull { it.code == formatted }
        binding.chipCountryPicker.text = if (match != null) {
            "${match.flag} ${match.code} ▾"
        } else {
            "$formatted ▾"
        }
    }

    private fun validateAndOpenWhatsApp() {
        val rawCode = binding.etCountryCode.text?.toString().orEmpty().trim()
        val codeDigits = rawCode.filter { it.isDigit() }

        val rawPhone = binding.etPhoneNumber.text?.toString().orEmpty().trim()
        val phoneDigits = rawPhone.filter { it.isDigit() }.trimStart('0')

        if (codeDigits.isEmpty()) {
            binding.tilCountryCode.error = getString(R.string.direct_chat_code_error)
            binding.etCountryCode.requestFocus()
            return
        }

        if (rawPhone.isEmpty()) {
            binding.tilPhoneNumber.error = getString(R.string.direct_chat_phone_empty_error)
            binding.etPhoneNumber.requestFocus()
            return
        }

        if (phoneDigits.length < 6) {
            binding.tilPhoneNumber.error = getString(R.string.direct_chat_phone_error)
            binding.etPhoneNumber.requestFocus()
            return
        }

        binding.tilCountryCode.error = null
        binding.tilPhoneNumber.error = null

        val message = binding.etDirectMessage.text?.toString().orEmpty().trim()
        openAndSaveChat(codeDigits, phoneDigits, message)
    }

    private fun openAndSaveChat(codeDigits: String, phoneDigits: String, message: String) {
        val fullPhone = codeDigits + phoneDigits
        val opened = WhatsAppHelper.openDirectChat(this, fullPhone, message)
        if (opened) {
            profilePreferences.addDirectChatHistory(
                DirectChatHistoryEntry(
                    countryCode = codeDigits,
                    phoneNumber = phoneDigits,
                    messagePreview = message,
                    timestampMs = System.currentTimeMillis()
                )
            )
            loadHistory()
        }
    }

    private fun playEntranceAnimation() {
        val cardAnim = AnimationUtils.loadAnimation(this, R.anim.card_slide_up_fade)
        binding.cardDirectChatForm.startAnimation(cardAnim)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachScaleTouchEffect(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(100L).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1.0f)
                        .scaleY(1.0f)
                        .setDuration(180L)
                        .setInterpolator(OvershootInterpolator(1.4f))
                        .start()
                }
            }
            false
        }
    }

}
