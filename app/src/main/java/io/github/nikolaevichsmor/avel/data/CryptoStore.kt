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
 * AES-256-GCM key. Uses atomic temp-file rename to avoid corrupting state on crash.
 */
class CryptoStore(private val context: Context) {
    private val keyAlias = "avel_state_aes256"
    private val ivLenBytes = 12
    private val tagBits = 128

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
        if (!tmp.renameTo(target)) {
            target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                error("Failed to atomically replace encrypted store file")
            }
        }
        plaintext.fill(0)
    }

    fun readEncrypted(fileName: String): ByteArray? {
        val target = File(context.noBackupFilesDir, fileName)
        if (!target.exists() || target.length() < 16L) return null
        val blob = target.readBytes()
        val ivLen = blob[0].toInt() and 0xff
        if (ivLen != ivLenBytes || blob.size <= 1 + ivLen) return null
        val iv = blob.copyOfRange(1, 1 + ivLen)
        val ct = blob.copyOfRange(1 + ivLen, blob.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(tagBits, iv))
        return cipher.doFinal(ct)
    }
}
