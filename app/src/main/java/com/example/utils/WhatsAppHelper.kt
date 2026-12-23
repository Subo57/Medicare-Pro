package com.example.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Sends pre-filled order details (exact amount + order ID) or 18-digit unlock codes via WhatsApp,
 * normalizing Indian 10-digit numbers to +91 and falling back gracefully if WhatsApp is unavailable.
 */
object WhatsAppHelper {

    fun normalizePhoneDigits(rawPhone: String): String {
        val digits = rawPhone.filter { it.isDigit() }
        return when {
            digits.length == 10 -> "91$digits"
            digits.startsWith("0") && digits.length == 11 -> "91${digits.drop(1)}"
            else -> digits
        }
    }

    fun sendMessage(context: Context, rawPhone: String, message: String, chooserTitle: String = "Send via WhatsApp") {
        val phone = normalizePhoneDigits(rawPhone)
        val encoded = URLEncoder.encode(message, StandardCharsets.UTF_8.name())
        val uri = if (phone.length >= 10) {
            Uri.parse("https://api.whatsapp.com/send?phone=$phone&text=$encoded")
        } else {
            Uri.parse("https://api.whatsapp.com/send?text=$encoded")
        }

        // Try direct WhatsApp / WhatsApp Business first, then generic browser/deep-link, then Share Sheet.
        val whatsappCandidates = listOf("com.whatsapp", "com.whatsapp.w4b")
        for (pkg in whatsappCandidates) {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }

        val webIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { context.startActivity(webIntent) }.isSuccess) return

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(shareIntent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, "Could not open WhatsApp or share app.", Toast.LENGTH_LONG).show()
        }
    }
}
