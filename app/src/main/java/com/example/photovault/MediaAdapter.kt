package com.example.photovault

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.AsyncListDiffer
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import coil.load
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MediaAdapter(
    private val onClick: (MediaItem) -> Unit,
    private val onLongClick: (MediaItem) -> Unit,
    private val onFavoriteClick: (MediaItem) -> Unit,
    private val scope: CoroutineScope
) : RecyclerView.Adapter<MediaAdapter.VH>() {

    val selectedIds = mutableSetOf<Long>()
    var selectionMode = false
    private val differ = AsyncListDiffer(this, object : DiffUtil.ItemCallback<MediaItem>() {
        override fun areItemsTheSame(oldItem: MediaItem, newItem: MediaItem) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: MediaItem, newItem: MediaItem) = oldItem == newItem
    })

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: androidx.cardview.widget.CardView = view.findViewById(R.id.card)
        val thumbnail: ImageView = view.findViewById(R.id.thumbnail)
        val videoOverlay: View = view.findViewById(R.id.videoOverlay)
        val playIcon: ImageView = view.findViewById(R.id.playIcon)
        val videoDuration: TextView = view.findViewById(R.id.videoDuration)
        val tvFileName: TextView = view.findViewById(R.id.tvFileName)
        val tvFileInfo: TextView = view.findViewById(R.id.tvFileInfo)
        val checkOverlay: View = view.findViewById(R.id.checkOverlay)
        val checkIcon: ImageView = view.findViewById(R.id.checkIcon)
        val favoriteIcon: ImageView = view.findViewById(R.id.favoriteIcon)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_vault_media, parent, false)
        return VH(view)
    }

    override fun getItemCount() = differ.currentList.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = differ.currentList[position]
        val context = holder.itemView.context

        holder.tvFileName.text = item.fileName
        val infoParts = mutableListOf<String>()
        infoParts.add(item.formattedSize())
        if (item.isVideo) infoParts.add(item.formattedDuration())
        if (item.width > 0) infoParts.add(item.resolution())
        holder.tvFileInfo.text = infoParts.joinToString(" • ")

        holder.videoOverlay.visibility = if (item.isVideo) View.VISIBLE else View.GONE
        holder.playIcon.visibility = if (item.isVideo) View.VISIBLE else View.GONE
        holder.videoDuration.visibility = if (item.isVideo && item.duration > 0) View.VISIBLE else View.GONE
        if (item.duration > 0) holder.videoDuration.text = item.formattedDuration()

        holder.favoriteIcon.visibility = if (item.isFavorite) View.VISIBLE else View.GONE

        val isSelected = selectedIds.contains(item.id)
        holder.checkOverlay.visibility = if (selectionMode) View.VISIBLE else View.GONE
        holder.checkIcon.visibility = if (isSelected) View.VISIBLE else View.INVISIBLE

        loadThumbnail(context, holder.thumbnail, item)

        holder.itemView.setOnClickListener {
            if (selectionMode) {
                if (selectedIds.contains(item.id)) selectedIds.remove(item.id)
                else selectedIds.add(item.id)
                notifyItemChanged(position)
            } else onClick(item)
        }

        holder.itemView.setOnLongClickListener {
            if (!selectionMode) {
                onLongClick(item)
            }
            true
        }

        holder.favoriteIcon.setOnClickListener {
            onFavoriteClick(item)
        }
    }

    private fun loadThumbnail(context: Context, imageView: ImageView, item: MediaItem) {
        val cacheFile = File(context.cacheDir, "thumb_${item.id}")
        if (cacheFile.exists() && !item.isVideo) {
            imageView.load(cacheFile) {
                crossfade(true)
            }
        } else if (item.isVideo) {
            imageView.setImageResource(android.R.drawable.ic_media_play)
        } else {
            imageView.setImageResource(android.R.drawable.ic_menu_gallery)
            generateThumbnail(context, imageView, item)
        }
    }

    private fun generateThumbnail(context: Context, imageView: ImageView, item: MediaItem) {
        val cacheFile = File(context.cacheDir, "thumb_${item.id}")
        val encryptedFile = File(item.encryptedPath)

        scope.launch(Dispatchers.IO) {
            try {
                CryptoHelper.decryptFile(encryptedFile, cacheFile)
                val options = android.graphics.BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                    android.graphics.BitmapFactory.decodeFile(cacheFile.absolutePath, this)
                }
                val sampleSize = calculateInSampleSize(options, 200, 200)
                options.inJustDecodeBounds = false
                options.inSampleSize = sampleSize
                val bitmap = android.graphics.BitmapFactory.decodeFile(cacheFile.absolutePath, options)
                if (bitmap != null) {
                    val thumb = android.media.ThumbnailUtils.extractThumbnail(
                        bitmap,
                        200, 200
                    )
                    withContext(Dispatchers.Main) {
                        imageView.load(thumb) {
                            crossfade(true)
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun calculateInSampleSize(options: android.graphics.BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
        var inSampleSize = 1
        if (options.outHeight > reqHeight || options.outWidth > reqWidth) {
            val halfHeight = options.outHeight / 2
            val halfWidth = options.outWidth / 2
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    fun updateList(newItems: List<MediaItem>) {
        differ.submitList(newItems)
    }

    fun selectAll() {
        selectedIds.addAll(differ.currentList.map { it.id })
        notifyItemRangeChanged(0, itemCount)
    }

    fun clearSelection() {
        selectedIds.clear()
        selectionMode = false
        notifyItemRangeChanged(0, itemCount)
    }

    fun getSelectedItems(): List<MediaItem> = differ.currentList.filter { selectedIds.contains(it.id) }

    override fun onViewRecycled(holder: VH) {
        super.onViewRecycled(holder)
        holder.thumbnail.clearAnimation()
        holder.thumbnail.setImageDrawable(null)
    }
}