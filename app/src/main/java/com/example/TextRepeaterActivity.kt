package com.example

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.animation.AnimationUtils
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.example.databinding.ActivityTextRepeaterBinding
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class TextRepeaterActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTextRepeaterBinding
    private var generatedText: String = ""
    private var generateJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivityTextRepeaterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyEdgeToEdgeInsets()
        setupListeners()
        playEntranceAnimation()
    }

    override fun onDestroy() {
        generateJob?.cancel()
        generatedText = ""
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.textRepeaterScroll.paddingTop
        val baseBottom = binding.textRepeaterScroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.textRepeaterRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            binding.textRepeaterScroll.updatePadding(
                left = bars.left,
                top = bars.top + baseTop,
                right = bars.right,
                bottom = bars.bottom + baseBottom
            )
            insets
        }
    }

    private fun setupListeners() {
        binding.btnBack.setOnClickListener {
            finish()
        }

        binding.etRepeatInput.doAfterTextChanged { editable ->
            if (binding.tilRepeatText.error != null) {
                binding.tilRepeatText.error = null
            }
            if (editable.isNullOrEmpty() && generatedText.isNotEmpty()) {
                generatedText = ""
                binding.tvRepeatOutput.setText(R.string.repeater_preview_empty)
                binding.tvPreviewStats.visibility = View.GONE
            }
        }

        binding.etRepeatCount.doAfterTextChanged {
            if (binding.tilRepeatCount.error != null) {
                binding.tilRepeatCount.error = null
            }
        }

        binding.switchNewLine.setOnCheckedChangeListener { _, _ ->
            if (generatedText.isNotEmpty() && !binding.etRepeatInput.text.isNullOrEmpty()) {
                generateRepeatedText()
            }
        }

        binding.etRepeatCount.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                generateRepeatedText()
                true
            } else {
                false
            }
        }

        attachScaleTouchEffect(binding.btnGenerateRepeat)
        binding.btnGenerateRepeat.setOnClickListener {
            generateRepeatedText()
        }

        attachScaleTouchEffect(binding.btnCopyText)
        binding.btnCopyText.setOnClickListener {
            copyGeneratedText()
        }

        attachScaleTouchEffect(binding.btnShareDirectly)
        binding.btnShareDirectly.setOnClickListener {
            shareGeneratedText()
        }
    }

    private fun generateRepeatedText() {
        val inputText = binding.etRepeatInput.text?.toString().orEmpty()
        val count = binding.etRepeatCount.text?.toString()?.trim()?.toIntOrNull()

        if (inputText.isEmpty()) {
            binding.tilRepeatText.error = getString(R.string.repeater_text_empty_error)
            binding.etRepeatInput.requestFocus()
            return
        }

        if (count == null || count !in 1..MAX_REPEAT_COUNT) {
            binding.tilRepeatCount.error = getString(R.string.repeater_count_max_error)
            binding.etRepeatCount.requestFocus()
            return
        }

        binding.tilRepeatText.error = null
        binding.tilRepeatCount.error = null

        val addNewLine = binding.switchNewLine.isChecked
        val estimatedChars = inputText.length.toLong() * count.toLong() + (count.toLong() - 1L)
        if (estimatedChars > MAX_OUTPUT_CHARS) {
            Toast.makeText(this, R.string.repeater_too_large_error, Toast.LENGTH_LONG).show()
            return
        }

        generateJob?.cancel()
        binding.btnGenerateRepeat.isEnabled = false
        binding.btnGenerateRepeat.alpha = 0.65f

        generateJob = lifecycleScope.launch {
            try {
                val fullOutput = withContext(Dispatchers.Default) {
                    buildRepeatedString(inputText, count, addNewLine, estimatedChars.toInt())
                }
                if (fullOutput == null) {
                    Toast.makeText(
                        this@TextRepeaterActivity,
                        R.string.repeater_too_large_error,
                        Toast.LENGTH_LONG
                    ).show()
                    return@launch
                }

                generatedText = fullOutput

                val previewText = if (fullOutput.length > MAX_PREVIEW_CHARS) {
                    fullOutput.substring(0, MAX_PREVIEW_CHARS) +
                        getString(R.string.repeater_preview_truncated_note)
                } else {
                    fullOutput
                }

                binding.tvRepeatOutput.text = previewText
                binding.tvPreviewStats.visibility = View.VISIBLE
                binding.tvPreviewStats.text =
                    getString(R.string.repeater_stats_format, count, fullOutput.length)
                binding.scrollPreviewOutput.scrollTo(0, 0)
            } finally {
                binding.btnGenerateRepeat.isEnabled = true
                binding.btnGenerateRepeat.alpha = 1.0f
            }
        }
    }

    private suspend fun buildRepeatedString(
        text: String,
        count: Int,
        addNewLine: Boolean,
        capacity: Int
    ): String? {
        return try {
            val separator = if (addNewLine) "\n" else " "
            val builder = StringBuilder(capacity)
            for (i in 0 until count) {
                if ((i and 0x3FFF) == 0) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                }
                if (i > 0) builder.append(separator)
                builder.append(text)
            }
            builder.toString()
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun copyGeneratedText() {
        if (generatedText.isEmpty()) {
            Toast.makeText(this, R.string.repeater_nothing_to_copy, Toast.LENGTH_SHORT).show()
            return
        }
        val textToCopy = if (generatedText.length > MAX_IPC_SAFE_CHARS) {
            generatedText.substring(0, MAX_IPC_SAFE_CHARS)
        } else {
            generatedText
        }
        val toastMsg = if (generatedText.length > MAX_IPC_SAFE_CHARS) {
            getString(R.string.repeater_clipboard_partial_toast)
        } else {
            getString(R.string.tool_copied_toast)
        }
        try {
            WhatsAppHelper.copyToClipboard(
                context = this,
                label = "WA PowerKit Repeated Text",
                text = textToCopy,
                toastMessage = null
            )
            UnityAdsManager.showAdThenConfirm(this) {
                Toast.makeText(this, toastMsg, Toast.LENGTH_SHORT).show()
            }
        } catch (_: RuntimeException) {
            Toast.makeText(this, R.string.repeater_too_large_error, Toast.LENGTH_LONG).show()
        }
    }

    private fun shareGeneratedText() {
        if (generatedText.isEmpty()) {
            Toast.makeText(this, R.string.repeater_nothing_to_copy, Toast.LENGTH_SHORT).show()
            return
        }
        if (generatedText.length <= MAX_IPC_SAFE_CHARS) {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, generatedText)
            }
            try {
                startActivity(
                    Intent.createChooser(shareIntent, getString(R.string.repeater_share_chooser))
                )
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, R.string.direct_chat_no_app, Toast.LENGTH_SHORT).show()
            }
            return
        }

        // For giant outputs (>180k chars, up to 1,000,000 repeats), share safely as a .txt file
        // via FileProvider to prevent Binder TransactionTooLargeException.
        val textSnapshot = generatedText
        binding.btnShareDirectly.isEnabled = false
        lifecycleScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    try {
                        val dir = File(cacheDir, "shared_text").apply { if (!exists()) mkdirs() }
                        val outFile = File(dir, "WAPowerKit_Repeated_Text.txt")
                        outFile.writeText(textSnapshot)
                        outFile
                    } catch (_: Exception) {
                        null
                    }
                }
                if (file == null || !file.exists()) {
                    Toast.makeText(
                        this@TextRepeaterActivity,
                        R.string.repeater_too_large_error,
                        Toast.LENGTH_LONG
                    ).show()
                    return@launch
                }
                val uri = WhatsAppHelper.getShareableUri(this@TextRepeaterActivity, file)
                WhatsAppHelper.shareUri(
                    this@TextRepeaterActivity,
                    uri,
                    "text/plain",
                    getString(R.string.repeater_share_chooser)
                )
            } finally {
                binding.btnShareDirectly.isEnabled = true
            }
        }
    }

    private fun playEntranceAnimation() {
        val cardAnim = AnimationUtils.loadAnimation(this, R.anim.card_slide_up_fade)
        binding.cardRepeaterControls.startAnimation(cardAnim)
        binding.cardPreview.startAnimation(cardAnim)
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

    companion object {
        private const val MAX_REPEAT_COUNT = 1_000_000
        private const val MAX_OUTPUT_CHARS = 35_000_000L
        private const val MAX_PREVIEW_CHARS = 4000
        private const val MAX_IPC_SAFE_CHARS = 180_000
    }
}
