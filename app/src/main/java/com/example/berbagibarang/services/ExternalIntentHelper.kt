package com.example.berbagibarang.services

import android.content.Context
import android.content.Intent
import android.net.Uri

object ExternalIntentHelper {

    /**
     * Menormalisasi nomor WhatsApp Indonesia ke format internasional tanpa '+',
     * contoh: "0812-3456-7890" -> "6281234567890", "+62 812 3456" -> "628123456".
     */
    fun normalizeWhatsappNumber(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val digits = raw.filter { it.isDigit() }
        if (digits.length < 8) return null
        return when {
            digits.startsWith("62") -> digits
            digits.startsWith("0") -> "62${digits.drop(1)}"
            digits.startsWith("8") -> "62$digits"
            else -> digits
        }
    }

    /**
     * Membuka WhatsApp dengan pesan otomatis menuju donatur.
     */
    fun openWhatsApp(
        context: Context,
        donorWhatsapp: String?,
        itemTitle: String
    ): Result<Unit> {
        val phone = normalizeWhatsappNumber(donorWhatsapp)
            ?: return Result.failure(IllegalArgumentException("Nomor WhatsApp donatur tidak tersedia."))

        val message = "Halo, saya tertarik dengan barang donasi \"$itemTitle\" di aplikasi BerbagiBarang. Apakah barang ini masih tersedia?"
        val url = "https://wa.me/$phone?text=${Uri.encode(message)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
        }
    }

    /**
     * Membuka navigasi rute ke lokasi barang di Google Maps, dengan fallback ke browser.
     */
    fun openGoogleMapsNavigation(
        context: Context,
        latitude: Double,
        longitude: Double,
        label: String
    ): Result<Unit> {
        val mapsAppUri = Uri.parse("google.navigation:q=$latitude,$longitude")
        val mapsAppIntent = Intent(Intent.ACTION_VIEW, mapsAppUri).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        if (mapsAppIntent.resolveActivity(context.packageManager) != null) {
            return runCatching { context.startActivity(mapsAppIntent) }
        }

        val geoUri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude(${Uri.encode(label)})")
        val geoIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (geoIntent.resolveActivity(context.packageManager) != null) {
            return runCatching { context.startActivity(geoIntent) }
        }

        val webUri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$latitude,$longitude")
        val webIntent = Intent(Intent.ACTION_VIEW, webUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(webIntent) }
    }
}
