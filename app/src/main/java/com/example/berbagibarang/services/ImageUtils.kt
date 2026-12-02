package com.example.berbagibarang.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File

object ImageUtils {
    /** Perkecil sisi terpanjang jadi maks [maxSide] px, perbaiki rotasi, simpan JPEG. */
    fun compress(file: File, maxSide: Int = 1080, quality: Int = 70): ByteArray {
        val original = BitmapFactory.decodeFile(file.absolutePath)
            ?: throw IllegalArgumentException("Gagal membaca file gambar.")
        val orientation = ExifInterface(file.absolutePath)
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        return transformAndCompress(original, orientation, maxSide, quality)
    }

    /** Kompres gambar yang dipilih dari galeri ([Uri]) ke JPEG. */
    fun compressUri(context: Context, uri: Uri, maxSide: Int = 1080, quality: Int = 75): ByteArray {
        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

        val original = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream)
        } ?: throw IllegalArgumentException("Gagal membaca gambar dari galeri.")

        return transformAndCompress(original, orientation, maxSide, quality)
    }

    /** Kompres gambar dari byte array (misalnya foto yang diunduh dari URL). */
    fun compressBytes(bytes: ByteArray, maxSide: Int = 768, quality: Int = 75): ByteArray {
        val original = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalArgumentException("Gagal memproses byte gambar.")
        return transformAndCompress(original, ExifInterface.ORIENTATION_NORMAL, maxSide, quality)
    }

    private fun transformAndCompress(
        original: Bitmap,
        orientation: Int,
        maxSide: Int,
        quality: Int
    ): ByteArray {
        val rotation = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val longestSide = maxOf(original.width, original.height).coerceAtLeast(1)
        val scale = minOf(1f, maxSide.toFloat() / longestSide)
        val matrix = Matrix().apply {
            postScale(scale, scale)
            if (rotation != 0f) postRotate(rotation)
        }
        val bmp = Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (bmp !== original) bmp.recycle()
        original.recycle()
        return out.toByteArray()
    }
}
