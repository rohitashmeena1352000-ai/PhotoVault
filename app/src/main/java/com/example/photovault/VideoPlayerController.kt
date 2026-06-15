package com.example.photovault

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

class VideoPlayerController @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val btnBack: ImageButton
    private val tvTitle: TextView
    private val btnPrev: ImageButton
    private val btnNext: ImageButton
    private val btnRotate: ImageButton
    private val btnLock: ImageButton
    private val btnPlayPause: ImageButton
    private val tvCurrentTime: TextView
    private val seekBarProgress: SeekBar
    private val tvTotalTime: TextView
    private val seekBarVolume: SeekBar
    private val seekBarBrightness: SeekBar
    private val slidersContainer: View
    private val seekOverlay: View
    private val seekCircle: View
    private val seekText: TextView

    private var player: ExoPlayer? = null
    private var onPrevClick: (() -> Unit)? = null
    private var onNextClick: (() -> Unit)? = null

    private val progressHandler = Handler(Looper.getMainLooper())
    private val progressRunnable = Runnable { updateProgress() }
    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { hide() }
    private var isSeeking = false
    private var isControlsVisible = true
    var isLocked = false
        private set
    private val gestureDetector: GestureDetector
    private val audioManager: AudioManager

    private var swipeDownY = 0f
    private var swipeZone = 0
    private var lastBrightness = 0.5f
    private var lastVolume = 0

    init {
        LayoutInflater.from(context).inflate(R.layout.layout_video_controller, this, true)
        btnBack = findViewById(R.id.btnControllerBack)
        tvTitle = findViewById(R.id.tvControllerTitle)
        btnPrev = findViewById(R.id.btnControllerPrev)
        btnNext = findViewById(R.id.btnControllerNext)
        btnRotate = findViewById(R.id.btnControllerRotate)
        btnLock = findViewById(R.id.btnControllerLock)
        btnPlayPause = findViewById(R.id.btnControllerPlayPause)
        tvCurrentTime = findViewById(R.id.tvCurrentTime)
        seekBarProgress = findViewById(R.id.seekBarProgress)
        tvTotalTime = findViewById(R.id.tvTotalTime)
        seekBarVolume = findViewById(R.id.seekBarVolume)
        seekBarBrightness = findViewById(R.id.seekBarBrightness)
        slidersContainer = findViewById(R.id.slidersContainer)
        seekOverlay = findViewById(R.id.seekOverlay)
        seekCircle = findViewById(R.id.seekCircle)
        seekText = findViewById(R.id.seekText)

        audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        lastVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        lastBrightness = try {
            val wm = (context as? android.app.Activity)?.window?.attributes?.screenBrightness ?: -1f
            if (wm >= 0f) wm else 0.5f
        } catch (_: Exception) { 0.5f }

        gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (isLocked) return true
                val seekDelta = if (e.x < width / 2) -10000L else 10000L
                player?.let {
                    val newPos = (it.currentPosition + seekDelta).coerceIn(0, it.duration)
                    it.seekTo(newPos)
                    showSeekFeedback(seekDelta)
                }
                resetHideTimer()
                return true
            }
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (isLocked) {
                    showLockHint()
                    return true
                }
                toggleControls()
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                toggleLock()
            }
        })
        gestureDetector.setIsLongpressEnabled(true)

        btnBack.setOnClickListener { (context as? androidx.appcompat.app.AppCompatActivity)?.finish() }
        btnPrev.setOnClickListener { onPrevClick?.invoke() }
        btnNext.setOnClickListener { onNextClick?.invoke() }
        btnPlayPause.setOnClickListener { togglePlayPause(); resetHideTimer() }
        btnRotate.setOnClickListener { cycleOrientation() }
        btnLock.setOnClickListener { toggleLock() }

        seekBarProgress.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser && !isSeeking) {
                    player?.seekTo(progress.toLong())
                    tvCurrentTime.text = formatTime(progress.toLong())
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar) {
                isSeeking = true
                progressHandler.removeCallbacks(progressRunnable)
                hideHandler.removeCallbacks(hideRunnable)
            }
            override fun onStopTrackingTouch(seekBar: SeekBar) {
                isSeeking = false
                progressHandler.post(progressRunnable)
                resetHideTimer()
            }
        })
    }

    private fun cycleOrientation() {
        val activity = context as? Activity ?: return
        when (activity.requestedOrientation) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE -> {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT -> {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            else -> {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
        resetHideTimer()
    }

    private fun toggleLock() {
        isLocked = !isLocked
        if (isLocked) {
            hide()
            btnLock.setImageResource(R.drawable.ic_lock)
        } else {
            btnLock.setImageResource(R.drawable.ic_lock_outline)
        }
    }

    private fun showLockHint() {
        seekText.text = "Locked"
        seekText.textSize = 18f
        seekOverlay.visibility = VISIBLE
        seekOverlay.postDelayed({
            seekOverlay.visibility = GONE
            seekText.textSize = 24f
        }, 800)
    }

    private fun showSeekFeedback(deltaMs: Long) {
        val seconds = deltaMs / 1000
        seekText.text = if (seconds > 0) "+${seconds}s" else "${seconds}s"
        seekCircle.alpha = 0.8f
        seekText.alpha = 1f
        seekOverlay.visibility = VISIBLE

        val fadeOut = AlphaAnimation(1f, 0f).apply {
            duration = 500
            startOffset = 300
            setAnimationListener(object : Animation.AnimationListener {
                override fun onAnimationStart(anim: Animation?) {}
                override fun onAnimationEnd(anim: Animation?) {
                    seekOverlay.visibility = GONE
                }
                override fun onAnimationRepeat(anim: Animation?) {}
            })
        }
        seekCircle.startAnimation(fadeOut)
        seekText.startAnimation(fadeOut)
    }

    fun show() {
        if (isLocked) return
        isControlsVisible = true
        animate().alpha(1f).setDuration(200).start()
        resetHideTimer()
    }

    fun hide() {
        isControlsVisible = false
        animate().alpha(0f).setDuration(500).start()
    }

    private fun toggleControls() {
        if (isControlsVisible) hide() else show()
    }

    private fun resetHideTimer() {
        hideHandler.removeCallbacks(hideRunnable)
        hideHandler.postDelayed(hideRunnable, 3000)
    }

    fun setTitle(title: String) {
        tvTitle.text = title
    }

    fun setOnPrevNextClickListener(prev: (() -> Unit)?, next: (() -> Unit)?) {
        onPrevClick = prev
        onNextClick = next
        btnPrev.visibility = if (prev != null) View.VISIBLE else View.GONE
        btnNext.visibility = if (next != null) View.VISIBLE else View.GONE
    }

    fun bindPlayer(exoPlayer: ExoPlayer) {
        player?.removeListener(playerListener)
        player = exoPlayer
        player?.addListener(playerListener)
        updatePlayPauseIcon()
        progressHandler.post(progressRunnable)
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            updatePlayPauseIcon()
        }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            updatePlayPauseIcon()
        }
    }

    private fun togglePlayPause() {
        player?.let {
            it.playWhenReady = !it.playWhenReady
            updatePlayPauseIcon()
        }
    }

    private fun updatePlayPauseIcon() {
        val isPlaying = player?.playWhenReady == true && player?.playbackState == Player.STATE_READY
        btnPlayPause.setImageResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow)
    }

    private fun updateProgress() {
        player?.let { p ->
            val duration = p.duration
            val position = p.currentPosition
            if (duration > 0 && !isSeeking) {
                seekBarProgress.max = duration.toInt()
                seekBarProgress.progress = position.toInt()
                tvCurrentTime.text = formatTime(position)
                tvTotalTime.text = formatTime(duration)
            }
        }
        progressHandler.postDelayed(progressRunnable, 200)
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = ms / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format("%02d:%02d", minutes, seconds)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (player == null) return super.onTouchEvent(event)
        if (isLocked && event.actionMasked == MotionEvent.ACTION_DOWN) {
            showLockHint()
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                swipeDownY = event.y
                swipeZone = when {
                    event.x < width * 0.35f -> 1
                    event.x > width * 0.65f -> 2
                    else -> 0
                }
                if (swipeZone > 0) {
                    lastBrightness = getBrightness()
                    lastVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                    return true
                }
                gestureDetector.onTouchEvent(event)
                return super.onTouchEvent(event)
            }
            MotionEvent.ACTION_MOVE -> {
                if (swipeZone > 0) {
                    val delta = (swipeDownY - event.y) / height.toFloat()
                    if (swipeZone == 1) {
                        val newBrightness = (lastBrightness + delta).coerceIn(0f, 1f)
                        setBrightness(newBrightness)
                        seekBarBrightness.progress = (newBrightness * 100).toInt()
                    } else {
                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        val newVol = (lastVolume + (delta * maxVol).toInt()).coerceIn(0, maxVol)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                        seekBarVolume.progress = (newVol * 100 / maxVol)
                    }
                    slidersContainer.visibility = View.VISIBLE
                    resetHideTimer()
                    return true
                }
                gestureDetector.onTouchEvent(event)
                return super.onTouchEvent(event)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (swipeZone > 0) {
                    slidersContainer.visibility = View.GONE
                    swipeZone = 0
                    resetHideTimer()
                    return true
                }
                gestureDetector.onTouchEvent(event)
                return super.onTouchEvent(event)
            }
        }
        return super.onTouchEvent(event)
    }

    private fun getBrightness(): Float {
        return try {
            val wm = (context as? android.app.Activity)?.window?.attributes?.screenBrightness ?: -1f
            if (wm >= 0f) wm else 0.5f
        } catch (_: Exception) { 0.5f }
    }

    private fun setBrightness(value: Float) {
        try {
            val activity = context as? android.app.Activity
            val lp = activity?.window?.attributes
            if (lp != null) {
                lp.screenBrightness = value.coerceIn(0f, 1f)
                activity.window.attributes = lp
            }
        } catch (_: Exception) {}
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        progressHandler.removeCallbacks(progressRunnable)
        player?.removeListener(playerListener)
    }
}
