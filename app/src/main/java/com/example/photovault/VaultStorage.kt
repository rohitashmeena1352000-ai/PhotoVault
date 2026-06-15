package com.example.photovault

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object VaultStorage {

    private val mutex = Mutex()

    private fun getFile(context: Context) = File(context.filesDir, "vault_index.json")

    suspend fun loadAll(context: Context): List<MediaItem> = withContext(Dispatchers.IO) {
        val file = getFile(context)
        if (!file.exists()) return@withContext emptyList()
        try {
            val encryptedText = file.readText()
            val decryptedBytes = KeyManager.decryptFromBase64(encryptedText)
            val arr = JSONArray(String(decryptedBytes))
            (0 until arr.length()).mapNotNull { fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    suspend fun save(context: Context, item: MediaItem) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val all = loadAll(context).toMutableList()
            all.removeAll { it.id == item.id }
            all.add(0, item)
            write(context, all)
        }
    }

    suspend fun deleteByIds(context: Context, ids: Set<Long>) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val all = loadAll(context).filter { it.id !in ids }
            write(context, all)
        }
    }

    suspend fun updateItem(context: Context, item: MediaItem) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val all = loadAll(context).toMutableList()
            val index = all.indexOfFirst { it.id == item.id }
            if (index >= 0) {
                all[index] = item
                write(context, all)
            }
        }
    }

    suspend fun toggleFavorite(context: Context, id: Long): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val all = loadAll(context).toMutableList()
            val index = all.indexOfFirst { it.id == id }
            if (index >= 0) {
                val item = all[index].copy(isFavorite = !all[index].isFavorite)
                all[index] = item
                write(context, all)
                true
            } else false
        }
    }

    suspend fun toggleHidden(context: Context, id: Long): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val all = loadAll(context).toMutableList()
            val index = all.indexOfFirst { it.id == id }
            if (index >= 0) {
                val item = all[index].copy(isHidden = !all[index].isHidden)
                all[index] = item
                write(context, all)
                true
            } else false
        }
    }

    private fun write(context: Context, items: List<MediaItem>) {
        val arr = JSONArray()
        items.forEach { arr.put(toJson(it)) }
        val jsonString = arr.toString()
        val encryptedString = KeyManager.encryptToBase64(jsonString.toByteArray())
        val tempFile = File(context.filesDir, "vault_index.json.tmp")
        tempFile.writeText(encryptedString)
        tempFile.renameTo(getFile(context))
    }

    private fun toJson(item: MediaItem) = JSONObject().apply {
        put("id", item.id)
        put("fileName", item.fileName)
        put("encryptedPath", item.encryptedPath)
        put("isVideo", item.isVideo)
        put("originalPath", item.originalPath)
        put("folderPath", item.folderPath)
        put("fileSize", item.fileSize)
        put("dateAdded", item.dateAdded)
        put("mimeType", item.mimeType)
        put("isFavorite", item.isFavorite)
        put("isHidden", item.isHidden)
        put("albumId", item.albumId ?: JSONObject.NULL)
        put("width", item.width)
        put("height", item.height)
        put("duration", item.duration)
    }

    private fun fromJson(obj: JSONObject): MediaItem? {
        return try {
            MediaItem(
                id = obj.getLong("id"),
                fileName = obj.getString("fileName"),
                encryptedPath = obj.getString("encryptedPath"),
                isVideo = obj.getBoolean("isVideo"),
                originalPath = obj.getString("originalPath"),
                folderPath = obj.getString("folderPath"),
                fileSize = obj.getLong("fileSize"),
                dateAdded = obj.getLong("dateAdded"),
                mimeType = obj.getString("mimeType"),
                isFavorite = obj.optBoolean("isFavorite", false),
                isHidden = obj.optBoolean("isHidden", false),
                albumId = if (obj.has("albumId") && !obj.isNull("albumId")) obj.getLong("albumId") else null,
                width = obj.optInt("width", 0),
                height = obj.optInt("height", 0),
                duration = obj.optLong("duration", 0)
            )
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}