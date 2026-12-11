package com.example.stylish

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.R
import com.example.data.ProfilePreferences
import com.example.databinding.FragmentStylishFontsBinding
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class StylishFontsFragment : Fragment() {

    private var _binding: FragmentStylishFontsBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: StylishFontAdapter
    private var resetHighlightJob: Job? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStylishFontsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupRecyclerView()
        setupInput()
    }

    override fun onDestroyView() {
        resetHighlightJob?.cancel()
        super.onDestroyView()
        _binding = null
    }

    private fun setupRecyclerView() {
        adapter = StylishFontAdapter(
            onCopyClick = { item -> copyStyledText(item) },
            onWhatsAppClick = { item ->
                WhatsAppHelper.sendTextToWhatsApp(requireContext(), item.styledText)
            }
        )
        binding.rvStylishFonts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvStylishFonts.adapter = adapter
        binding.rvStylishFonts.itemAnimator = null
    }

    private fun setupInput() {
        val savedName = ProfilePreferences(requireContext()).getDisplayName()
        val initialText = savedName.ifBlank { getString(R.string.app_name) }
        binding.etStylishInput.setText(initialText)
        binding.etStylishInput.setSelection(initialText.length)

        adapter.submitList(UnicodeFontEngine.generateAllStyles(initialText))

        binding.etStylishInput.doAfterTextChanged { editable ->
            val query = editable?.toString().orEmpty()
            adapter.submitList(UnicodeFontEngine.generateAllStyles(query))
        }
    }

    private fun copyStyledText(item: StylishFontItem) {
        val clipboard =
            requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(item.styleName, item.styledText))

        adapter.markCopied(item.id)
        resetHighlightJob?.cancel()
        resetHighlightJob = viewLifecycleOwner.lifecycleScope.launch {
            delay(1200L)
            adapter.clearCopiedHighlight(item.id)
        }

        val confirmMsg = getString(R.string.stylish_copied_font_format, item.styleName)
        UnityAdsManager.showAdThenConfirm(activity) {
            context?.let {
                Toast.makeText(it, confirmMsg, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
