package com.example.stylish

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import com.example.R
import com.example.databinding.FragmentTextToEmojiBinding
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper

class TextToEmojiFragment : Fragment() {

    private var _binding: FragmentTextToEmojiBinding? = null
    private val binding get() = _binding!!

    private var selectedEmoji: String = "❤️"
    private var currentArt: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTextToEmojiBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.etEmojiArtInput.setText("HI")
        updateEmojiArt()

        binding.etEmojiArtInput.doAfterTextChanged {
            updateEmojiArt()
        }

        binding.chipGroupEmojis.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            selectedEmoji = when (id) {
                R.id.chipEmojiHeart -> "❤️"
                R.id.chipEmojiFire -> "🔥"
                R.id.chipEmojiStar -> "✨"
                R.id.chipEmojiCool -> "😎"
                R.id.chipEmojiGem -> "💎"
                R.id.chipEmojiRocket -> "🚀"
                else -> "❤️"
            }
            updateEmojiArt()
        }

        binding.btnCopyEmojiArt.setOnClickListener {
            WhatsAppHelper.copyToClipboard(
                requireContext(),
                "WA PowerKit Emoji Art",
                currentArt,
                toastMessage = null
            )
            val confirmMsg = getString(R.string.emoji_art_copied_toast)
            UnityAdsManager.showAdThenConfirm(activity) {
                context?.let {
                    Toast.makeText(it, confirmMsg, Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnSendEmojiWhatsApp.setOnClickListener {
            WhatsAppHelper.sendTextToWhatsApp(requireContext(), currentArt)
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun updateEmojiArt() {
        val text = binding.etEmojiArtInput.text?.toString().orEmpty()
        currentArt = UnicodeFontEngine.generateEmojiArt(text, selectedEmoji)
        binding.tvEmojiArtPreview.text = currentArt
    }
}
