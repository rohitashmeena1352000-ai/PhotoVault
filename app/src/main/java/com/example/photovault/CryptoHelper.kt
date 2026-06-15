package com.example.photovault

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

object CryptoHelper {
    private const val CHUNK_SIZE = 64 * 1024
    private const val IV_LENGTH = 12
    private const val TAG_LENGTH = 16
    private const val CHUNK_HEADER_SIZE = 4

    fun initialize(context: Context) {
        KeyManager.init(context)
    }

    fun encryptFile(inputFile: File, outputFile: File) {
        FileInputStream(inputFile).use { input ->
            FileOutputStream(outputFile).use { output ->
                val buffer = ByteArray(CHUNK_SIZE)
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } > 0) {
                    val chunk = if (bytesRead == CHUNK_SIZE) buffer else buffer.copyOf(bytesRead)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.ENCRYPT_MODE, KeyManager.getKey())
                    val iv = cipher.iv
                    val encrypted = cipher.doFinal(chunk)
                    output.write(iv)
                    output.write(intToBytes(encrypted.size))
                    output.write(encrypted)
                }
            }
        }
    }

    fun decryptFile(inputFile: File, outputFile: File) {
        FileInputStream(inputFile).use { input ->
            FileOutputStream(outputFile).use { output ->
                val iv = ByteArray(IV_LENGTH)
                val lenBuffer = ByteArray(CHUNK_HEADER_SIZE)
                while (true) {
                    val ivRead = input.read(iv)
                    if (ivRead <= 0) break
                    if (ivRead != IV_LENGTH) throw IllegalStateException("Invalid IV")
                    val lenRead = input.read(lenBuffer)
                    if (lenRead != CHUNK_HEADER_SIZE) throw IllegalStateException("Invalid chunk header")
                    val chunkLen = bytesToInt(lenBuffer)
                    val chunkData = ByteArray(chunkLen)
                    var totalRead = 0
                    while (totalRead < chunkLen) {
                        val read = input.read(chunkData, totalRead, chunkLen - totalRead)
                        if (read == -1) throw IllegalStateException("Unexpected end of file")
                        totalRead += read
                    }
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    val spec = GCMParameterSpec(TAG_LENGTH * 8, iv)
                    cipher.init(Cipher.DECRYPT_MODE, KeyManager.getKey(), spec)
                    val decrypted = cipher.doFinal(chunkData)
                    output.write(decrypted)
                }
            }
        }
    }

    private fun intToBytes(value: Int): ByteArray {
        return ByteArray(CHUNK_HEADER_SIZE).apply {
            this[0] = (value shr 24).toByte()
            this[1] = (value shr 16).toByte()
            this[2] = (value shr 8).toByte()
            this[3] = value.toByte()
        }
    }

    private fun bytesToInt(bytes: ByteArray): Int {
        return ((bytes[0].toInt() and 0xFF) shl 24) or
               ((bytes[1].toInt() and 0xFF) shl 16) or
               ((bytes[2].toInt() and 0xFF) shl 8) or
               (bytes[3].toInt() and 0xFF)
    }
}