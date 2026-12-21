package app.entinyflow.videofeed.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.TextureView
import android.view.TouchDelegate
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.media3.common.C
import app.entinyflow.videofeed.J
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.DialogObject
import org.telegram.messenger.FileLoader
import org.telegram.messenger.FileLog
import org.telegram.messenger.FileStreamLoadOperation
import org.telegram.messenger.ImageLoader
import org.telegram.messenger.ImageLocation
import org.telegram.messenger.MessageObject
import org.telegram.messenger.R
import org.telegram.messenger.video.VideoPlayerRewinder
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.SimpleTextView
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.AspectRatioFrameLayout
import org.telegram.tgnet.tl.TL_iv
import org.telegram.ui.Components.BackupImageView
import org.telegram.ui.Components.CubicBezierInterpolator
import org.telegram.ui.Components.GroupedPhotosListView
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RadialProgressView
import org.telegram.ui.Components.SeekSpeedDrawable
import org.telegram.ui.Components.VideoForwardDrawable
import org.telegram.ui.Components.VideoPlayer
import org.telegram.ui.Components.VideoPlayerSeekBar
import java.io.File
import java.util.Locale

// entiny: one full-screen page of the vertical video feed; playback reuses stock VideoPlayer,
// VideoPlayerSeekBar and VideoPlayerRewinder so gestures match the in-chat player
class VideoFeedCell(
    context: Context,
    private val currentAccount: Int,
    private val resourceProvider: Theme.ResourcesProvider?,
    private val callbacks: Callbacks,
) : FrameLayout(context) {

    interface Callbacks {
        fun onShare(message: MessageObject)
        fun onJump(message: MessageObject)
        fun onMuteChanged(muted: Boolean)
        fun onShown(message: MessageObject)
        fun onSwitchTo(message: MessageObject)
        fun onPlaybackState(active: Boolean)
        fun onControlsVisibilityChanged(visible: Boolean)
        fun isMuted(): Boolean
    }

    private var message: MessageObject? = null
    private var videoPlayer: VideoPlayer? = null
    private var prepared = false
    private var released = true
    private var manuallyPaused = false
    private var isCurrent = false
    private var boundKey = ""
    private var ticker: Runnable? = null
    private var zoomScale = 1f
    private var zoomTx = 0f
    private var zoomTy = 0f
    private var panLastX = 0f
    private var panLastY = 0f
    private var playbackSpeed = 1f
    private var zoomAnimator: ValueAnimator? = null

    private val rewinder = VideoPlayerRewinder(null)
    private val forwardDrawable = VideoForwardDrawable(false)
    private lateinit var seekSpeedDrawable: SeekSpeedDrawable
    private lateinit var seekBarHelper: VideoPlayerSeekBar

    private val aspectContainer: AspectRatioFrameLayout
    private val thumbView: BackupImageView
    private val textureView: TextureView
    private val centerPlay: ImageView
    private val buffering: RadialProgressView
    private val bottomBar: LinearLayout
    private lateinit var scrim: View
    private lateinit var rail: LinearLayout
    private lateinit var playPauseButton: ImageView
    private var controlsVisible = true
    private val hideControlsRunnable = Runnable { setControlsVisible(false) }
    private val sourceLabel: SimpleTextView
    private val captionLabel: SimpleTextView
    private val timeLabel: TextView
    private lateinit var seekBarHost: View
    private val albumStrip: GroupedPhotosListView
    private var album: app.entinyflow.videofeed.helpers.VideoFeedAlbum.Album? = null
    private var pendingSwitch: MessageObject? = null
    private val switchCommitRunnable = Runnable {
        val target = pendingSwitch
        pendingSwitch = null
        target?.let(callbacks::onSwitchTo)
    }
    private val shareButton: ImageView
    private val muteButton: ImageView
    private val jumpButton: ImageView
    private val speedButton: TextView

    init {
        setBackgroundColor(Color.BLACK)

        aspectContainer = AspectRatioFrameLayout(context)
        aspectContainer.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT)
        addView(aspectContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))

        thumbView = BackupImageView(context)
        thumbView.setAspectFit(true)
        aspectContainer.addView(thumbView, LayoutHelper.createFrameMatchParent())

        textureView = TextureView(context)
        textureView.setOpaque(false)
        aspectContainer.addView(textureView, LayoutHelper.createFrameMatchParent())

        buffering = RadialProgressView(context)
        buffering.setSize(AndroidUtilities.dp(40f))
        buffering.visibility = View.GONE
        addView(buffering, LayoutHelper.createFrame(64, 64, Gravity.CENTER))

        centerPlay = ImageView(context)
        centerPlay.setImageResource(R.drawable.ic_play)
        centerPlay.scaleType = ImageView.ScaleType.CENTER
        centerPlay.setColorFilter(Color.WHITE)
        centerPlay.visibility = View.GONE
        addView(centerPlay, LayoutHelper.createFrame(64, 64, Gravity.CENTER))

        scrim = View(context)
        scrim.setBackground(GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Color.TRANSPARENT, ColorUtils.setAlphaComponent(Color.BLACK, 140))
        ))
        // Reduce scrim height to not cover too much of the video
        addView(scrim, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 180, Gravity.BOTTOM))

        bottomBar = LinearLayout(context)
        bottomBar.orientation = LinearLayout.VERTICAL
        val bottomMargin = 8f + (AndroidUtilities.navigationBarHeight / AndroidUtilities.density).coerceAtLeast(20f)
        val bottomBarParams = LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat(), Gravity.BOTTOM or Gravity.START, 16f, 0f, 16f, bottomMargin)
        addView(bottomBar, bottomBarParams)

        sourceLabel = SimpleTextView(context)
        sourceLabel.setTextSize(18)
        sourceLabel.setTypeface(Typeface.DEFAULT_BOLD)
        sourceLabel.setTextColor(Color.WHITE)
        sourceLabel.setEllipsizeByGradient(true)
        sourceLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)
        bottomBar.addView(sourceLabel, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT))

        captionLabel = SimpleTextView(context)
        captionLabel.setTextSize(16)
        captionLabel.setTextColor(Color.WHITE)
        captionLabel.setMaxLines(1)
        captionLabel.setEllipsizeByGradient(true)
        captionLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)
        bottomBar.addView(captionLabel, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 4f, 0f, 0f, 0f))

        albumStrip = GroupedPhotosListView(context, AndroidUtilities.dp(10f))
        // entiny: stock draws a translucent black bar behind thumbnails; swap its paint for a transparent one
        try {
            val paintField = GroupedPhotosListView::class.java.getDeclaredField("backgroundPaint")
            paintField.isAccessible = true
            paintField.set(albumStrip, object : Paint() {
                override fun setAlpha(alpha: Int) {}
            }.apply { color = Color.TRANSPARENT })
        } catch (ignored: Throwable) {
        }
        albumStrip.visibility = View.GONE
        albumStrip.isClickable = true
        albumStrip.setDelegate(object : GroupedPhotosListView.GroupedPhotosListViewDelegate {
            override fun getCurrentIndex(): Int = album?.currentIndex ?: 0
            override fun getCurrentAccount(): Int = this@VideoFeedCell.currentAccount
            override fun getAvatarsDialogId(): Long = 0L
            override fun getSlideshowMessageId(): Int = 0
            override fun getImagesArrLocations(): ArrayList<ImageLocation>? = null
            override fun getImagesArr(): ArrayList<MessageObject>? = album?.messages
            override fun getPageBlockArr(): List<TL_iv.PageBlock>? = null
            override fun getParentObject(): Any? = null
            override fun setCurrentIndex(index: Int) {
                pendingSwitch = album?.messages?.getOrNull(index)
                albumStrip.removeCallbacks(switchCommitRunnable)
                albumStrip.postDelayed(switchCommitRunnable, 120)
            }
            override fun onShowAnimationStart() {
                albumStrip.requestLayout()
            }
            override fun onStopScrolling() {
                commitPendingSwitch()
            }
            override fun validGroupId(groupId: Long): Boolean = true
            override fun forceAll(): Boolean = false
        })
        addView(albumStrip, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 68, Gravity.BOTTOM))

        val seekRow = LinearLayout(context)
        seekRow.orientation = LinearLayout.HORIZONTAL
        seekRow.gravity = Gravity.CENTER_VERTICAL
        bottomBar.addView(seekRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT.toFloat(), 40f))

        seekBarHost = object : View(context) {
            override fun onDraw(canvas: Canvas) {
                seekBarHelper.draw(canvas, this)
            }

            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                seekBarHelper.setSize((w - AndroidUtilities.dp(18f)).coerceAtLeast(1), h)
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (seekBarHelper.onTouch(event.action, event.x - AndroidUtilities.dp(2f), event.y)) {
                    if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    invalidate()
                    return true
                }
                return false
            }
        }
        seekBarHelper = VideoPlayerSeekBar(seekBarHost)
        seekBarHelper.setHorizontalPadding(AndroidUtilities.dp(2f))
        seekBarHelper.setColors(0x33ffffff.toInt(), 0x33ffffff.toInt(), Color.WHITE, Color.WHITE, Color.WHITE, 0x59ffffff.toInt())
        seekBarHelper.setDelegate(object : VideoPlayerSeekBar.SeekBarDelegate {
            override fun onSeekBarDrag(progress: Float) {
                val p = videoPlayer ?: return
                val dur = p.duration
                if (dur > 0) {
                    p.seekTo((dur * progress).toLong())
                    updateSeekUi()
                }
            }

            override fun onSeekBarContinuousDrag(progress: Float) {
                val p = videoPlayer ?: return
                val dur = p.duration
                if (dur > 0) {
                    setTimeText("${formatTime((dur * progress).toLong())} / ${formatTime(dur)}")
                }
                seekBarHost.invalidate()
            }
        })
        playPauseButton = ImageView(context)
        playPauseButton.setImageResource(R.drawable.ic_play)
        playPauseButton.scaleType = ImageView.ScaleType.CENTER
        playPauseButton.setColorFilter(Color.WHITE)
        playPauseButton.setOnClickListener { togglePlayback() }
        seekRow.addView(playPauseButton, LinearLayout.LayoutParams(AndroidUtilities.dp(24f), AndroidUtilities.dp(24f)))

        seekBarHost.isClickable = true
        val barParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        barParams.setMargins(AndroidUtilities.dp(8f), 0, AndroidUtilities.dp(4f), 0)
        seekRow.addView(seekBarHost, barParams)

        timeLabel = TextView(context)
        timeLabel.setTextSize(14f)
        timeLabel.setTextColor(Color.WHITE)
        timeLabel.isSingleLine = true
        timeLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)
        seekRow.addView(timeLabel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        rail = LinearLayout(context)
        rail.orientation = LinearLayout.VERTICAL
        rail.gravity = Gravity.CENTER_HORIZONTAL
        // padding makes room for the expanded touch rects below so they stay inside rail bounds
        val railPad = AndroidUtilities.dp(8f)
        rail.setPadding(railPad.toInt(), railPad.toInt(), railPad.toInt(), railPad.toInt())
        addView(rail, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT.toFloat(), LayoutHelper.WRAP_CONTENT.toFloat(), Gravity.END or Gravity.CENTER_VERTICAL, 0f, 0f, 12f, 0f))

        shareButton = railButton(R.drawable.media_share)
        armManualClick(shareButton) { message?.let(callbacks::onShare) }
        rail.addView(shareButton, LayoutHelper.createLinear(52, 52, Gravity.CENTER_HORIZONTAL, 0, 6, 0, 6))

        muteButton = railButton(R.drawable.media_mute)
        armManualClick(muteButton) {
            val muted = !callbacks.isMuted()
            callbacks.onMuteChanged(muted)
            applyMute(muted)
        }
        rail.addView(muteButton, LayoutHelper.createLinear(52, 52, Gravity.CENTER_HORIZONTAL, 0, 6, 0, 6))

        speedButton = TextView(context)
        speedButton.text = "1x"
        speedButton.textSize = 13f
        speedButton.setTextColor(Color.WHITE)
        speedButton.gravity = Gravity.CENTER
        speedButton.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ColorUtils.setAlphaComponent(Color.BLACK, 60))
        }
        speedButton.setPadding(AndroidUtilities.dp(6f), AndroidUtilities.dp(4f), AndroidUtilities.dp(6f), AndroidUtilities.dp(4f))
        armManualClick(speedButton) {
            val speeds = floatArrayOf(0.5f, 1f, 1.5f, 2f)
            var cur = speeds.indexOfFirst { kotlin.math.abs(it - playbackSpeed) < 0.01f }
            if (cur < 0) cur = 1
            playbackSpeed = speeds[(cur + 1) % speeds.size]
            videoPlayer?.setPlaybackSpeed(playbackSpeed)
            speedButton.text = speedLabel(playbackSpeed)
        }
        rail.addView(speedButton, LayoutHelper.createLinear(52, 52, Gravity.CENTER_HORIZONTAL, 0, 6, 0, 6))

        jumpButton = railButton(R.drawable.filled_open_message)
        armManualClick(jumpButton) { message?.let(callbacks::onJump) }
        rail.addView(jumpButton, LayoutHelper.createLinear(52, 52, Gravity.CENTER_HORIZONTAL, 0, 6, 0, 6))

        // widen each rail button's touch target by 8dp on every side; hit rects are
        // resolved lazily per event because the rail re-lays out when its bottom
        // margin tracks bottomBar, and overlapping expansions go to the closest button
        rail.touchDelegate = object : TouchDelegate(Rect(), rail) {
            override fun onTouchEvent(event: MotionEvent): Boolean {
                val x = event.x.toInt()
                val y = event.y.toInt()
                var best: View? = null
                var bestDist = Int.MAX_VALUE
                for (i in 0 until rail.childCount) {
                    val child = rail.getChildAt(i)
                    val rect = Rect()
                    child.getHitRect(rect)
                    rect.inset(-railPad.toInt(), -railPad.toInt())
                    if (rect.contains(x, y)) {
                        val dx = x - rect.centerX()
                        val dy = y - rect.centerY()
                        val dist = dx * dx + dy * dy
                        if (dist < bestDist) {
                            bestDist = dist
                            best = child
                        }
                    }
                }
                val child = best ?: return false
                event.offsetLocation(-child.left.toFloat(), -child.top.toFloat())
                val handled = child.dispatchTouchEvent(event)
                event.offsetLocation(child.left.toFloat(), child.top.toFloat())
                return handled
            }
        }

        val speedHost = object : View(context) {
            override fun onDraw(canvas: Canvas) {
                seekSpeedDrawable.setBounds(0, 0, width, height)
                seekSpeedDrawable.draw(canvas)
                forwardDrawable.setBounds(aspectContainer.left, aspectContainer.top, aspectContainer.right, aspectContainer.bottom)
                forwardDrawable.draw(canvas)
            }
        }
        addView(speedHost, LayoutHelper.createFrameMatchParent())
        seekSpeedDrawable = SeekSpeedDrawable({ speedHost.invalidate() }, false, false)
        forwardDrawable.setDelegate(object : VideoForwardDrawable.VideoForwardDrawableDelegate {
            override fun onAnimationEnd() {}
            override fun invalidate() {
                speedHost.invalidate()
            }
        })

        val gesture = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                val r = AndroidUtilities.dp(50f)
                if (centerPlay.visibility == View.VISIBLE &&
                    kotlin.math.abs(e.x - width / 2f) < r && kotlin.math.abs(e.y - height / 2f) < r
                ) {
                    togglePlayback()
                    if (videoPlayer?.isPlaying() == true) scheduleControlsHide() else AndroidUtilities.cancelRunOnUIThread(hideControlsRunnable)
                    return true
                }
                setControlsVisible(!controlsVisible)
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val w = width.coerceAtLeast(1)
                val x = e.x
                if (x < w / 3f || x >= w * 2f / 3f) {
                    val p = videoPlayer ?: return false
                    if (!p.isPlayerPrepared()) return false
                    val dur = p.duration
                    val pos = p.currentPosition
                    if (dur <= 15000 || pos == C.TIME_UNSET) return false
                    val forward = x >= w * 2f / 3f
                    if (forward && dur - pos <= 10000) return false
                    val target = (pos + if (forward) 10_000L else -10_000L).coerceIn(0L, dur)
                    if (target == pos) return false
                    forwardDrawable.setOneShootAnimation(true)
                    forwardDrawable.setLeftSide(!forward)
                    forwardDrawable.addTime(10_000L)
                    speedHost.invalidate()
                    p.seekTo(target)
                    updateSeekUi()
                    return true
                }
                if (zoomScale <= 1f) {
                    animateZoomTo(3f, (width / 2f - x) * 2f, (height / 2f - e.y) * 2f)
                } else {
                    animateZoomTo(1f, 0f, 0f)
                }
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                val p = videoPlayer ?: return
                val dur = p.duration
                if (!p.isPlayerPrepared() || dur == C.TIME_UNSET || dur < 8000) return
                val forward = e.x > width / 3f
                parent?.requestDisallowInterceptTouchEvent(true)
                rewinder.startRewind(p, forward, e.x, playbackSpeed, seekSpeedDrawable)
            }
        })
        val scaleGesture = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoomAnimator?.cancel()
                zoomScale = (zoomScale * detector.scaleFactor).coerceIn(1f, 4f)
                if (zoomScale <= 1f) {
                    zoomScale = 1f
                    zoomTx = 0f
                    zoomTy = 0f
                }
                applyZoom()
                return true
            }
        })
        setOnTouchListener { _, ev ->
            gesture.onTouchEvent(ev)
            scaleGesture.onTouchEvent(ev)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    panLastX = ev.x
                    panLastY = ev.y
                    if (zoomScale > 1f) parent?.requestDisallowInterceptTouchEvent(true)
                    if (controlsVisible && videoPlayer?.isPlaying() == true) {
                        AndroidUtilities.cancelRunOnUIThread(hideControlsRunnable)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (rewinder.rewinding) {
                        rewinder.setX(ev.x)
                    }
                    if (zoomScale > 1f && ev.pointerCount == 1) {
                        zoomTx += ev.x - panLastX
                        zoomTy += ev.y - panLastY
                        applyZoom()
                    }
                    panLastX = ev.x
                    panLastY = ev.y
                    if (zoomScale > 1f || scaleGesture.isInProgress || ev.pointerCount > 1 || rewinder.rewinding) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    performClick()
                    if (rewinder.rewinding) {
                        rewinder.cancelRewind()
                    }
                    if (controlsVisible && videoPlayer?.isPlaying() == true) {
                        scheduleControlsHide()
                    }
                }
            }
            true
        }
        isClickable = true
    }

    private fun applyZoom() {
        aspectContainer.scaleX = zoomScale
        aspectContainer.scaleY = zoomScale
        aspectContainer.pivotX = aspectContainer.width / 2f
        aspectContainer.pivotY = aspectContainer.height / 2f
        val maxX = (aspectContainer.width * (zoomScale - 1f) / 2f).coerceAtLeast(0f)
        val maxY = (aspectContainer.height * (zoomScale - 1f) / 2f).coerceAtLeast(0f)
        aspectContainer.translationX = zoomTx.coerceIn(-maxX, maxX)
        aspectContainer.translationY = zoomTy.coerceIn(-maxY, maxY)
    }

    private fun animateZoomTo(targetScale: Float, targetTx: Float, targetTy: Float) {
        zoomAnimator?.cancel()
        val s = targetScale.coerceIn(1f, 4f)
        val maxX = aspectContainer.width * (s - 1f) / 2f
        val maxY = aspectContainer.height * (s - 1f) / 2f
        val tx = targetTx.coerceIn(-maxX, maxX)
        val ty = targetTy.coerceIn(-maxY, maxY)
        val fromS = zoomScale
        val fromX = zoomTx
        val fromY = zoomTy
        if (kotlin.math.abs(fromS - s) < 0.01f && kotlin.math.abs(fromX - tx) < 1f && kotlin.math.abs(fromY - ty) < 1f) {
            zoomScale = s
            zoomTx = tx
            zoomTy = ty
            applyZoom()
            return
        }
        zoomAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 300
            interpolator = CubicBezierInterpolator.EASE_OUT_QUINT
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                zoomScale = fromS + (s - fromS) * t
                zoomTx = fromX + (tx - fromX) * t
                zoomTy = fromY + (ty - fromY) * t
                applyZoom()
            }
            start()
        }
    }

    private fun resetZoom() {
        zoomAnimator?.cancel()
        zoomScale = 1f
        zoomTx = 0f
        zoomTy = 0f
        applyZoom()
    }

    // The framework occasionally drops the click after a complete tap (the press
    // state gets cancelled by a mid-gesture rebind/layout pass), so if the system
    // didn't consume the tap in time we re-issue performClick ourselves.
    private fun armManualClick(v: View, onTap: () -> Unit) {
        var armed = false
        var consumed = false
        var downX = 0f
        var downY = 0f
        val slop = ViewConfiguration.get(v.context).scaledTouchSlop.toFloat()
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    armed = true
                    consumed = false
                    downX = ev.x
                    downY = ev.y
                }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(ev.x - downX) > slop || kotlin.math.abs(ev.y - downY) > slop) armed = false
                }
                MotionEvent.ACTION_UP -> {
                    val ok = armed &&
                        ev.x >= 0f && ev.y >= 0f && ev.x < view.width && ev.y < view.height
                    armed = false
                    if (ok) {
                        view.postDelayed({
                            if (!consumed) {
                                consumed = true
                                view.performClick()
                            }
                        }, 120)
                    }
                }
                MotionEvent.ACTION_CANCEL -> armed = false
            }
            false
        }
        v.setOnClickListener {
            consumed = true
            onTap()
        }
    }

    private fun railButton(res: Int): ImageView {
        val iv = ImageView(context)
        iv.setImageResource(res)
        iv.scaleType = ImageView.ScaleType.CENTER
        iv.setColorFilter(Color.WHITE)
        iv.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ColorUtils.setAlphaComponent(Color.BLACK, 60))
        }
        iv.setPadding(AndroidUtilities.dp(10f), AndroidUtilities.dp(10f), AndroidUtilities.dp(10f), AndroidUtilities.dp(10f))
        return iv
    }

    fun bind(mo: MessageObject, current: Boolean) {
        val key = mo.getDialogId().toString() + ":" + mo.id
        val same = key == boundKey && message === mo
        message = mo
        boundKey = key
        isCurrent = current
        released = false
        if (!same) cancelDownloadPoll()

        val doc = mo.getDocument()
        thumbView.animate().cancel()
        thumbView.alpha = 1f
        if (doc != null) {
            val highThumb = FileLoader.getClosestPhotoSizeWithSize(doc.thumbs, 720, false, null, true)
                ?: FileLoader.getClosestPhotoSizeWithSize(doc.thumbs, 720)
            val smallThumb = FileLoader.getClosestPhotoSizeWithSize(doc.thumbs, 90)
            var strippedDrawable: Drawable? = null
            if (doc.thumbs != null) {
                for (ps in doc.thumbs) {
                    if (ps is TLRPC.TL_photoStrippedSize && ps.bytes != null && ps.bytes.isNotEmpty()) {
                        try {
                            val bmp = ImageLoader.getStrippedPhotoBitmap(ps.bytes, "b")
                            if (bmp != null) {
                                strippedDrawable = BitmapDrawable(context.resources, bmp)
                            }
                        } catch (_: Throwable) {
                        }
                        break
                    }
                }
            }
            val thumbLoc = if (smallThumb != null && smallThumb !== highThumb && smallThumb !is TLRPC.TL_photoStrippedSize) {
                ImageLocation.getForDocument(smallThumb, doc)
            } else {
                null
            }
            if (highThumb != null) {
                thumbView.setImage(
                    ImageLocation.getForDocument(highThumb, doc), "720_1280",
                    thumbLoc, if (thumbLoc != null) "90_90" else null,
                    strippedDrawable, null, null, 0, mo
                )
            } else if (strippedDrawable != null) {
                thumbView.setImageDrawable(strippedDrawable)
            } else {
                thumbView.setImageBitmap(null)
            }
            thumbView.visibility = View.VISIBLE
            val attr = videoAttr(doc)
            val w = attr?.w ?: highThumb?.w ?: smallThumb?.w ?: 0
            val h = attr?.h ?: highThumb?.h ?: smallThumb?.h ?: 0
            if (w > 0 && h > 0) {
                aspectContainer.setAspectRatio(w.toFloat() / h.toFloat(), 0)
            }
        } else {
            thumbView.setImageBitmap(null)
            thumbView.visibility = View.GONE
        }

        sourceLabel.text = DialogObject.getName(currentAccount, mo.getDialogId())
        val caption = mo.caption?.toString() ?: mo.messageText?.toString() ?: ""
        captionLabel.text = caption
        captionLabel.visibility = if (caption.isEmpty()) View.GONE else View.VISIBLE

        applyMute(callbacks.isMuted())
        playbackSpeed = 1f
        speedButton.text = speedLabel(1f)

        controlsVisible = true
        bottomBar.alpha = 1f
        bottomBar.translationY = 0f
        bottomBar.visibility = View.VISIBLE
        scrim.alpha = 1f
        scrim.visibility = View.VISIBLE
        rail.alpha = 1f
        rail.visibility = View.VISIBLE
        AndroidUtilities.cancelRunOnUIThread(hideControlsRunnable)

        if (!same) {
            prepared = false
            manuallyPaused = false
            playbackError = false
            resetZoom()
            videoPlayer?.setPlaybackSpeed(1f)
            buffering.visibility = View.GONE
            centerPlay.setImageResource(R.drawable.ic_play)
            centerPlay.visibility = View.GONE
            playPauseButton.setImageResource(R.drawable.ic_play)
            seekBarHelper.setProgress(0f)
            seekBarHelper.setBufferedProgress(0f)
            seekBarHost.invalidate()
            val durMs = (mo.getDuration() * 1000.0).toLong()
            setTimeText(if (durMs > 0) "${formatTime(0L)} / ${formatTime(durMs)}" else "")
        }
        if (current) {
            ensurePlayer()
        } else {
            hideAlbumStrip()
        }
    }

    private fun showAlbumStrip() {
        val mo = message ?: return hideAlbumStrip()
        album = null
        albumStrip.clear()
        albumStrip.visibility = View.GONE
        app.entinyflow.videofeed.helpers.VideoFeedAlbum.get(currentAccount, mo) { result ->
            if (!isCurrent || message !== mo) return@get
            album = result
            if (result != null) {
                albumStrip.fillList()
                updateAlbumStripVisibility()
            }
        }
    }

    private fun hideAlbumStrip() {
        album = null
        pendingSwitch = null
        albumStrip.removeCallbacks(switchCommitRunnable)
        albumStrip.clear()
        albumStrip.visibility = View.GONE
    }

    private fun updateAlbumStripVisibility() {
        albumStrip.visibility = if (album != null && controlsVisible) View.VISIBLE else View.GONE
    }

    private fun setControlsVisible(visible: Boolean) {
        if (controlsVisible == visible) {
            if (visible) scheduleControlsHide()
            return
        }
        controlsVisible = visible
        callbacks.onControlsVisibilityChanged(visible)
        val alpha = if (visible) 1f else 0f
        val dy = if (visible) 0f else AndroidUtilities.dp(16f).toFloat()
        bottomBar.animate().cancel()
        scrim.animate().cancel()
        rail.animate().cancel()
        bottomBar.animate().alpha(alpha).translationY(dy).setDuration(200).withEndAction {
            if (!controlsVisible) bottomBar.visibility = View.INVISIBLE
        }.start()
        scrim.animate().alpha(alpha).setDuration(200).withEndAction {
            if (!controlsVisible) scrim.visibility = View.INVISIBLE
        }.start()
        rail.animate().alpha(alpha).setDuration(200).withEndAction {
            if (!controlsVisible) rail.visibility = View.INVISIBLE
        }.start()
        if (visible) {
            bottomBar.visibility = View.VISIBLE
            scrim.visibility = View.VISIBLE
            rail.visibility = View.VISIBLE
            updateAlbumStripVisibility()
            scheduleControlsHide()
        } else {
            updateAlbumStripVisibility()
            AndroidUtilities.cancelRunOnUIThread(hideControlsRunnable)
        }
    }

    private fun scheduleControlsHide() {
        if (videoPlayer?.isPlaying() != true) return
        AndroidUtilities.cancelRunOnUIThread(hideControlsRunnable)
        AndroidUtilities.runOnUIThread(hideControlsRunnable, 3000)
    }

    private fun commitPendingSwitch() {
        albumStrip.removeCallbacks(switchCommitRunnable)
        val target = pendingSwitch
        pendingSwitch = null
        hideAlbumStrip()
        if (target == null) return
        if (target.isVideo() && !target.isRoundVideo()) callbacks.onSwitchTo(target)
        else callbacks.onJump(target)
    }

    private fun videoAttr(doc: TLRPC.Document): TLRPC.TL_documentAttributeVideo? {
        for (a in doc.attributes) {
            if (a is TLRPC.TL_documentAttributeVideo) return a
        }
        return null
    }

    fun ensurePlayer() {
        if (released) return
        val mo = message ?: return
        if (videoPlayer == null) {
        val player = VideoPlayer()
        videoPlayer = player
        player.setTextureView(textureView)
        player.handleAudioFocus(true)
        player.setLooping(true)
        player.setMute(callbacks.isMuted())
        player.setDelegate(object : VideoPlayer.VideoPlayerDelegate {
            override fun onStateChanged(playWhenReady: Boolean, playbackState: Int) {
                AndroidUtilities.runOnUIThread {
                    buffering.visibility = if (player.isBuffering() && player.isPlaying()) View.VISIBLE else View.GONE
                    centerPlay.visibility = if (!player.isPlaying() && player.isPlayerPrepared()) View.VISIBLE else View.GONE
                    centerPlay.setImageResource(if (player.isPlaying()) R.drawable.ic_pause else R.drawable.ic_play)
                    playPauseButton.setImageResource(if (player.isPlaying()) R.drawable.ic_pause else R.drawable.ic_play)
                    if (playWhenReady) {
                        startTicker()
                        scheduleControlsHide()
                    } else {
                        stopTicker()
                        AndroidUtilities.cancelRunOnUIThread(hideControlsRunnable)
                    }
                }
            }

            override fun onError(p: VideoPlayer, e: Exception) {
                FileLog.e("VideoFeedCell playback error", e)
                AndroidUtilities.runOnUIThread {
                    playbackError = true
                    buffering.visibility = View.GONE
                    thumbView.animate().cancel()
                    thumbView.alpha = 1f
                    thumbView.visibility = View.VISIBLE
                    centerPlay.setImageResource(R.drawable.msg_retry)
                    centerPlay.visibility = View.VISIBLE
                    prepared = false
                }
            }

            override fun onVideoSizeChanged(width: Int, height: Int, unappliedRotationDegrees: Int, pixelWidthHeightRatio: Float) {
                if (width > 0 && height > 0) {
                    val w = width * pixelWidthHeightRatio
                    aspectContainer.setAspectRatio(w / height, unappliedRotationDegrees)
                }
            }

            override fun onRenderedFirstFrame() {
                AndroidUtilities.runOnUIThread {
                    playbackError = false
                    buffering.visibility = View.GONE
                    centerPlay.setImageResource(R.drawable.ic_play)
                    if (thumbView.visibility == View.VISIBLE) {
                        thumbView.animate().cancel()
                        thumbView.animate()
                            .alpha(0f)
                            .setDuration(150)
                            .withEndAction {
                                thumbView.visibility = View.GONE
                                thumbView.alpha = 1f
                            }
                            .start()
                    }
                }
            }
        })
        }
        if (!prepared || downloadWait) {
            prepare(videoPlayer ?: return, mo)
        }
    }

    private fun prepare(player: VideoPlayer, mo: MessageObject) {
        if (prepared && !downloadWait) return
        prepared = true
        downloadWait = false
        val media = mo.messageOwner.media
        val original = mo.getDocument()
        val file = localFile(mo, original)
        if (file != null) {
            try {
                player.preparePlayer(android.net.Uri.fromFile(file), "other", FileLoader.PRIORITY_HIGH, 0L)
                // ExoPlayer only exists after preparePlayer; setMute before that is a no-op
                applyMute(callbacks.isMuted())
                return
            } catch (_: Throwable) {
            }
        }
        // videos Telegram cannot stream must be fully downloaded first, same as the chat player
        if (!mo.canStreamVideo() && original != null) {
            try {
                FileLoader.getInstance(currentAccount).loadFile(original, mo, FileLoader.PRIORITY_HIGH, 0)
                buffering.visibility = View.VISIBLE
                downloadWait = true
                scheduleDownloadPoll(mo)
                return
            } catch (_: Throwable) {
            }
        }
        try {
            val reference = FileLoader.getInstance(currentAccount).getFileReference(mo)
            val doc = (media as? TLRPC.TL_messageMediaDocument)?.document ?: original
            val alts = (media as? TLRPC.TL_messageMediaDocument)?.alt_documents
            val qualities = if (doc != null) {
                VideoPlayer.getQualities(currentAccount, doc, alts, reference, false)
            } else {
                ArrayList()
            }
            if (qualities.isNotEmpty()) {
                val maxPx = app.entinyflow.videofeed.helpers.VideoFeedConfig
                    .getInstance(currentAccount).snapshot().streamQualityPx
                val saved = VideoPlayer.getSavedQuality(qualities, mo)
                val selected = if (maxPx <= 0) saved else pickFeedQuality(qualities, maxPx.toLong(), saved)
                player.preparePlayer(qualities, selected)
                applyMute(callbacks.isMuted())
                return
            }
            if (original != null) {
                val uri = FileStreamLoadOperation.prepareUri(currentAccount, original, mo)
                if (uri != null) {
                    player.preparePlayer(uri, "other", FileLoader.PRIORITY_HIGH, 0L)
                    applyMute(callbacks.isMuted())
                    return
                }
            }
        } catch (t: Throwable) {
            FileLog.e("VideoFeedCell prepare error", t)
        }
        prepared = false
    }

    private var playbackError = false
    private var downloadPollRunnable: Runnable? = null
    private var downloadPollTries = 0
    private var downloadWait = false

    // non-streamable videos play from the finished download; poll until the file lands
    private fun scheduleDownloadPoll(mo: MessageObject) {
        AndroidUtilities.cancelRunOnUIThread(downloadPollRunnable)
        downloadPollTries = 0
        val r = object : Runnable {
            override fun run() {
                downloadPollTries++
                val doc = message?.getDocument()
                if (message !== mo || !isCurrent || doc == null || downloadPollTries > 600) {
                    downloadPollRunnable = null
                    downloadWait = false
                    if (videoPlayer?.isPlayerPrepared() != true) {
                        buffering.visibility = View.GONE
                    }
                    if (downloadPollTries > 600) prepared = false
                    return
                }
                if (localFile(mo, doc) != null) {
                    downloadPollRunnable = null
                    prepared = false
                    ensurePlayer()
                    return
                }
                AndroidUtilities.runOnUIThread(this, 1000)
            }
        }
        downloadPollRunnable = r
        AndroidUtilities.runOnUIThread(r, 1000)
    }

    private fun cancelDownloadPoll() {
        downloadPollRunnable?.let { AndroidUtilities.cancelRunOnUIThread(it) }
        downloadPollRunnable = null
        downloadWait = false
    }

    // pick the best quality at or below maxPx; falls back to the smallest when all exceed it
    private fun pickFeedQuality(
        qualities: ArrayList<VideoPlayer.Quality>,
        maxPx: Long,
        saved: VideoPlayer.Quality?,
    ): VideoPlayer.Quality? {
        if (saved != null && saved.width.toLong() * saved.height <= maxPx) return saved
        val usable = qualities.filter { it.uris.isNotEmpty() }
        if (usable.size <= 1) return usable.firstOrNull()
        var best: VideoPlayer.Quality? = null
        var bestPx = 0L
        var smallest = usable[0]
        var smallestPx = Long.MAX_VALUE
        for (q in usable) {
            val px = q.width.toLong() * q.height
            if (px <= maxPx && px > bestPx) {
                best = q
                bestPx = px
            }
            if (px < smallestPx) {
                smallest = q
                smallestPx = px
            }
        }
        return best ?: smallest
    }

    private fun localFile(mo: MessageObject, doc: TLRPC.Document?): File? {
        if (doc == null) return null
        var f = FileLoader.getInstance(currentAccount).getPathToAttach(doc, false)
        if (f == null || !f.exists()) f = FileLoader.getInstance(currentAccount).getPathToAttach(doc, true)
        if (f != null && f.exists()) return f
        val attachPath = mo.messageOwner.attachPath
        if (!attachPath.isNullOrEmpty()) {
            val p = File(attachPath)
            if (p.exists()) return p
        }
        return null
    }

    fun play() {
        released = false
        ensurePlayer()
        val p = videoPlayer ?: return
        if (manuallyPaused) return
        p.setPlayWhenReady(true)
        callbacks.onPlaybackState(true)
    }

    fun pause() {
        videoPlayer?.setPlayWhenReady(false)
        callbacks.onPlaybackState(false)
    }

    fun togglePlayback() {
        val p = videoPlayer
        if (playbackError) {
            playbackError = false
            prepared = false
            centerPlay.setImageResource(R.drawable.ic_play)
            centerPlay.visibility = View.GONE
            buffering.visibility = View.VISIBLE
            play()
            return
        }
        if (p == null || !p.isPlayerPrepared()) {
            play()
            return
        }
        if (p.isPlaying()) {
            manuallyPaused = true
            pause()
        } else {
            manuallyPaused = false
            p.setPlayWhenReady(true)
            callbacks.onPlaybackState(true)
        }
    }

    private fun applyMute(muted: Boolean) {
        videoPlayer?.setMute(muted)
        muteButton.setImageResource(if (muted) R.drawable.media_unmute else R.drawable.media_mute)
    }

    private fun startTicker() {
        stopTicker()
        val r = object : Runnable {
            override fun run() {
                updateSeekUi()
                val p = videoPlayer ?: return
                if (p.isPlaying()) {
                    AndroidUtilities.runOnUIThread(this, 250)
                }
            }
        }
        ticker = r
        AndroidUtilities.runOnUIThread(r, 250)
    }

    private fun stopTicker() {
        ticker?.let { AndroidUtilities.cancelRunOnUIThread(it) }
        ticker = null
    }

    private fun setTimeText(value: String) {
        timeLabel.text = value
    }

    private fun updateSeekUi() {
        val p = videoPlayer ?: return
        val dur = p.duration
        val pos = p.currentPosition
        if (dur > 0) {
            seekBarHelper.setProgress(pos.toFloat() / dur)
            seekBarHelper.setBufferedProgress(p.bufferedPosition.toFloat() / dur)
            setTimeText("${formatTime(pos)} / ${formatTime(dur)}")
        }
        seekBarHost.invalidate()
    }

    fun onPageShown() {
        isCurrent = true
        // re-assert the global mute state: the icon is only synced in bind()/tap,
        // while the player volume is (re)applied at every prepare — either side
        // can go stale when mute is toggled while this cell sits off-screen
        applyMute(callbacks.isMuted())
        message?.let { callbacks.onShown(it) }
        showAlbumStrip()
        play()
        scheduleControlsHide()
    }

    fun onPageHidden() {
        isCurrent = false
        manuallyPaused = false
        playbackError = false
        hideAlbumStrip()
        AndroidUtilities.cancelRunOnUIThread(hideControlsRunnable)
        if (rewinder.rewinding) rewinder.cancelRewind()
        thumbView.animate().cancel()
        thumbView.alpha = 1f
        thumbView.visibility = View.VISIBLE
        releasePlayer()
    }

    fun releasePlayer() {
        cancelDownloadPoll()
        zoomAnimator?.cancel()
        stopTicker()
        AndroidUtilities.cancelRunOnUIThread(hideControlsRunnable)
        hideAlbumStrip()
        if (rewinder.rewinding) {
            rewinder.cancelRewind()
        }
        val p = videoPlayer
        videoPlayer = null
        prepared = false
        if (p != null) {
            try {
                p.releasePlayer(true)
            } catch (_: Throwable) {
            }
        }
        released = true
        callbacks.onPlaybackState(false)
    }

    fun isPlayerActive(): Boolean = videoPlayer?.isPlaying() == true

    private fun speedLabel(speed: Float): String {
        return if (kotlin.math.abs(speed - speed.toInt()) < 0.01f) "${speed.toInt()}x" else "${speed}x"
    }

    private fun formatTime(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) J.fmt(Locale.US, "%d:%02d:%02d", h, m, s)
        else J.fmt(Locale.US, "%d:%02d", m, s)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val lp = albumStrip.layoutParams as? FrameLayout.LayoutParams ?: return
        val want = height - bottomBar.top
        if (lp.bottomMargin != want) {
            lp.bottomMargin = want
            albumStrip.layoutParams = lp
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        releasePlayer()
    }
}
