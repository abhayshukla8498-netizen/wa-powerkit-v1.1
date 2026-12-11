package com.example

import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.databinding.ActivityCaptionsBinding
import com.example.tools.CaptionAdapter
import com.example.tools.CaptionCatalog
import com.example.tools.CaptionCategory
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions

class CaptionsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCaptionsBinding
    private lateinit var adapter: CaptionAdapter
    private var selectedCategory: CaptionCategory = CaptionCategory.ALL

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivityCaptionsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyEdgeToEdgeInsets()
        setupRecycler()
        setupControls()
        applyFilters()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.llCaptionsTop.paddingTop
        val baseHorizontal = binding.llCaptionsTop.paddingLeft
        val baseRvBottom = binding.rvCaptions.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(binding.captionsRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            binding.llCaptionsTop.updatePadding(
                left = bars.left + baseHorizontal,
                top = bars.top + baseTop,
                right = bars.right + baseHorizontal
            )
            binding.rvCaptions.updatePadding(bottom = bars.bottom + baseRvBottom)
            insets
        }
    }

    private fun setupRecycler() {
        adapter = CaptionAdapter(
            onCopyClick = { item ->
                adapter.markCopied(item.id)
                WhatsAppHelper.copyToClipboard(
                    this,
                    "WA PowerKit Caption",
                    item.text,
                    toastMessage = null
                )
                UnityAdsManager.showAdThenConfirm(this) {
                    Toast.makeText(
                        this,
                        getString(R.string.captions_copied_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onSendWhatsAppClick = { item ->
                WhatsAppHelper.sendTextToWhatsApp(this, item.text)
            }
        )
        binding.rvCaptions.apply {
            layoutManager = LinearLayoutManager(this@CaptionsActivity)
            adapter = this@CaptionsActivity.adapter
        }
    }

    private fun setupControls() {
        binding.btnBack.setOnClickListener { finish() }

        binding.etCaptionSearch.doAfterTextChanged {
            applyFilters()
        }

        binding.chipGroupCategories.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            selectedCategory = when (id) {
                R.id.chipCatAttitude -> CaptionCategory.ATTITUDE
                R.id.chipCatMotivational -> CaptionCategory.MOTIVATIONAL
                R.id.chipCatLove -> CaptionCategory.LOVE
                R.id.chipCatFunny -> CaptionCategory.FUNNY
                R.id.chipCatBio -> CaptionCategory.BIO
                else -> CaptionCategory.ALL
            }
            applyFilters()
        }
    }

    private fun applyFilters() {
        val query = binding.etCaptionSearch.text?.toString().orEmpty()
        val filtered = CaptionCatalog.filter(this, selectedCategory, query)
        adapter.submitList(filtered)
        binding.tvCaptionsEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }

}
