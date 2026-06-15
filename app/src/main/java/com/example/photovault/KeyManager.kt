package com.example.photovault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object KeyManager {
    private const val ANDROID_KEY_STORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "vault_master_key"
    private const val KEY_SIZE = 256
    private const val GCM_TAG_LENGTH = 128
    private const val IV_LENGTH = 12

    @Volatile private var secretKey: SecretKey? = null

    @Suppress("UNUSED_PARAMETER")
    fun init(context: Context) {
        if (secretKey != null) return
        synchronized(this) {
            if (secretKey != null) return
            val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
            if (!keyStore.containsAlias(KEY_ALIAS)) {
                generateKey()
            }
            secretKey = keyStore.getKey(KEY_ALIAS, null) as SecretKey
        }
    }

    private fun generateKey() {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE)
            .build()
        keyGenerator.init(spec)
        keyGenerator.generateKey()
    }

    fun encrypt(input: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(input)
        return iv + encrypted
    }

    fun decrypt(input: ByteArray): ByteArray {
        if (input.size < IV_LENGTH) throw IllegalArgumentException("Invalid encrypted data")
        val iv = input.copyOfRange(0, IV_LENGTH)
        val encrypted = input.copyOfRange(IV_LENGTH, input.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val spec = GCMParameterSpec(GCM_TAG_LENGTH, iv)
        cipher.init(Cipher.DECRYPT_MODE, getKey(), spec)
        return cipher.doFinal(encrypted)
    }

    fun getKey(): SecretKey {
        if (secretKey == null) {
            val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
            secretKey = keyStore.getKey(KEY_ALIAS, null) as SecretKey
        }
        return secretKey!!
    }

    fun encryptToBase64(input: ByteArray): String {
        return Base64.encodeToString(encrypt(input), Base64.NO_WRAP)
    }

    fun decryptFromBase64(input: String): ByteArray {
        return decrypt(Base64.decode(input, Base64.NO_WRAP))
    }
}