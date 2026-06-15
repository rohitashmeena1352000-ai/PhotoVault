package com.example.photovault

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import coil.load
import java.io.File

class FolderAdapter(
    private var folders: List<String>,
    private val onClick: (String) -> Unit
) : RecyclerView.Adapter<FolderAdapter.VH>() {

    private var counts: Map<String, Int> = emptyMap()
    private var thumbnails: Map<String, List<String>> = emptyMap()

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val folderCover: LinearLayout = view.findViewById(R.id.folderCover)
        val folderThumbnail1: ImageView = view.findViewById(R.id.folderThumbnail1)
        val folderThumbnail2: ImageView = view.findViewById(R.id.folderThumbnail2)
        val folderThumbnail3: ImageView = view.findViewById(R.id.folderThumbnail3)
        val folderThumbnail4: ImageView = view.findViewById(R.id.folderThumbnail4)
        val folderIcon: TextView = view.findViewById(R.id.folderIcon)
        val tvName: TextView = view.findViewById(R.id.tvFolderName)
        val tvCount: TextView = view.findViewById(R.id.tvFolderCount)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_folder, parent, false)
        return VH(view)
    }

    override fun getItemCount() = folders.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val folder = folders[position]
        val name = folder.substringAfterLast("/").ifEmpty { folder }
        holder.tvName.text = name
        holder.tvCount.text = "${counts[folder] ?: 0} items"

        val thumbs = thumbnails[folder] ?: emptyList()
        val thumbViews = listOf(
            holder.folderThumbnail1, holder.folderThumbnail2,
            holder.folderThumbnail3, holder.folderThumbnail4
        )

        if (thumbs.isNotEmpty()) {
            holder.folderIcon.visibility = View.GONE
            thumbViews.forEachIndexed { i, iv ->
                if (i < thumbs.size) {
                    iv.visibility = View.VISIBLE
                    val context = holder.itemView.context
                    val cacheFile = File(context.cacheDir, "thumb_${thumbs[i]}")
                    if (cacheFile.exists()) {
                        iv.load(cacheFile) {
                            crossfade(true)
                        }
                    }
                } else {
                    iv.visibility = View.GONE
                }
            }
        } else {
            holder.folderIcon.visibility = View.VISIBLE
            thumbViews.forEach { it.visibility = View.GONE }
        }

        holder.itemView.setOnClickListener { onClick(folder) }
    }

    fun update(newFolders: List<String>, newCounts: Map<String, Int>, newThumbnails: Map<String, List<String>>) {
        val oldFolders = folders
        folders = newFolders
        counts = newCounts
        thumbnails = newThumbnails
        val result = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = oldFolders.size
            override fun getNewListSize() = newFolders.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int) = oldFolders[oldPos] == newFolders[newPos]
            override fun areContentsTheSame(oldPos: Int, newPos: Int) = true
        })
        result.dispatchUpdatesTo(this)
    }

    override fun onViewRecycled(holder: VH) {
        super.onViewRecycled(holder)
        listOf(
            holder.folderThumbnail1, holder.folderThumbnail2,
            holder.folderThumbnail3, holder.folderThumbnail4
        ).forEach { iv ->
            iv.clearAnimation()
            iv.setImageDrawable(null)
        }
    }
}