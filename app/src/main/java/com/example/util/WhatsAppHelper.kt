package com.example.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.PreferredWhatsApp
import com.example.data.ProfilePreferences
import java.io.File

object WhatsAppHelper {

    const val PKG_WHATSAPP = "com.whatsapp"
    const val PKG_WHATSAPP_BUSINESS = "com.whatsapp.w4b"

    fun resolvePackageOrder(context: Context): List<String> {
        return when (ProfilePreferences(context).getPreferredWhatsApp()) {
            PreferredWhatsApp.WHATSAPP -> listOf(PKG_WHATSAPP, PKG_WHATSAPP_BUSINESS)
            PreferredWhatsApp.WHATSAPP_BUSINESS -> listOf(PKG_WHATSAPP_BUSINESS, PKG_WHATSAPP)
            PreferredWhatsApp.AUTO -> listOf(PKG_WHATSAPP, PKG_WHATSAPP_BUSINESS)
        }
    }

    fun openDirectChat(context: Context, fullPhoneDigits: String, message: String): Boolean {
        val url = if (message.isNotEmpty()) {
            "https://api.whatsapp.com/send?phone=$fullPhoneDigits&text=${Uri.encode(message)}"
        } else {
            "https://api.whatsapp.com/send?phone=$fullPhoneDigits"
        }
        val uri = Uri.parse(url)
        for (pkg in resolvePackageOrder(context)) {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(pkg)
            }
            try {
                context.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
                // Try fallback package
            }
        }
        Toast.makeText(
            context,
            context.getString(R.string.direct_chat_whatsapp_not_installed),
            Toast.LENGTH_LONG
        ).show()
        return false
    }

    fun sendTextToWhatsApp(context: Context, text: String): Boolean {
        for (pkg in resolvePackageOrder(context)) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                setPackage(pkg)
            }
            try {
                context.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
                // Try fallback
            }
        }
        Toast.makeText(
            context,
            context.getString(R.string.direct_chat_whatsapp_not_installed),
            Toast.LENGTH_LONG
        ).show()
        return false
    }

    fun shareUri(context: Context, uri: Uri, mimeType: String, chooserTitle: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                context.getString(R.string.direct_chat_no_app),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun shareUriToWhatsApp(context: Context, uri: Uri, mimeType: String, chooserTitle: String) {
        for (pkg in resolvePackageOrder(context)) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                setPackage(pkg)
            }
            try {
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Try fallback
            }
        }
        shareUri(context, uri, mimeType, chooserTitle)
    }

    fun getShareableUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun copyToClipboard(context: Context, label: String, text: String, toastMessage: String? = null) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        if (!toastMessage.isNullOrBlank()) {
            Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
        }
    }
}
