package io.github.nikolaevichsmor.avel.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts app state (subscription URLs, node UUIDs) with an Android Keystore
 * AES-256-GCM key. Uses atomic temp-file rename and keeps a .bak copy.
 */
class CryptoStore(private val context: Context) {
    private val keyAlias = "avel_state_aes256"
    private val ivLenBytes = 12
    private val tagBits = 128

    enum class ReadStatus {
        OK,
        MISSING,
        ERROR,
    }

    data class ReadResult(
        val status: ReadStatus,
        val bytes: ByteArray? = null,
    )

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(keyAlias, null)
        if (existing is SecretKey) return existing

        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    fun writeEncrypted(fileName: String, plaintext: ByteArray) {
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ct = cipher.doFinal(plaintext)

            val target = File(context.noBackupFilesDir, fileName)
            val tmp = File(context.noBackupFilesDir, "$fileName.tmp")
            tmp.outputStream().use { out ->
                out.write(iv.size)
                out.write(iv)
                out.write(ct)
                out.flush()
                out.fd.sync()
            }

            if (target.exists() && target.length() >= 16L) {
                copyBackupBestEffort(target, File(context.noBackupFilesDir, "$fileName.bak"))
            }

            if (!tmp.renameTo(target)) {
                target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.delete()
                    error("Failed to atomically replace encrypted store file")
                }
            }
        } finally {
            plaintext.fill(0)
        }
    }

    private fun copyBackupBestEffort(source: File, backup: File) {
        try {
            val bakTmp = File(backup.parentFile, "${backup.name}.tmp")
            source.inputStream().use { input ->
                bakTmp.outputStream().use { out ->
                    input.copyTo(out)
                    out.flush()
                    out.fd.sync()
                }
            }
            if (!bakTmp.renameTo(backup)) {
                backup.delete()
                if (!bakTmp.renameTo(backup)) {
                    bakTmp.delete()
                }
            }
        } catch (_: Exception) {
        }
    }

    fun readEncryptedWithStatus(fileName: String): ReadResult {
        val target = File(context.noBackupFilesDir, fileName)
        val backup = File(context.noBackupFilesDir, "$fileName.bak")
        if (!target.exists() && !backup.exists()) {
            return ReadResult(ReadStatus.MISSING)
        }
        if (target.exists()) {
            try {
                val bytes = decryptFile(target)
                if (bytes != null) return ReadResult(ReadStatus.OK, bytes)
            } catch (_: Exception) {
            }
        }
        if (backup.exists()) {
            try {
                val bytes = decryptFile(backup)
                if (bytes != null) return ReadResult(ReadStatus.OK, bytes)
            } catch (_: Exception) {
            }
        }
        return ReadResult(ReadStatus.ERROR)
    }

    private fun decryptFile(file: File): ByteArray? {
        if (file.length() < 16L) return null
        val blob = file.readBytes()
        val ivLen = blob[0].toInt() and 0xff
        if (ivLen != ivLenBytes || blob.size <= 1 + ivLen) return null
        val iv = blob.copyOfRange(1, 1 + ivLen)
        val ct = blob.copyOfRange(1 + ivLen, blob.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(tagBits, iv))
        return cipher.doFinal(ct)
    }
}
