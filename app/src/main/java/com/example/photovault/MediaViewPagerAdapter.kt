package com.example.photovault

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.size.Scale
import com.github.chrisbanes.photoview.PhotoView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MediaViewPagerAdapter(
    private val items: List<MediaItem>,
    private val context: Context,
    private val scope: CoroutineScope,
    private val onNavigate: ((Int) -> Unit)? = null,
    private val onFocusToggle: (() -> Unit)? = null
) : RecyclerView.Adapter<MediaViewPagerAdapter.PageViewHolder>() {

    private val players = mutableMapOf<Int, ExoPlayer>()
    private val decryptedPaths = mutableMapOf<Int, File>()

    class PageViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val imageView: PhotoView = view.findViewById(R.id.pageImage)
        val playerView: PlayerView = view.findViewById(R.id.pageVideo)
        val videoController: VideoPlayerController = view.findViewById(R.id.videoController)
        val progressBar: ProgressBar = view.findViewById(R.id.pageProgress)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
        val view = LayoutInflater.from(context)
            .inflate(R.layout.item_viewer_page, parent, false)
        return PageViewHolder(view)
    }

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        val item = items[position]
        holder.progressBar.visibility = View.VISIBLE
        holder.imageView.visibility = View.GONE
        holder.playerView.visibility = View.GONE

        if (item.isVideo) {
            setupVideo(holder, item, position)
        } else {
            setupImage(holder, item, position)
        }
    }

    private fun setupImage(holder: PageViewHolder, item: MediaItem, position: Int) {
        holder.playerView.visibility = View.GONE
        holder.progressBar.visibility = View.GONE
        holder.imageView.visibility = View.VISIBLE

        val tapZone = holder.itemView.findViewById<View>(R.id.imageTapZone)
        tapZone.visibility = View.VISIBLE
        tapZone.setOnClickListener {
            onFocusToggle?.invoke()
        }

        val cacheDir = context.cacheDir
        val thumbFile = File(cacheDir, "thumb_${item.id}")
        val viewFile = File(cacheDir, "view_${item.fileName}")

        if (viewFile.exists()) {
            holder.imageView.load(viewFile) {
                scale(Scale.FIT)
                crossfade(true)
            }
        } else if (thumbFile.exists()) {
            holder.imageView.load(thumbFile) {
                scale(Scale.FIT)
                crossfade(true)
            }
            decryptForView(item, holder.imageView)
        } else {
            decryptForView(item, holder.imageView)
        }
    }

    private fun decryptForView(item: MediaItem, imageView: ImageView) {
        val outFile = File(context.cacheDir, "view_${item.fileName}")
        scope.launch(Dispatchers.IO) {
            try {
                CryptoHelper.decryptFile(File(item.encryptedPath), outFile)
                withContext(Dispatchers.Main) {
                    imageView.load(outFile) {
                        scale(Scale.FIT)
                        crossfade(true)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun setupVideo(holder: PageViewHolder, item: MediaItem, position: Int) {
        holder.imageView.visibility = View.GONE

        val encryptedFile = File(item.encryptedPath)
        val decryptedFile = File(context.cacheDir, "video_${item.fileName}")

        decryptedPaths[position] = decryptedFile

        if (!decryptedFile.exists()) {
            holder.progressBar.visibility = View.VISIBLE
            scope.launch(Dispatchers.IO) {
                try {
                    CryptoHelper.decryptFile(encryptedFile, decryptedFile)
                    withContext(Dispatchers.Main) {
                        holder.progressBar.visibility = View.GONE
                        playVideo(holder, decryptedFile, position)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        holder.progressBar.visibility = View.GONE
                    }
                }
            }
        } else {
            holder.progressBar.visibility = View.GONE
            playVideo(holder, decryptedFile, position)
        }
    }

    private fun playVideo(holder: PageViewHolder, file: File, position: Int) {
        holder.playerView.visibility = View.VISIBLE
        val player = ExoPlayer.Builder(context).build().apply {
            setMediaItem(Media3Item.fromUri(android.net.Uri.fromFile(file).toString()))
            prepare()
            playWhenReady = false
        }
        holder.playerView.player = player
        cleanupPlayer(position)
        players[position] = player

        val item = items[position]
        holder.videoController.visibility = View.VISIBLE
        holder.videoController.setTitle(item.fileName)
        holder.videoController.setOnPrevNextClickListener(
            prev = if (position > 0) {{ onNavigate?.invoke(position - 1) }} else null,
            next = if (position < items.size - 1) {{ onNavigate?.invoke(position + 1) }} else null
        )
        holder.videoController.bindPlayer(player)
    }

    fun cleanupPlayer(position: Int) {
        players.remove(position)?.release()
    }

    fun releaseAll() {
        players.values.forEach { it.release() }
        players.clear()
    }

    fun onPageSelected(position: Int) {
        players.entries.forEach { (pos, player) ->
            if (pos != position) {
                player.pause()
            }
        }
    }

    override fun onViewRecycled(holder: PageViewHolder) {
        super.onViewRecycled(holder)
        holder.imageView.clearAnimation()
        holder.imageView.setImageDrawable(null)
        holder.videoController.visibility = View.GONE
    }
}