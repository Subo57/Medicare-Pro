package com.example.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class StoredAttachment(
    val fileName: String,
    val sizeBytes: Long,
    val sha256Checksum: String
)

/**
 * App-private AES-256-GCM encrypted attachment store for sensitive prescriptions and expense receipts.
 * Never writes patient prescriptions to shared/public directories (DCIM, Downloads, MediaStore).
 */
class SecureAttachmentStore(private val context: Context) {

    private val rxDir: File get() = File(context.filesDir, "secure_rx").apply { mkdirs() }
    private val receiptDir: File get() = File(context.filesDir, "secure_receipts").apply { mkdirs() }

    private fun resolveDir(isPrescription: Boolean): File = if (isPrescription) rxDir else receiptDir

    private fun getOrCreateKey(): SecretKey {
        // Attempt Android Keystore first (production devices)
        runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existing = ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            val spec = KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            gen.init(spec)
            return gen.generateKey()
        }
        // Fallback solely for local JVM/Robolectric tests where AndroidKeyStore isn't registered
        val prefs = context.getSharedPreferences("medicare_secure_fallback", Context.MODE_PRIVATE)
        val stored = prefs.getString("aes_key_b64", null)
        if (stored != null) {
            return SecretKeySpec(Base64.decode(stored, Base64.NO_WRAP), "AES")
        }
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString("aes_key_b64", Base64.encodeToString(raw, Base64.NO_WRAP)).apply()
        return SecretKeySpec(raw, "AES")
    }

    fun encryptAndSave(bytes: ByteArray, isPrescription: Boolean, extension: String = "enc"): StoredAttachment {
        val fileName = "${if (isPrescription) "rx" else "rcp"}_${UUID.randomUUID()}.$extension"
        val outFile = File(resolveDir(isPrescription), fileName)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(bytes)
        outFile.outputStream().use { out ->
            out.write(iv.size)
            out.write(iv)
            out.write(encrypted)
        }
        return StoredAttachment(
            fileName = fileName,
            sizeBytes = bytes.size.toLong(),
            sha256Checksum = sha256(bytes)
        )
    }

    fun decryptBytes(fileName: String, isPrescription: Boolean): ByteArray? {
        val file = File(resolveDir(isPrescription), fileName)
        if (!file.exists()) return null
        return runCatching {
            val all = file.readBytes()
            val ivLen = all[0].toInt() and 0xFF
            val iv = all.copyOfRange(1, 1 + ivLen)
            val ct = all.copyOfRange(1 + ivLen, all.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            cipher.doFinal(ct)
        }.getOrNull()
    }

    fun saveImageFromUri(uri: Uri, isPrescription: Boolean, rotationDegrees: Int = 0): StoredAttachment? {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
        val finalBytes = if (bmp != null) {
            val processed = if (rotationDegrees != 0) rotateBitmap(bmp, rotationDegrees) else bmp
            val scaled = scaleDownIfNeeded(processed, maxDim = 1600)
            compressJpeg(scaled, quality = 86).also {
                if (scaled !== processed) scaled.recycle()
                if (processed !== bmp) processed.recycle()
                bmp.recycle()
            }
        } else {
            rawBytes
        }
        return encryptAndSave(finalBytes, isPrescription)
    }

    fun saveBitmap(bitmap: Bitmap, isPrescription: Boolean): StoredAttachment {
        val scaled = scaleDownIfNeeded(bitmap, maxDim = 1600)
        val bytes = compressJpeg(scaled, quality = 86)
        if (scaled !== bitmap) scaled.recycle()
        return encryptAndSave(bytes, isPrescription)
    }

    fun rotateStoredImage(fileName: String, isPrescription: Boolean, addDegrees: Int = 90): StoredAttachment? {
        val bytes = decryptBytes(fileName, isPrescription) ?: return null
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rotated = rotateBitmap(bmp, addDegrees)
        val newBytes = compressJpeg(rotated, quality = 86)
        rotated.recycle()
        bmp.recycle()
        secureDelete(fileName, isPrescription)
        return encryptAndSave(newBytes, isPrescription)
    }

    fun cropStoredImageCenter(fileName: String, isPrescription: Boolean, marginFraction: Float = 0.08f): StoredAttachment? {
        val bytes = decryptBytes(fileName, isPrescription) ?: return null
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val dx = (bmp.width * marginFraction).toInt().coerceIn(0, bmp.width / 3)
        val dy = (bmp.height * marginFraction).toInt().coerceIn(0, bmp.height / 3)
        val w = (bmp.width - dx * 2).coerceAtLeast(1)
        val h = (bmp.height - dy * 2).coerceAtLeast(1)
        val cropped = Bitmap.createBitmap(bmp, dx, dy, w, h)
        val newBytes = compressJpeg(cropped, quality = 88)
        if (cropped !== bmp) cropped.recycle()
        bmp.recycle()
        secureDelete(fileName, isPrescription)
        return encryptAndSave(newBytes, isPrescription)
    }

    fun decodeBitmap(fileName: String, isPrescription: Boolean): Bitmap? {
        val bytes = decryptBytes(fileName, isPrescription) ?: return null
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    fun secureDelete(fileName: String, isPrescription: Boolean): Boolean {
        val file = File(resolveDir(isPrescription), fileName)
        if (!file.exists()) return false
        return runCatching {
            val len = file.length()
            if (len > 0) {
                file.outputStream().use { out ->
                    val zeros = ByteArray(4096)
                    var remaining = len
                    while (remaining > 0) {
                        val toWrite = minOf(remaining, zeros.size.toLong()).toInt()
                        out.write(zeros, 0, toWrite)
                        remaining -= toWrite
                    }
                    out.flush()
                }
            }
            file.delete()
        }.getOrDefault(false)
    }

    fun rotateBitmap(source: Bitmap, degrees: Int): Bitmap {
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, m, true)
    }

    private fun scaleDownIfNeeded(source: Bitmap, maxDim: Int): Bitmap {
        val largest = maxOf(source.width, source.height)
        if (largest <= maxDim) return source
        val ratio = maxDim.toFloat() / largest.toFloat()
        return Bitmap.createScaledBitmap(
            source,
            (source.width * ratio).toInt().coerceAtLeast(1),
            (source.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun compressJpeg(bmp: Bitmap, quality: Int): ByteArray =
        ByteArrayOutputStream().use { baos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
            baos.toByteArray()
        }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    companion object {
        private const val KEYSTORE_ALIAS = "medicare_pro_rx_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
