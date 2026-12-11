package com.example

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.example.data.PreferredWhatsApp
import com.example.data.ProfilePreferences
import com.example.databinding.ActivityStatusSaverBinding
import com.example.status.StatusMediaFragment
import com.example.status.StatusRepository
import com.example.status.StatusTabMode
import com.example.status.WhatsAppSource
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayoutMediator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class StatusSaverActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStatusSaverBinding
    private lateinit var profilePreferences: ProfilePreferences
    private var bannerHideJob: Job? = null
    private var isPagerInitialized = false
    private var selectedSource: WhatsAppSource = WhatsAppSource.WHATSAPP

    private val openFolderLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val treeUri = if (result.resultCode == RESULT_OK) result.data?.data else null
        if (treeUri != null) {
            StatusRepository.setSessionGrantedUri(treeUri)
            try {
                contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
                // Session grant still kept in StatusRepository
            }
            profilePreferences.saveStatusFolderUri(treeUri.toString())
            Toast.makeText(this, getString(R.string.status_connected_toast), Toast.LENGTH_SHORT).show()
            renderPermissionState(granted = true)
            if (binding.viewPagerMedia.currentItem == 2) {
                binding.viewPagerMedia.setCurrentItem(0, false)
            }
            binding.viewPagerMedia.post { refreshMediaFragments() }
        } else if (!StatusRepository.hasValidPersistedPermission(
                this,
                profilePreferences.getStatusFolderUri()
            )
        ) {
            Toast.makeText(this, getString(R.string.status_perm_denied), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivityStatusSaverBinding.inflate(layoutInflater)
        setContentView(binding.root)

        profilePreferences = ProfilePreferences(this)
        if (profilePreferences.getPreferredWhatsApp() == PreferredWhatsApp.WHATSAPP_BUSINESS) {
            selectedSource = WhatsAppSource.WHATSAPP_BUSINESS
            binding.chipWaBusiness.isChecked = true
        } else {
            selectedSource = WhatsAppSource.WHATSAPP
            binding.chipWaStandard.isChecked = true
        }
        updatePathHintText()

        applyEdgeToEdgeInsets()
        setupListeners()

        val hasPermission = StatusRepository.hasValidPersistedPermission(
            this,
            profilePreferences.getStatusFolderUri()
        )
        renderPermissionState(granted = hasPermission)
    }

    override fun onResume() {
        super.onResume()
        if (isPagerInitialized && binding.llMediaTabsContainer.visibility == View.VISIBLE) {
            refreshMediaFragments()
        }
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseHeaderTop = binding.llHeaderWrapper.paddingTop
        val baseHeaderHorizontal = binding.llHeaderWrapper.paddingLeft
        val baseScrollBottom = binding.scrollPermission.paddingBottom
        val baseBannerMarginBottom =
            (binding.llSavedBanner.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin

        ViewCompat.setOnApplyWindowInsetsListener(binding.statusSaverRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.llHeaderWrapper.updatePadding(
                left = bars.left + baseHeaderHorizontal,
                top = bars.top + baseHeaderTop,
                right = bars.right + baseHeaderHorizontal
            )
            binding.scrollPermission.updatePadding(bottom = bars.bottom + baseScrollBottom)
            binding.viewPagerMedia.updatePadding(bottom = bars.bottom)
            binding.llSavedBanner.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = bars.bottom + baseBannerMarginBottom
            }
            insets
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnAllowFolder.setOnClickListener { launchWhatsAppFolderPicker(selectedSource) }
        binding.btnChangeFolder.setOnClickListener { showFolderSourcePickerDialog() }
        binding.btnRefreshStatuses.setOnClickListener { refreshMediaFragments() }
        binding.btnViewSavedShortcut.setOnClickListener {
            renderPermissionState(granted = true)
            binding.viewPagerMedia.setCurrentItem(2, false)
        }

        binding.chipGroupSource.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            selectedSource = if (id == R.id.chipWaBusiness) {
                WhatsAppSource.WHATSAPP_BUSINESS
            } else {
                WhatsAppSource.WHATSAPP
            }
            updatePathHintText()
        }
    }

    private fun updatePathHintText() {
        binding.tvPathHint.text = if (selectedSource == WhatsAppSource.WHATSAPP_BUSINESS) {
            "Path: Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"
        } else {
            getString(R.string.status_perm_path_hint)
        }
    }

    private fun showFolderSourcePickerDialog() {
        val options = arrayOf(
            getString(R.string.status_wa_standard),
            getString(R.string.status_wa_business)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.status_folder_picker_dialog_title)
            .setItems(options) { _, which ->
                val source = if (which == 1) {
                    WhatsAppSource.WHATSAPP_BUSINESS
                } else {
                    WhatsAppSource.WHATSAPP
                }
                selectedSource = source
                launchWhatsAppFolderPicker(source)
            }
            .show()
    }

    private fun launchWhatsAppFolderPicker(source: WhatsAppSource) {
        val primaryIntent = StatusRepository.buildOpenStatusFolderIntent(this, source)
        try {
            openFolderLauncher.launch(primaryIntent)
        } catch (_: ActivityNotFoundException) {
            try {
                openFolderLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(
                    this,
                    getString(R.string.status_perm_denied),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun renderPermissionState(granted: Boolean) {
        if (granted) {
            binding.scrollPermission.visibility = View.GONE
            binding.llMediaTabsContainer.visibility = View.VISIBLE
            binding.btnRefreshStatuses.visibility = View.VISIBLE
            binding.btnChangeFolder.visibility = View.VISIBLE
            setupMediaPagerIfNeeded()
        } else {
            binding.llMediaTabsContainer.visibility = View.GONE
            binding.btnRefreshStatuses.visibility = View.GONE
            binding.btnChangeFolder.visibility = View.GONE
            binding.scrollPermission.visibility = View.VISIBLE
        }
    }

    private fun setupMediaPagerIfNeeded() {
        if (isPagerInitialized) return
        isPagerInitialized = true

        binding.viewPagerMedia.offscreenPageLimit = 2
        binding.viewPagerMedia.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount(): Int = 3

            override fun createFragment(position: Int): Fragment {
                return when (position) {
                    0 -> StatusMediaFragment.newInstance(StatusTabMode.IMAGES)
                    1 -> StatusMediaFragment.newInstance(StatusTabMode.VIDEOS)
                    else -> StatusMediaFragment.newInstance(StatusTabMode.SAVED)
                }
            }
        }

        TabLayoutMediator(binding.tabLayoutMedia, binding.viewPagerMedia) { tab, position ->
            tab.text = when (position) {
                0 -> getString(R.string.status_tab_images)
                1 -> getString(R.string.status_tab_videos)
                else -> getString(R.string.status_tab_saved)
            }
        }.attach()
    }

    private fun refreshMediaFragments() {
        supportFragmentManager.fragments.forEach { fragment ->
            if (fragment is StatusMediaFragment) {
                fragment.reloadMedia(fromSwipe = false)
            }
        }
    }

    fun onStatusSavedToGallery() {
        profilePreferences.recordSuccessfulAction()
        showSavedToGalleryBanner()
        refreshMediaFragments()
    }

    fun showSavedToGalleryBanner() {
        bannerHideJob?.cancel()
        val banner = binding.llSavedBanner
        banner.animate().cancel()
        banner.visibility = View.VISIBLE
        banner.alpha = 0f
        banner.translationY = 48f
        banner.scaleX = 0.92f
        banner.scaleY = 0.92f
        banner.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(260L)
            .setInterpolator(OvershootInterpolator(1.3f))
            .start()

        bannerHideJob = lifecycleScope.launch {
            delay(1900L)
            banner.animate()
                .alpha(0f)
                .translationY(36f)
                .setDuration(220L)
                .withEndAction { banner.visibility = View.GONE }
                .start()
        }
    }

}
