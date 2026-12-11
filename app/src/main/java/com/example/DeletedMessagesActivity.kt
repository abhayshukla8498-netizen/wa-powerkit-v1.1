package com.example

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.databinding.ActivityDeletedMessagesBinding
import com.example.deleted.DeletedMessageAdapter
import com.example.deleted.DeletedMessageRepository
import com.example.deleted.SavedChatMessage
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class DeletedMessagesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDeletedMessagesBinding
    private lateinit var repository: DeletedMessageRepository
    private lateinit var adapter: DeletedMessageAdapter

    private var allMessages: List<SavedChatMessage> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivityDeletedMessagesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        repository = DeletedMessageRepository.getInstance(applicationContext)

        applyEdgeToEdgeInsets()
        setupRecycler()
        setupControls()
        observeMessages()
        refreshPermissionCard()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionCard()
        renderFilteredMessages()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.llDeletedTop.paddingTop
        val baseHorizontal = binding.llDeletedTop.paddingLeft
        val baseRvBottom = binding.rvDeletedMessages.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(binding.deletedRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            binding.llDeletedTop.updatePadding(
                left = bars.left + baseHorizontal,
                top = bars.top + baseTop,
                right = bars.right + baseHorizontal
            )
            binding.rvDeletedMessages.updatePadding(bottom = bars.bottom + baseRvBottom)
            insets
        }
    }

    private fun setupRecycler() {
        adapter = DeletedMessageAdapter(
            onCopyClick = { item ->
                // (a) Copy immediately so text is safely on clipboard right away
                WhatsAppHelper.copyToClipboard(
                    this,
                    "WA PowerKit Deleted Message",
                    item.message,
                    toastMessage = null
                )
                adapter.markCopied(item.id)
                // (b & c) Show Unity Ads video if ready, then show confirmation toast (or immediately if offline/unloaded)
                UnityAdsManager.showAdThenConfirm(this) {
                    Toast.makeText(
                        this,
                        getString(R.string.deleted_copied_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDeleteClick = { item ->
                lifecycleScope.launch {
                    repository.deleteMessage(item.id)
                }
            }
        )
        binding.rvDeletedMessages.apply {
            layoutManager = LinearLayoutManager(this@DeletedMessagesActivity)
            adapter = this@DeletedMessagesActivity.adapter
        }
    }

    private fun setupControls() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnOpenNotificationAccess.setOnClickListener {
            openNotificationListenerSettings()
        }

        binding.btnMiuiAutostart.setOnClickListener {
            openMiuiAutostartOrBatterySettings()
        }

        binding.etDeletedSearch.doAfterTextChanged {
            renderFilteredMessages()
        }

        binding.btnClearAll.setOnClickListener {
            if (allMessages.isEmpty()) return@setOnClickListener
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.deleted_clear_dialog_title)
                .setMessage(R.string.deleted_clear_dialog_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.deleted_clear_confirm) { _, _ ->
                    lifecycleScope.launch {
                        repository.clearAll()
                        Toast.makeText(
                            this@DeletedMessagesActivity,
                            getString(R.string.deleted_cleared_toast),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                .show()
        }
    }

    private fun observeMessages() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.allMessages.collect { items ->
                    allMessages = items
                    renderFilteredMessages()
                }
            }
        }
    }

    private fun renderFilteredMessages() {
        val query = binding.etDeletedSearch.text?.toString()?.trim().orEmpty()
        val filtered = if (query.isEmpty()) {
            allMessages
        } else {
            allMessages.filter {
                it.sender.contains(query, ignoreCase = true) ||
                    it.message.contains(query, ignoreCase = true)
            }
        }

        adapter.submitList(filtered)
        binding.tvSavedCount.text = getString(R.string.deleted_saved_count_format, filtered.size)
        binding.btnClearAll.visibility = if (allMessages.isNotEmpty()) View.VISIBLE else View.GONE

        if (filtered.isEmpty()) {
            binding.tvDeletedEmpty.visibility = View.VISIBLE
            binding.tvDeletedEmpty.text = when {
                query.isNotEmpty() -> getString(R.string.deleted_empty_search)
                !isNotificationAccessEnabled() -> getString(R.string.deleted_empty_no_perm)
                else -> getString(R.string.deleted_empty_waiting)
            }
        } else {
            binding.tvDeletedEmpty.visibility = View.GONE
        }
    }

    private fun isNotificationAccessEnabled(): Boolean {
        return try {
            NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        } catch (_: Throwable) {
            false
        }
    }

    private fun refreshPermissionCard() {
        val enabled = isNotificationAccessEnabled()
        if (enabled) {
            binding.tvPermStatusBadge.text = getString(R.string.deleted_perm_badge_on)
            binding.tvPermStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.emerald_deep))
            binding.ivPermStatusIcon.setImageResource(R.drawable.ic_check_done)
            binding.ivPermStatusIcon.setColorFilter(ContextCompat.getColor(this, R.color.emerald_deep))
            binding.tvPermTitle.text = getString(R.string.deleted_perm_title_on)
            binding.tvPermDesc.text = getString(R.string.deleted_perm_desc_on)
        } else {
            binding.tvPermStatusBadge.text = getString(R.string.deleted_perm_badge_off)
            binding.tvPermStatusBadge.setTextColor(ContextCompat.getColor(this, R.color.error_coral))
            binding.ivPermStatusIcon.setImageResource(R.drawable.ic_shield_offline)
            binding.ivPermStatusIcon.setColorFilter(ContextCompat.getColor(this, R.color.error_coral))
            binding.tvPermTitle.text = getString(R.string.deleted_perm_title_off)
            binding.tvPermDesc.text = getString(R.string.deleted_perm_desc_off)
        }
    }

    private fun openNotificationListenerSettings() {
        val intents = listOf(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in intents) {
            try {
                startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // try fallback
            } catch (_: SecurityException) {
                // try fallback
            }
        }
        Toast.makeText(this, getString(R.string.deleted_settings_open_error), Toast.LENGTH_SHORT).show()
    }

    private fun openMiuiAutostartOrBatterySettings() {
        val miuiIntents = listOf(
            Intent().apply {
                component = ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                )
            },
            Intent().apply {
                component = ComponentName(
                    "com.miui.powerkeeper",
                    "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
                )
                putExtra("package_name", packageName)
                putExtra("package_label", getString(R.string.app_name))
            }
        )

        for (intent in miuiIntents) {
            try {
                startActivity(intent)
                return
            } catch (_: Throwable) {
                // Not MIUI/HyperOS or activity not exposed; try standard battery/app settings next
            }
        }

        val fallbackIntents = listOf(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
        )

        for (intent in fallbackIntents) {
            try {
                startActivity(intent)
                Toast.makeText(
                    this,
                    getString(R.string.deleted_miui_fallback_toast),
                    Toast.LENGTH_LONG
                ).show()
                return
            } catch (_: Throwable) {
                // try next
            }
        }

        Toast.makeText(this, getString(R.string.deleted_settings_open_error), Toast.LENGTH_SHORT).show()
    }
}
