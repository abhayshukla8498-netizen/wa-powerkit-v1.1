package com.example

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
import com.example.databinding.ActivityShayariStatusBinding
import com.example.tools.ShayariAdapter
import com.example.tools.ShayariCatalog
import com.example.tools.ShayariCategory
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions

class ShayariStatusActivity : AppCompatActivity() {

    private lateinit var binding: ActivityShayariStatusBinding
    private lateinit var adapter: ShayariAdapter
    private var selectedCategory: ShayariCategory = ShayariCategory.ALL

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivityShayariStatusBinding.inflate(layoutInflater)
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
        val baseTop = binding.llShayariTop.paddingTop
        val baseHorizontal = binding.llShayariTop.paddingLeft
        val baseRvBottom = binding.rvShayari.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(binding.shayariRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            binding.llShayariTop.updatePadding(
                left = bars.left + baseHorizontal,
                top = bars.top + baseTop,
                right = bars.right + baseHorizontal
            )
            binding.rvShayari.updatePadding(bottom = bars.bottom + baseRvBottom)
            insets
        }
    }

    private fun setupRecycler() {
        adapter = ShayariAdapter(
            onCopyClick = { item ->
                adapter.markCopied(item.id)
                WhatsAppHelper.copyToClipboard(
                    this,
                    "WA PowerKit Shayari",
                    item.text,
                    toastMessage = null
                )
                UnityAdsManager.showAdThenConfirm(this) {
                    Toast.makeText(
                        this,
                        getString(R.string.shayari_copied_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onSendWhatsAppClick = { item ->
                WhatsAppHelper.sendTextToWhatsApp(this, item.text)
            }
        )
        binding.rvShayari.apply {
            layoutManager = LinearLayoutManager(this@ShayariStatusActivity)
            adapter = this@ShayariStatusActivity.adapter
        }
    }

    private fun setupControls() {
        binding.btnBack.setOnClickListener { finish() }

        binding.etShayariSearch.doAfterTextChanged {
            applyFilters()
        }

        binding.chipGroupShayari.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            selectedCategory = when (id) {
                R.id.chipShayariMorning -> ShayariCategory.MORNING
                R.id.chipShayariFestival -> ShayariCategory.FESTIVAL
                R.id.chipShayariAttitude -> ShayariCategory.ATTITUDE
                R.id.chipShayariLove -> ShayariCategory.LOVE
                R.id.chipShayariSad -> ShayariCategory.SAD
                R.id.chipShayariMotivation -> ShayariCategory.MOTIVATION
                else -> ShayariCategory.ALL
            }
            applyFilters()
        }
    }

    private fun applyFilters() {
        val query = binding.etShayariSearch.text?.toString().orEmpty()
        val filtered = ShayariCatalog.filter(this, selectedCategory, query)
        adapter.submitList(filtered)
        binding.tvShayariEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
    }
}
