package com.example.stylish

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.example.R
import com.example.databinding.FragmentBlankMessageBinding
import com.example.util.UnityAdsManager

class BlankMessageFragment : Fragment() {

    private var _binding: FragmentBlankMessageBinding? = null
    private val binding get() = _binding!!

    private var selectedLines: Int = 10

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentBlankMessageBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupChips()
        setupButtons()
        updateStatusLabel()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun setupChips() {
        binding.chipGroupLines.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            selectedLines = when (checkedId) {
                R.id.chipLines5 -> 5
                R.id.chipLines10 -> 10
                R.id.chipLines25 -> 25
                R.id.chipLines50 -> 50
                R.id.chipLines100 -> 100
                else -> 10
            }
            updateStatusLabel()
        }
    }

    private fun updateStatusLabel() {
        val blankPayload = UnicodeFontEngine.generateBlankMessage(selectedLines)
        binding.tvBlankStatus.text = getString(
            R.string.stylish_blank_status_format,
            selectedLines,
            blankPayload.length
        )
    }

    private fun setupButtons() {
        attachScaleTouchEffect(binding.btnCopyBlank)
        binding.btnCopyBlank.setOnClickListener {
            val blankPayload = UnicodeFontEngine.generateBlankMessage(selectedLines)
            val clipboard =
                requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("WA PowerKit Blank Message", blankPayload))
            val confirmMsg = getString(R.string.stylish_copied_blank_format, selectedLines)
            UnityAdsManager.showAdThenConfirm(activity) {
                context?.let {
                    Toast.makeText(it, confirmMsg, Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnSendBlankWhatsApp.setOnClickListener {
            sendBlankToWhatsApp()
        }
    }

    private fun sendBlankToWhatsApp() {
        val blankPayload = UnicodeFontEngine.generateBlankMessage(selectedLines)
        com.example.util.WhatsAppHelper.sendTextToWhatsApp(requireContext(), blankPayload)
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
