package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.example.databinding.ActivityQrGeneratorBinding
import com.example.status.StatusRepository
import com.example.util.UnityAdsManager
import com.example.util.WhatsAppHelper
import com.example.util.applyBackSlideTransitionLegacy
import com.example.util.registerSlideTransitions
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class QrGeneratorActivity : AppCompatActivity() {

    private lateinit var binding: ActivityQrGeneratorBinding
    private var isWhatsAppMode = true
    private var qrForegroundColor: Int = Color.BLACK
    private var currentQrBitmap: Bitmap? = null
    private var currentPayload: String = ""

    private val requestLegacyWritePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            performSaveQrToGallery()
        } else {
            Toast.makeText(
                this,
                getString(R.string.storage_permission_save_denied),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerSlideTransitions()
        binding = ActivityQrGeneratorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        qrForegroundColor = ContextCompat.getColor(this, R.color.emerald_deep)

        applyEdgeToEdgeInsets()
        setupControls()
    }

    override fun finish() {
        super.finish()
        applyBackSlideTransitionLegacy()
    }

    private fun applyEdgeToEdgeInsets() {
        val baseTop = binding.qrScroll.paddingTop
        val baseBottom = binding.qrScroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.qrRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            binding.qrScroll.updatePadding(
                left = bars.left,
                top = bars.top + baseTop,
                right = bars.right,
                bottom = bars.bottom + baseBottom
            )
            insets
        }
    }

    private fun setupControls() {
        binding.btnBack.setOnClickListener { finish() }

        binding.chipGroupQrMode.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            isWhatsAppMode = id == R.id.chipModeWhatsApp
            binding.llWhatsAppInputs.visibility = if (isWhatsAppMode) View.VISIBLE else View.GONE
            binding.tilQrCustomText.visibility = if (isWhatsAppMode) View.GONE else View.VISIBLE
        }

        binding.chipGroupQrColor.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            qrForegroundColor = when (id) {
                R.id.chipQrEmerald -> ContextCompat.getColor(this, R.color.emerald_deep)
                R.id.chipQrOcean -> ContextCompat.getColor(this, R.color.card_ocean_mid)
                R.id.chipQrPurple -> ContextCompat.getColor(this, R.color.purple_royal)
                else -> ContextCompat.getColor(this, R.color.surface_dark)
            }
            if (currentPayload.isNotBlank()) {
                renderQrBitmap(currentPayload)
            }
        }

        binding.btnGenerateQr.setOnClickListener { generateQrFromInputs() }
        binding.btnSaveQr.setOnClickListener { saveQrToGallery() }
        binding.btnShareQr.setOnClickListener { shareQrImage() }
    }

    private fun generateQrFromInputs() {
        val payload = if (isWhatsAppMode) {
            val codeDigits = binding.etQrCountryCode.text?.toString().orEmpty().filter { it.isDigit() }
            val phoneDigits = binding.etQrPhone.text?.toString().orEmpty().filter { it.isDigit() }.trimStart('0')
            if (codeDigits.isEmpty() || phoneDigits.length < 6) {
                Toast.makeText(this, getString(R.string.qr_input_error), Toast.LENGTH_SHORT).show()
                return
            }
            val msg = binding.etQrMessage.text?.toString().orEmpty().trim()
            if (msg.isNotEmpty()) {
                "https://wa.me/${codeDigits + phoneDigits}?text=${Uri.encode(msg)}"
            } else {
                "https://wa.me/${codeDigits + phoneDigits}"
            }
        } else {
            val custom = binding.etQrCustomText.text?.toString().orEmpty().trim()
            if (custom.isEmpty()) {
                Toast.makeText(this, getString(R.string.qr_input_error), Toast.LENGTH_SHORT).show()
                return
            }
            custom
        }

        currentPayload = payload
        renderQrBitmap(payload)
    }

    private fun renderQrBitmap(payload: String) {
        val fgColor = qrForegroundColor
        lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.Default) {
                createQrBitmap(payload, fgColor, QR_SIZE_PX)
            }
            currentQrBitmap = bitmap
            binding.ivQrPreview.setImageBitmap(bitmap)
            binding.tvQrPayloadPreview.text = payload
            binding.cardQrPreview.visibility = View.VISIBLE
        }
    }

    private fun createQrBitmap(content: String, foregroundColor: Int, size: Int): Bitmap {
        val hints = mapOf(
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val offset = y * size
            for (x in 0 until size) {
                pixels[offset + x] = if (matrix.get(x, y)) foregroundColor else Color.WHITE
            }
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    private fun saveQrToGallery() {
        if (currentQrBitmap == null) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestLegacyWritePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        performSaveQrToGallery()
    }

    private fun performSaveQrToGallery() {
        val bitmap = currentQrBitmap ?: return
        lifecycleScope.launch {
            val tempFile = withContext(Dispatchers.IO) { writeTempQrFile(bitmap) }
            val saved = StatusRepository.saveLocalFileToGallery(
                context = this@QrGeneratorActivity,
                file = tempFile,
                mimeType = "image/png",
                isVideo = false,
                customDisplayName = "WAPowerKit_QR_${System.currentTimeMillis()}.png"
            )
            if (saved) {
                UnityAdsManager.showAdThenConfirm(this@QrGeneratorActivity) {
                    Toast.makeText(
                        this@QrGeneratorActivity,
                        getString(R.string.qr_saved_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                Toast.makeText(
                    this@QrGeneratorActivity,
                    getString(R.string.status_save_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun shareQrImage() {
        val bitmap = currentQrBitmap ?: return
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) { writeTempQrFile(bitmap) }
            val uri = WhatsAppHelper.getShareableUri(this@QrGeneratorActivity, file)
            WhatsAppHelper.shareUri(
                this@QrGeneratorActivity,
                uri,
                "image/png",
                getString(R.string.qr_share_btn)
            )
        }
    }

    private fun writeTempQrFile(bitmap: Bitmap): File {
        val dir = File(cacheDir, "qr_share").apply { if (!exists()) mkdirs() }
        val file = File(dir, "wa_powerkit_qr.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file
    }

    companion object {
        private const val QR_SIZE_PX = 640
    }
}
