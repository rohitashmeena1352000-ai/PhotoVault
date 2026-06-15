package com.example.photovault

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var mediaAdapter: MediaAdapter
    private lateinit var folderAdapter: FolderAdapter
    private lateinit var recyclerView: RecyclerView
    private lateinit var tvEmpty: TextView
    private lateinit var tvSelectedCount: TextView
    private lateinit var selectionBar: LinearLayout
    private lateinit var filterChipGroup: ChipGroup
    private lateinit var filterChipsContainer: LinearLayout
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var toolbar: com.google.android.material.appbar.MaterialToolbar
    private lateinit var breadcrumbBar: TextView

    private var allItems = listOf<MediaItem>()
    private var currentFilter = FilterOption.ALL
    private var currentSort = SortOption.DATE_NEWEST
    private var currentFolder: String? = null
    private var currentViewMode = 0 // 0=albums, 1=folders
    private var searchQuery = ""

    private val pickFilesLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        lifecycleScope.launch(Dispatchers.IO) {
            uris.forEach { uri ->
                try { importSingleFile(uri, "Imported") }
                catch (e: Exception) { e.printStackTrace() }
            }
            withContext(Dispatchers.Main) { loadData() }
        }
    }

    private val pickFolderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let {
            contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val root = DocumentFile.fromTreeUri(this, it) ?: return@registerForActivityResult
            lifecycleScope.launch(Dispatchers.IO) {
                importFolder(root, root.name ?: "Folder")
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Folder imported!", Toast.LENGTH_SHORT).show()
                    loadData()
                }
            }
        }
    }

    private var pendingExportItems = listOf<MediaItem>()
    private val exportDirectoryLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { treeUri ->
            lifecycleScope.launch(Dispatchers.IO) {
                exportToDirectory(treeUri, pendingExportItems)
                withContext(Dispatchers.Main) {
                    pendingExportItems = emptyList()
                    Toast.makeText(this@MainActivity, "Export complete!", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initViews()
        setupToolbar()
        setupFilters()
        setupMediaAdapter()
        setupFolderAdapter()
        setupSwipeRefresh()
        setupSelectionBar()
        setupBackCallback()
        loadData()
    }

    private fun setupBackCallback() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    mediaAdapter.selectionMode -> cancelSelection()
                    currentFolder != null -> navigateFolderUp()
                    currentViewMode == 1 -> { currentViewMode = 0; invalidateOptionsMenu(); loadData() }
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    private fun initViews() {
        recyclerView = findViewById(R.id.recyclerView)
        tvEmpty = findViewById(R.id.tvEmpty)
        selectionBar = findViewById(R.id.selectionBar)
        tvSelectedCount = findViewById(R.id.tvSelectedCount)
        filterChipGroup = findViewById(R.id.filterChipGroup)
        filterChipsContainer = findViewById(R.id.filterChipsContainer)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        toolbar = findViewById(R.id.toolbar)
        breadcrumbBar = findViewById(R.id.breadcrumbBar)
        breadcrumbBar.setOnClickListener { navigateFolderUp() }
    }

    private fun setupToolbar() {
        toolbar.title = "Vault"
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(true)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        menu.findItem(R.id.action_view_albums).isVisible = (currentViewMode == 1)
        menu.findItem(R.id.action_view_folders).isVisible = (currentViewMode == 0)
        val searchItem = menu.findItem(R.id.action_search)
        searchItem.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
            override fun onMenuItemActionExpand(item: MenuItem): Boolean {
                filterChipsContainer.visibility = View.GONE
                return true
            }
            override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                filterChipsContainer.visibility = View.VISIBLE
                searchQuery = ""
                refreshDisplay()
                return true
            }
        })
        val searchView = searchItem.actionView as? SearchView
        searchView?.queryHint = "Search photos & videos..."
        searchView?.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                searchQuery = query ?: ""
                refreshDisplay()
                return true
            }
            override fun onQueryTextChange(newText: String?): Boolean {
                searchQuery = newText ?: ""
                refreshDisplay()
                return true
            }
        })
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_import_files -> { pickFiles(); true }
            R.id.action_import_folder -> { pickFolder(); true }
            R.id.action_view_albums -> { currentViewMode = 0; currentFolder = null; invalidateOptionsMenu(); loadData(); true }
            R.id.action_view_folders -> { currentViewMode = 1; invalidateOptionsMenu(); loadData(); true }
            R.id.action_sort -> { showSortDialog(); true }
            R.id.action_change_pin -> { showChangePinDialog(); true }
            R.id.action_settings -> { showSettings(); true }
            R.id.action_lock -> { lockVault(); true }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun setupFilters() {
        filterChipGroup.removeAllViews()
        val options = FilterOption.entries
        options.forEach { filter ->
            val chip = Chip(this)
            chip.text = if (filter.icon.isEmpty()) filter.label else "${filter.icon} ${filter.label}"
            chip.isCheckable = true
            chip.id = View.generateViewId()
            chip.isChecked = filter == currentFilter
            chip.tag = filter
            filterChipGroup.addView(chip)
        }
        filterChipGroup.setOnCheckedStateChangeListener { group, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                val checkedChip = group.findViewById<Chip>(checkedIds[0])
                val filter = checkedChip?.tag as? FilterOption
                if (filter != null) {
                    currentFilter = filter
                    currentFolder = null
                    refreshDisplay()
                }
            }
        }
        filterChipsContainer.visibility = View.VISIBLE
    }

    private fun setupMediaAdapter() {
        mediaAdapter = MediaAdapter(
            onClick = { item ->
                ViewerData.items = getCurrentDisplayItems()
                ViewerData.currentId = item.id
                val intent = Intent(this, ViewMediaActivity::class.java)
                startActivity(intent)
            },
            onLongClick = {
                if (!mediaAdapter.selectionMode) {
                    mediaAdapter.selectionMode = true
                    mediaAdapter.selectedIds.add(it.id)
                    mediaAdapter.notifyDataSetChanged()
                    showSelectionBar()
                }
            },
            onFavoriteClick = { item ->
                lifecycleScope.launch(Dispatchers.IO) {
                    VaultStorage.toggleFavorite(this@MainActivity, item.id)
                    allItems = VaultStorage.loadAll(this@MainActivity)
                    withContext(Dispatchers.Main) {
                        val sorted = getCurrentDisplayItems()
                        mediaAdapter.updateList(sorted)
                    }
                }
            },
            scope = lifecycleScope
        )
        recyclerView.layoutManager = GridLayoutManager(this, 3)
        recyclerView.adapter = mediaAdapter
    }

    private fun setupFolderAdapter() {
        folderAdapter = FolderAdapter(emptyList()) { folder ->
            enterFolder(folder)
        }
    }

    private fun navigateFolderUp() {
        val parent = currentFolder?.let { p ->
            val idx = p.lastIndexOf('/')
            if (idx > 0) p.substring(0, idx) else null
        }
        currentFolder = parent
        if (parent != null) showFolderContents(parent) else showFoldersView()
    }

    private fun enterFolder(folder: String) {
        currentFolder = folder
        showFolderContents(folder)
    }

    private fun getSubfolders(path: String): List<String> {
        val allPaths = getCurrentDisplayItems().map { it.folderPath }.distinct()
        val prefix = if (path.isEmpty()) "" else "$path/"
        return allPaths
            .filter { it.startsWith(prefix) && it != path }
            .mapNotNull { f ->
                val rest = f.removePrefix(prefix)
                val sub = rest.substringBefore('/')
                if (sub.isNotEmpty()) "$prefix$sub" else null
            }
            .distinct()
            .sorted()
    }

    private fun updateBreadcrumb() {
        if (currentFolder == null || currentViewMode == 0) {
            breadcrumbBar.visibility = View.GONE
        } else {
            val parts = currentFolder!!.split('/')
            breadcrumbBar.text = "📁 " + parts.joinToString(" › ")
            breadcrumbBar.visibility = View.VISIBLE
        }
    }

    private fun setupSwipeRefresh() {
        swipeRefresh.setOnRefreshListener {
            loadData()
        }
        swipeRefresh.setColorSchemeResources(
            R.color.primary,
            R.color.secondary
        )
    }

    private fun setupSelectionBar() {
        findViewById<Button>(R.id.btnCancelSelection).setOnClickListener { cancelSelection() }
        findViewById<Button>(R.id.btnSelectAll).setOnClickListener {
            mediaAdapter.selectAll()
            updateSelectionCount()
        }
        findViewById<Button>(R.id.btnInfoSelected).setOnClickListener { showInfoSelected() }
        findViewById<Button>(R.id.btnExportSelected).setOnClickListener { exportSelected() }
        findViewById<Button>(R.id.btnFavoriteSelected).setOnClickListener {
            val selected = mediaAdapter.getSelectedItems()
            if (selected.isNotEmpty()) {
                lifecycleScope.launch(Dispatchers.IO) {
                    selected.forEach { VaultStorage.toggleFavorite(this@MainActivity, it.id) }
                    withContext(Dispatchers.Main) {
                        loadData()
                        cancelSelection()
                    }
                }
            }
        }
        findViewById<Button>(R.id.btnDeleteSelected).setOnClickListener { deleteSelected() }
    }

    private fun loadData() {
        lifecycleScope.launch {
            allItems = VaultStorage.loadAll(this@MainActivity)
            swipeRefresh.isRefreshing = false
            val total = allItems.size
            val photos = allItems.count { !it.isVideo }
            val videos = allItems.count { it.isVideo }
            toolbar.subtitle = "$total items ($photos photos, $videos videos)"
            refreshDisplay()
        }
    }

    private fun refreshDisplay() {
        if (currentViewMode == 0) showAlbumsView()
        else if (currentFolder != null) showFolderContents(currentFolder!!)
        else showFoldersView()
    }

    private fun getCurrentDisplayItems(): List<MediaItem> {
        val filtered = allItems.applySortAndFilter(currentSort, currentFilter)
        return if (searchQuery.isNotBlank()) filtered.search(searchQuery) else filtered
    }

    private fun showAlbumsView() {
        recyclerView.layoutManager = GridLayoutManager(this, 3)
        recyclerView.adapter = mediaAdapter
        val items = getCurrentDisplayItems()
        mediaAdapter.updateList(items)
        tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        recyclerView.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        filterChipsContainer.visibility = View.VISIBLE
    }

    private fun showFoldersView() {
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = folderAdapter
        currentFolder = null
        updateBreadcrumb()
        val displayItems = getCurrentDisplayItems()
        val folders = displayItems.map { it.folderPath }
            .map { it.substringBefore('/') }
            .distinct().sorted()
        val counts = folders.associateWith { f ->
            displayItems.count { it.folderPath == f || it.folderPath.startsWith("$f/") }
        }
        val thumbnails = folders.associateWith { f ->
            displayItems.filter { it.folderPath == f || it.folderPath.startsWith("$f/") }
                .take(4).map { it.id.toString() }
        }
        folderAdapter.update(folders, counts, thumbnails)
        tvEmpty.visibility = if (folders.isEmpty()) View.VISIBLE else View.GONE
        recyclerView.visibility = if (folders.isEmpty()) View.GONE else View.VISIBLE
        filterChipsContainer.visibility = View.GONE
    }

    private fun showFolderContents(folder: String) {
        updateBreadcrumb()
        val displayItems = getCurrentDisplayItems()
        val subfolders = getSubfolders(folder)

        if (subfolders.isNotEmpty()) {
            recyclerView.layoutManager = LinearLayoutManager(this)
            recyclerView.adapter = folderAdapter
            val counts = subfolders.associateWith { f ->
                val prefix = "$f/"
                displayItems.count { it.folderPath.startsWith(prefix) || it.folderPath == f }
            }
            val thumbnails = subfolders.associateWith { f ->
                displayItems.filter { it.folderPath.startsWith(f) }
                    .take(4).map { it.id.toString() }
            }
            folderAdapter.update(subfolders, counts, thumbnails)
            tvEmpty.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
        } else {
            recyclerView.layoutManager = GridLayoutManager(this, 3)
            recyclerView.adapter = mediaAdapter
            val items = displayItems.filter { it.folderPath == folder }
            mediaAdapter.updateList(items)
            tvEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
            recyclerView.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        }
        filterChipsContainer.visibility = View.GONE
    }

    private fun pickFiles() {
        pickFilesLauncher.launch(arrayOf("image/*", "video/*"))
    }

    private fun pickFolder() {
        pickFolderLauncher.launch(null)
    }

    private fun showSortDialog() {
        val sortEntries = SortOption.entries.toList()
        val options = sortEntries.map { it.label }.toTypedArray()
        val current = sortEntries.indexOf(currentSort)
        AlertDialog.Builder(this)
            .setTitle("Sort By")
            .setSingleChoiceItems(options, current) { dialog, which ->
                currentSort = sortEntries[which]
                refreshDisplay()
                dialog.dismiss()
            }.show()
    }

    private fun showChangePinDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(50, 40, 50, 10)
        }

        val oldPinInput = EditText(this).apply {
            hint = "Enter Current PIN"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        layout.addView(oldPinInput)

        val newPinInput = EditText(this).apply {
            hint = "Enter New PIN (min 4 digits)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setPadding(0, 30, 0, 10)
        }
        layout.addView(newPinInput)

        AlertDialog.Builder(this)
            .setTitle("Change Security PIN")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val oldPin = oldPinInput.text.toString()
                val newPin = newPinInput.text.toString()
                if (newPin.length < 4) {
                    Toast.makeText(this, "New PIN must be at least 4 digits.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (PinManager.changePin(this, oldPin, newPin)) {
                    Toast.makeText(this, "PIN updated successfully!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Incorrect current PIN!", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSettings() {
        Toast.makeText(this, "Settings coming soon", Toast.LENGTH_SHORT).show()
    }

    private fun lockVault() {
        startActivity(Intent(this, LockActivity::class.java))
        finishAffinity()
    }

    private fun showSelectionBar() {
        selectionBar.visibility = View.VISIBLE
        updateSelectionCount()
    }

    private fun updateSelectionCount() {
        tvSelectedCount.text = "${mediaAdapter.selectedIds.size} selected"
    }

    private fun cancelSelection() {
        mediaAdapter.clearSelection()
        selectionBar.visibility = View.GONE
    }

    private fun deleteSelected() {
        val selected = mediaAdapter.getSelectedItems()
        if (selected.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("Delete ${selected.size} items?")
            .setMessage("This cannot be undone.")
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch(Dispatchers.IO) {
                    selected.forEach { item ->
                        File(item.encryptedPath).delete()
                        File(cacheDir, "thumb_${item.id}").delete()
                    }
                    VaultStorage.deleteByIds(this@MainActivity, selected.map { it.id }.toSet())
                    withContext(Dispatchers.Main) {
                        cancelSelection()
                        loadData()
                    }
                }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun exportSelected() {
        val selected = mediaAdapter.getSelectedItems()
        if (selected.isEmpty()) return
        pendingExportItems = selected
        exportDirectoryLauncher.launch(null)
    }

    private suspend fun exportToDirectory(treeUri: android.net.Uri, items: List<MediaItem>) {
        val root = DocumentFile.fromTreeUri(this, treeUri) ?: return
        var success = 0
        items.forEach { item ->
            try {
                val encryptedFile = File(item.encryptedPath)
                val tempFile = File(cacheDir, "export_${item.fileName}")
                CryptoHelper.decryptFile(encryptedFile, tempFile)
                val outFile = root.createFile(item.mimeType, "Vault_${item.fileName}")
                outFile?.let { doc ->
                    contentResolver.openOutputStream(doc.uri)?.use { out ->
                        tempFile.inputStream().use { inStream -> inStream.copyTo(out) }
                    }
                    success++
                }
                tempFile.delete()
            } catch (e: Exception) { e.printStackTrace() }
        }
        withContext(Dispatchers.Main) {
            val msg = "Exported $success/${items.size} file${if (items.size != 1) "s" else ""}"
            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
            cancelSelection()
        }
    }

    private fun showInfoSelected() {
        val selected = mediaAdapter.getSelectedItems()
        if (selected.isEmpty()) return
        if (selected.size == 1) {
            val item = selected[0]
            AlertDialog.Builder(this)
                .setTitle("File Info")
                .setMessage(
                    "Name: ${item.fileName}\n" +
                            "Type: ${if (item.isVideo) "Video" else "Photo"}\n" +
                            "Size: ${item.formattedSize()}\n" +
                            "Resolution: ${item.resolution()}\n" +
                            "Added: ${item.formattedDate()}\n" +
                            "Original path: ${item.originalPath}\n" +
                            "Folder: ${item.folderPath}"
                )
                .setPositiveButton("OK", null).show()
        } else {
            val totalSize = selected.sumOf { it.fileSize }
            val sizeStr = if (totalSize < 1024 * 1024) "${totalSize / 1024} KB"
            else String.format("%.1f MB", totalSize / (1024.0 * 1024.0))
            AlertDialog.Builder(this)
                .setTitle("${selected.size} items selected")
                .setMessage("Photos: ${selected.count { !it.isVideo }}\nVideos: ${selected.count { it.isVideo }}\nTotal size: $sizeStr")
                .setPositiveButton("OK", null).show()
        }
    }

    private suspend fun importFolder(dir: DocumentFile, virtualPath: String) {
        dir.listFiles().forEach { file ->
            if (file.isDirectory) importFolder(file, "$virtualPath/${file.name}")
            else {
                val mime = file.type ?: ""
                if (mime.startsWith("image/") || mime.startsWith("video/"))
                    importSingleFile(file.uri, virtualPath, file.name, mime, file.length())
            }
        }
    }

    private suspend fun importSingleFile(
        uri: Uri, folderPath: String,
        nameOverride: String? = null,
        mimeOverride: String? = null,
        sizeOverride: Long? = null
    ) {
        val fileName = nameOverride ?: getFileName(uri) ?: "file_${System.currentTimeMillis()}"
        val mime = mimeOverride ?: contentResolver.getType(uri) ?: ""
        val isVideo = mime.startsWith("video/")
        val secureFolder = File(filesDir, "secure_vault").also { it.mkdirs() }
        val encryptedFile = File(secureFolder, "${System.currentTimeMillis()}_$fileName.enc")
        val temp = File(cacheDir, "temp_$fileName")
        val inputStream = contentResolver.openInputStream(uri)
            ?: throw java.io.IOException("Cannot open file: $fileName")
        inputStream.use { input ->
            FileOutputStream(temp).use { output -> input.copyTo(output) }
        }
        val size = sizeOverride ?: temp.length()
        CryptoHelper.encryptFile(temp, encryptedFile)
        temp.delete()
        val item = MediaItem(
            id = java.util.UUID.randomUUID().mostSignificantBits,
            fileName = fileName,
            encryptedPath = encryptedFile.absolutePath,
            isVideo = isVideo,
            originalPath = uri.toString(),
            folderPath = folderPath,
            fileSize = size,
            dateAdded = System.currentTimeMillis(),
            mimeType = mime
        )
        VaultStorage.save(this@MainActivity, item)
    }

    private fun getFileName(uri: Uri): String? {
        var result: String? = null
        if (uri.scheme == "content") {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index != -1) result = cursor.getString(index)
                }
            }
        }
        return result ?: uri.path?.substringAfterLast('/')
    }

    override fun onResume() {
        super.onResume()
        loadData()
    }
}