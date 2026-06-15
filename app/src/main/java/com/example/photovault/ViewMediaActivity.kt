package com.example.photovault

import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.animation.AlphaAnimation
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.documentfile.provider.DocumentFile
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.appbar.MaterialToolbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ViewMediaActivity : AppCompatActivity() {

    private lateinit var viewPager: ViewPager2
    private lateinit var adapter: MediaViewPagerAdapter
    private lateinit var tvPosition: TextView
    private lateinit var toolbar: MaterialToolbar
    private lateinit var bottomBar: LinearLayout
    private var items = listOf<MediaItem>()
    private var currentItem: MediaItem? = null
    private var pendingExportItem: MediaItem? = null
    private var isFocusMode = false

    private val exportDirLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { treeUri ->
            pendingExportItem?.let { item ->
                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        val encryptedFile = File(item.encryptedPath)
                        val tempFile = File(cacheDir, "export_${item.fileName}")
                        CryptoHelper.decryptFile(encryptedFile, tempFile)
                        val root = DocumentFile.fromTreeUri(this@ViewMediaActivity, treeUri)
                        val outFile = root?.createFile(item.mimeType, "Vault_${item.fileName}")
                        outFile?.let { doc ->
                            contentResolver.openOutputStream(doc.uri)?.use { out ->
                                tempFile.inputStream().use { inStream -> inStream.copyTo(out) }
                            }
                        }
                        tempFile.delete()
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@ViewMediaActivity, "Exported successfully", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        withContext(Dispatchers.Main) {
                            Toast.makeText(this@ViewMediaActivity, "Export failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_view_media)

        items = ViewerData.items
        if (items.isEmpty()) {
            finish()
            return
        }

        viewPager = findViewById(R.id.viewPager)
        tvPosition = findViewById(R.id.tvPosition)
        toolbar = findViewById(R.id.viewerToolbar)
        bottomBar = findViewById(R.id.viewerBottomBar)

        adapter = MediaViewPagerAdapter(items, this, lifecycleScope,
            onNavigate = { position -> viewPager.setCurrentItem(position, true) },
            onFocusToggle = { toggleFocusMode() }
        )
        viewPager.adapter = adapter
        viewPager.setCurrentItem(ViewerData.getCurrentPosition(), false)
        updatePosition(ViewerData.getCurrentPosition())

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updatePosition(position)
                adapter.onPageSelected(position)
                adapter.cleanupPlayer(position - 1)
                adapter.cleanupPlayer(position + 1)
                if (isFocusMode) toggleFocusMode()
            }
        })

        toolbar.setNavigationOnClickListener { finish() }
        toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_viewer_info) {
                currentItem?.let { showItemInfo(it) }
                true
            } else false
        }

        findViewById<Button>(R.id.btnViewerInfo).setOnClickListener {
            currentItem?.let { showItemInfo(it) }
        }
        findViewById<Button>(R.id.btnViewerShare).setOnClickListener {
            currentItem?.let { shareItem(it) }
        }
        findViewById<Button>(R.id.btnViewerExport).setOnClickListener {
            currentItem?.let { exportItem(it) }
        }
        findViewById<Button>(R.id.btnViewerFavorite).setOnClickListener {
            currentItem?.let { toggleFavorite(it) }
        }
        findViewById<Button>(R.id.btnViewerDelete).setOnClickListener {
            currentItem?.let { deleteItem(it) }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        viewPager.post {
            adapter.notifyDataSetChanged()
        }
    }

    private fun toggleFocusMode() {
        val item = currentItem
        if (item?.isVideo == true) return
        isFocusMode = !isFocusMode
        if (isFocusMode) {
            fadeOutView(toolbar)
            fadeOutView(bottomBar)
            fadeOutView(tvPosition)
        } else {
            fadeInView(toolbar)
            fadeInView(bottomBar)
            fadeInView(tvPosition)
        }
    }

    private fun fadeOutView(view: View) {
        view.animate().alpha(0f).setDuration(200).withEndAction {
            view.visibility = View.GONE
        }.start()
    }

    private fun fadeInView(view: View) {
        view.alpha = 0f
        view.visibility = View.VISIBLE
        view.animate().alpha(1f).setDuration(200).start()
    }

    private fun updateUiForCurrentItem(position: Int) {
        val item = items.getOrNull(position)
        if (item?.isVideo == true) {
            toolbar.visibility = View.GONE
            bottomBar.visibility = View.GONE
            tvPosition.visibility = View.GONE
        } else if (!isFocusMode) {
            toolbar.visibility = View.VISIBLE
            bottomBar.visibility = View.VISIBLE
            tvPosition.visibility = View.VISIBLE
        }
    }

    private fun updatePosition(position: Int) {
        currentItem = items.getOrNull(position)
        tvPosition.text = "${position + 1} / ${items.size}"
        updateFavoriteButton()
        updateTitle()
        updateUiForCurrentItem(position)
    }

    private fun updateTitle() {
        val toolbar = findViewById<MaterialToolbar>(R.id.viewerToolbar)
        toolbar.title = currentItem?.fileName ?: ""
    }

    private fun updateFavoriteButton() {
        val btn = findViewById<Button>(R.id.btnViewerFavorite)
        val isFav = currentItem?.isFavorite ?: false
        btn.text = if (isFav) "★ Unfav" else "☆ Fav"
    }

    private fun showItemInfo(item: MediaItem) {
        AlertDialog.Builder(this)
            .setTitle("File Info")
            .setMessage(
                "Name: ${item.fileName}\n" +
                        "Type: ${if (item.isVideo) "Video" else "Photo"}\n" +
                        "Size: ${item.formattedSize()}\n" +
                        "Resolution: ${item.resolution()}\n" +
                        "Added: ${item.formattedDate()}\n" +
                        "Folder: ${item.folderPath}"
            )
            .setPositiveButton("OK", null).show()
    }

    private fun shareItem(item: MediaItem) {
        lifecycleScope.launch(Dispatchers.IO) {
            val outFile = File(cacheDir, "share_${item.fileName}")
            try {
                CryptoHelper.decryptFile(File(item.encryptedPath), outFile)
                withContext(Dispatchers.Main) {
                    val uri = FileProvider.getUriForFile(
                        this@ViewMediaActivity,
                        "$packageName.fileprovider",
                        outFile
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = if (item.isVideo) "video/*" else "image/*"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, "Share"))
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@ViewMediaActivity, "Error sharing file", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun exportItem(item: MediaItem) {
        pendingExportItem = item
        exportDirLauncher.launch(null)
    }

    private fun toggleFavorite(item: MediaItem) {
        lifecycleScope.launch(Dispatchers.IO) {
            VaultStorage.toggleFavorite(this@ViewMediaActivity, item.id)
            val updatedItems = VaultStorage.loadAll(this@ViewMediaActivity)
            val match = updatedItems.find { it.id == item.id }
            withContext(Dispatchers.Main) {
                if (match != null) {
                    val idx = items.indexOfFirst { it.id == item.id }
                    if (idx >= 0) {
                        val mutable = items.toMutableList()
                        mutable[idx] = match
                        items = mutable
                        currentItem = match
                        updateFavoriteButton()
                    }
                }
            }
        }
    }

    private fun deleteItem(item: MediaItem) {
        AlertDialog.Builder(this)
            .setTitle("Delete this item?")
            .setMessage("This cannot be undone.")
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    File(item.encryptedPath).delete()
                    File(cacheDir, "thumb_${item.id}").delete()
                    File(cacheDir, "view_${item.fileName}").delete()
                    VaultStorage.deleteByIds(this@ViewMediaActivity, setOf(item.id))
                    withContext(Dispatchers.Main) {
                        val pos = ViewerData.getCurrentPosition()
                        items = items.filter { it.id != item.id }
                        ViewerData.items = items
                        if (items.isEmpty()) {
                            finish()
                        } else {
                            adapter = MediaViewPagerAdapter(items, this@ViewMediaActivity, lifecycleScope,
                                onNavigate = { p -> viewPager.setCurrentItem(p, true) },
                                onFocusToggle = { toggleFocusMode() }
                            )
                            viewPager.adapter = adapter
                            updatePosition(pos.coerceAtMost(items.size - 1))
                        }
                    }
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    override fun onDestroy() {
        super.onDestroy()
        adapter.releaseAll()
        cacheDir.listFiles()?.forEach { file ->
            if (file.name.startsWith("view_") || file.name.startsWith("video_") || file.name.startsWith("share_") || file.name.startsWith("export_")) {
                file.delete()
            }
        }
        ViewerData.items = emptyList()
        ViewerData.currentId = 0
    }
}
