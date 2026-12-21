package app.entinyflow.videofeed.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.SystemClock
import android.view.Choreographer
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import app.entinyflow.videofeed.S
import app.entinyflow.videofeed.helpers.VideoFeedConfig
import app.entinyflow.videofeed.helpers.VideoFeedEngine
import app.entinyflow.videofeed.helpers.VideoFeedPreloader
import app.entinyflow.videofeed.settings.VideoFeedSettingsActivity
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.MessageObject
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.ChatActivity
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.CubicBezierInterpolator
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.ShareAlert
import org.telegram.ui.LaunchActivity

// entiny: feed shown as its own WindowManager window, mirroring PhotoViewer's immersive
// action bar instead of a BaseFragment so nothing pushes the video down
class VideoFeedWindow(
    private val activity: LaunchActivity,
    val currentAccount: Int,
) : FrameLayout(activity), VideoFeedEngine.Listener, NotificationCenter.NotificationCenterDelegate {

    private val containerView = FrameLayout(context)
    private lateinit var actionBar: ActionBar
    private lateinit var windowLayoutParams: WindowManager.LayoutParams

    private var listView: RecyclerListView? = null
    private var emptyView: View? = null
    private var loadingView: View? = null
    private var adapter: FeedAdapter? = null
    private var engine: VideoFeedEngine? = null
    private var muted = true
    private var currentPosition = 0
    private var isVisible = false
    private var windowAdded = false
    private var isActionBarVisible = false
    private var actionBarAnimator: AnimatorSet? = null
    private var destroyed = false
    private var detachedForFragment = false
    private var presentedFragment: org.telegram.ui.ActionBar.BaseFragment? = null
    private var baseDepth = 0
    private var reattachCallback: Choreographer.FrameCallback? = null
    private var attachedAt = 0L

    private val config get() = VideoFeedConfig.getInstance(currentAccount)

    private val lifecycleCallbacks = object : android.app.Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(a: Activity) {
            if (a === activity) resumePlayback()
        }

        override fun onActivityPaused(a: Activity) {
            if (a === activity) pauseAll()
        }

        override fun onActivityCreated(a: Activity, savedInstanceState: Bundle?) {}
        override fun onActivityStarted(a: Activity) {}
        override fun onActivityStopped(a: Activity) {}
        override fun onActivitySaveInstanceState(a: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(a: Activity) {}
    }

    init {
        setBackgroundColor(Color.BLACK)
        isFocusable = true
        isFocusableInTouchMode = true
        build()
    }

    private fun build() {
        containerView.setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        )
        addView(containerView, LayoutHelper.createFrameMatchParent())

        val list = RecyclerListView(context)
        list.layoutManager = LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false)
        list.setItemAnimator(null)
        list.clipToPadding = false
        PagerSnapHelper().attachToRecyclerView(list)
        containerView.addView(list, LayoutHelper.createFrameMatchParent())
        listView = list

        val empty = TextView(context)
        empty.text = S.Empty
        empty.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText))
        empty.textSize = 15f
        empty.gravity = Gravity.CENTER
        empty.visibility = View.GONE
        containerView.addView(empty, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER))
        emptyView = empty

        val loading = ProgressBar(context)
        loading.visibility = View.VISIBLE
        containerView.addView(loading, LayoutHelper.createFrame(48, 48, Gravity.CENTER))
        loadingView = loading

        actionBar = ActionBar(context)
        actionBar.setOverlayTitleAnimation(true)
        actionBar.setTitleColor(-1)
        actionBar.setSubtitleColor(-1)
        actionBar.setBackgroundColor(Theme.ACTION_BAR_PHOTO_VIEWER_COLOR)
        actionBar.setOccupyStatusBar(true)
        actionBar.setItemsBackgroundColor(Theme.ACTION_BAR_WHITE_SELECTOR_COLOR, false)
        actionBar.setItemsColor(Color.WHITE, false)
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(S.VideoFeed)
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                when (id) {
                    -1 -> close(true)
                    MENU_FILTER -> detachFor { base ->
                        val settings = VideoFeedSettingsActivity()
                        if (base.presentFragment(settings, false, true)) settings else null
                    }
                    MENU_REFRESH -> engine?.start()
                }
            }
        })
        val menu = actionBar.createMenu()
        menu.addItem(MENU_FILTER, R.drawable.msg_settings).setContentDescription(S.Filter)
        menu.addItem(MENU_REFRESH, R.drawable.msg_retry).setContentDescription(S.Refresh)
        containerView.addView(actionBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP))

        adapter = FeedAdapter(context)
        list.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val h = v.height
            if (h > 0 && adapter?.pageHeight != h) {
                adapter?.pageHeight = h
                adapter?.notifyDataSetChanged()
            }
        }
        list.adapter = adapter
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) settle()
            }
        })

        windowLayoutParams = WindowManager.LayoutParams().apply {
            height = WindowManager.LayoutParams.MATCH_PARENT
            width = WindowManager.LayoutParams.MATCH_PARENT
            format = PixelFormat.TRANSLUCENT
            gravity = Gravity.TOP or Gravity.LEFT
            type = WindowManager.LayoutParams.LAST_APPLICATION_WINDOW
            AndroidUtilities.applyEdgeToEdgeLayoutParams(this)
            flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
        }
    }

    fun show() {
        if (isVisible || destroyed) return
        active?.takeIf { it !== this && !it.isClosed }?.close(false)
        val wm = activity.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        try {
            wm.addView(this, windowLayoutParams)
        } catch (e: Exception) {
            org.telegram.messenger.FileLog.e(e)
            return
        }
        isVisible = true
        windowAdded = true
        visibility = View.VISIBLE
        alpha = 0f
        scaleX = 0.98f
        scaleY = 0.98f
        animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(200)
            .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
            .start()
        active = this

        engine = VideoFeedEngine.getInstance(currentAccount)
        engine?.setListener(this)
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.didReceiveNewMessages)
        (ApplicationLoader.applicationContext as? android.app.Application)?.registerActivityLifecycleCallbacks(lifecycleCallbacks)
        engine?.start()
    }

    private fun setOverlayInteractive(interactive: Boolean) {
        if (!windowAdded) return
        val passFlags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        val newFlags = if (interactive) {
            windowLayoutParams.flags and passFlags.inv()
        } else {
            windowLayoutParams.flags or passFlags
        }
        if (newFlags != windowLayoutParams.flags) {
            windowLayoutParams.flags = newFlags
            val wm = activity.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            runCatching { wm.updateViewLayout(this, windowLayoutParams) }
        }
    }

    private val pendingDetachRunnable = Runnable {
        if (!detachedForFragment || destroyed) return@Runnable
        isVisible = false
        setOverlayInteractive(false)
        animate().cancel()
        animate()
            .alpha(0f)
            .scaleX(1.02f)
            .scaleY(1.02f)
            .setDuration(180)
            .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
            .withEndAction {
                if (detachedForFragment && !isVisible && !destroyed) {
                    visibility = View.INVISIBLE
                }
            }
            .start()
    }

    // Keep the window attached to WindowManager (hidden + non-interactive) so returning from
    // Settings/Chat does not incur a 1-3 frame Surface recreation delay that flashes the home screen.
    fun detach() {
        if (!isVisible || destroyed) return
        isVisible = false
        detachedForFragment = true
        actionBarAnimator?.cancel()
        AndroidUtilities.cancelRunOnUIThread(pendingDetachRunnable)
        animate().cancel()
        setOverlayInteractive(false)
        alpha = 0f
        visibility = View.INVISIBLE
        pauseAll()
    }

    fun attach() {
        AndroidUtilities.cancelRunOnUIThread(pendingDetachRunnable)
        if (destroyed) return
        val wasDetached = detachedForFragment || !isVisible
        if (!windowAdded) {
            val wm = activity.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            try {
                windowLayoutParams.flags = windowLayoutParams.flags and
                    (WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).inv()
                wm.addView(this, windowLayoutParams)
                windowAdded = true
            } catch (e: Exception) {
                org.telegram.messenger.FileLog.e(e)
                return
            }
        } else {
            setOverlayInteractive(true)
        }
        isVisible = true
        detachedForFragment = false
        presentedFragment = null
        active = this
        visibility = View.VISIBLE
        animate().cancel()
        if (wasDetached && alpha < 0.99f) {
            scaleX = 1.02f
            scaleY = 1.02f
            animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(180)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                .start()
        } else {
            alpha = 1f
            scaleX = 1f
            scaleY = 1f
        }
        attachedAt = SystemClock.uptimeMillis()
        stopReattachPolling()
        resumePlayback()
    }

    val isClosed: Boolean get() = destroyed

    // Polls once per frame while detached so the window is re-added within a frame
    // of the presented fragment's close animation starting — any slower and the
    // screen below (home/chat list) flashes through for a few frames.
    private fun startReattachPolling() {
        if (reattachCallback != null || destroyed) return
        val cb = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!detachedForFragment || destroyed) {
                    reattachCallback = null
                    return
                }
                checkReattach()
                if (detachedForFragment && !destroyed) {
                    Choreographer.getInstance().postFrameCallback(this)
                } else {
                    reattachCallback = null
                }
            }
        }
        reattachCallback = cb
        Choreographer.getInstance().postFrameCallback(cb)
    }

    private fun stopReattachPolling() {
        reattachCallback?.let { Choreographer.getInstance().removeFrameCallback(it) }
        reattachCallback = null
    }

    private fun checkReattach() {
        val actionBarLayout = activity.actionBarLayout ?: return
        val stack = actionBarLayout.fragmentStack ?: return
        val presented = presentedFragment
        val top = if (stack.isEmpty()) null else stack[stack.size - 1]
        // stock sets removingFromStack when the slide-out close animation starts;
        // when there is no fragment below, stock instead fades the whole
        // ActionBarLayout out (alpha < 1 while a transition is running)
        val closing = presented != null && (
            presented.isRemovingFromStack() ||
                (presented === top &&
                    actionBarLayout.checkTransitionAnimation() && actionBarLayout.alpha < 0.99f)
            )
        val gone = presented == null || !stack.contains(presented)
        if (closing || (gone && stack.size <= baseDepth)) {
            attach()
        }
    }

    private var detachWaitCallback: Choreographer.FrameCallback? = null
    private var detachWaitDeadline = 0L

    // BaseFragment.presentFragment silently drops the request while a fragment
    // transition or swipe is still running (e.g. the drawer is still closing
    // right after the feed was opened), so wait for the navigation to go idle.
    private fun awaitNavIdleThen(action: () -> Unit) {
        val layout = activity.actionBarLayout
        if (layout == null || !(layout.isTransitionAnimationInProgress || layout.isSwipeInProgress)) {
            action()
            return
        }
        detachWaitDeadline = SystemClock.elapsedRealtime() + 1500
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                val l = activity.actionBarLayout
                if (destroyed || l == null ||
                    (!(l.isTransitionAnimationInProgress || l.isSwipeInProgress) ||
                        SystemClock.elapsedRealtime() > detachWaitDeadline)
                ) {
                    detachWaitCallback = null
                    if (!destroyed) action()
                } else {
                    Choreographer.getInstance().postFrameCallback(this)
                }
            }
        }
        detachWaitCallback?.let { Choreographer.getInstance().removeFrameCallback(it) }
        detachWaitCallback = callback
        Choreographer.getInstance().postFrameCallback(callback)
    }

    private fun detachFor(create: (org.telegram.ui.ActionBar.BaseFragment) -> org.telegram.ui.ActionBar.BaseFragment?) {
        if (detachedForFragment) return
        pauseAll()
        actionBarAnimator?.cancel()
        awaitNavIdleThen {
            val base = LaunchActivity.getSafeLastFragment() ?: run {
                BulletinFactory.of(this, null).createSimpleBulletin(R.raw.error, S.OpenFailed).show()
                resumePlayback()
                return@awaitNavIdleThen
            }
            baseDepth = activity.actionBarLayout?.fragmentStack?.size ?: 0
            val created = create(base) ?: run {
                resumePlayback()
                return@awaitNavIdleThen
            }
            presentedFragment = created
            detachedForFragment = true
            // Wait briefly for the presented fragment (opened without slide animation) to render its
            // first frame underneath, then smoothly fade/hide the overlay window without flashing home.
            AndroidUtilities.cancelRunOnUIThread(pendingDetachRunnable)
            AndroidUtilities.runOnUIThread(pendingDetachRunnable, 50)
            startReattachPolling()
        }
    }

    fun close(animated: Boolean) {
        if (destroyed || (!isVisible && !detachedForFragment)) return
        val wasAttached = isVisible
        isVisible = false
        destroyed = true
        detachedForFragment = false
        if (active === this) active = null
        actionBarAnimator?.cancel()
        AndroidUtilities.cancelRunOnUIThread(pendingDetachRunnable)
        stopReattachPolling()
        detachWaitCallback?.let { Choreographer.getInstance().removeFrameCallback(it) }
        detachWaitCallback = null
        val wm = activity.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (wasAttached && animated) {
            animate().cancel()
            animate()
                .alpha(0f)
                .scaleX(0.98f)
                .scaleY(0.98f)
                .setDuration(180)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                .withEndAction {
                    if (windowAdded) {
                        windowAdded = false
                        runCatching { wm.removeView(this@VideoFeedWindow) }
                    }
                    release()
                }
                .start()
        } else {
            if (windowAdded) {
                windowAdded = false
                runCatching { wm.removeView(this) }
            }
            release()
        }
    }

    private fun release() {
        // stop the background media scan too — setListener alone left it running
        // (and retaining pool entries) after the feed was closed
        engine?.stop()
        engine?.setListener(null)
        VideoFeedPreloader.releaseAll(currentAccount)
        app.entinyflow.videofeed.helpers.VideoFeedAlbum.clearCache()
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.didReceiveNewMessages)
        (ApplicationLoader.applicationContext as? android.app.Application)?.unregisterActivityLifecycleCallbacks(lifecycleCallbacks)
        adapter?.cells?.forEach { it.releasePlayer() }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            // the key-up of the back press that closed the presented fragment can
            // land here right after reattach; swallow it instead of closing the feed
            if (SystemClock.uptimeMillis() - attachedAt < 500) return true
            close(true)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun updateContainerFlags(actionBarVisible: Boolean) {
        var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (!actionBarVisible) {
            flags = flags or View.SYSTEM_UI_FLAG_FULLSCREEN
            if (containerView.paddingLeft > 0 || containerView.paddingRight > 0) {
                flags = flags or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            }
        }
        containerView.systemUiVisibility = flags
    }

    private fun toggleActionBar(show: Boolean, animated: Boolean) {
        actionBarAnimator?.cancel()
        isActionBarVisible = show
        updateContainerFlags(show)

        if (animated) {
            actionBar.visibility = View.VISIBLE
            actionBarAnimator = AnimatorSet().apply {
                playTogether(
                    ObjectAnimator.ofFloat(actionBar, View.ALPHA, if (show) 1f else 0f),
                    ObjectAnimator.ofFloat(actionBar, View.TRANSLATION_Y, if (show) 0f else -AndroidUtilities.dp(24f).toFloat())
                )
                duration = 200
                interpolator = CubicBezierInterpolator.EASE_OUT_QUINT
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        if (!isActionBarVisible) actionBar.visibility = View.INVISIBLE
                    }
                })
                start()
            }
        } else {
            actionBar.alpha = if (show) 1f else 0f
            actionBar.translationY = if (show) 0f else -AndroidUtilities.dp(24f).toFloat()
            actionBar.visibility = if (show) View.VISIBLE else View.INVISIBLE
        }
    }

    private fun settle() {
        val list = listView ?: return
        val lm = list.layoutManager as? LinearLayoutManager ?: return
        val pos = lm.findFirstCompletelyVisibleItemPosition()
        if (pos == RecyclerView.NO_POSITION) return
        if (pos != currentPosition) {
            notifyHidden(currentPosition)
            currentPosition = pos
            notifyShown(pos)
        }
        preloadAround(pos)
    }

    private fun notifyShown(pos: Int) {
        findCell(pos)?.onPageShown()
        val eng = engine
        val mo = eng?.itemAt(pos)
        if (mo != null) eng?.onShown(mo)
        preloadAround(pos)
        if (!isActionBarVisible) toggleActionBar(true, true)
    }

    private fun notifyHidden(pos: Int) {
        findCell(pos)?.onPageHidden()
    }

    private fun findCell(pos: Int): VideoFeedCell? {
        val list = listView ?: return null
        val holder = list.findViewHolderForLayoutPosition(pos) ?: return null
        return holder.itemView as? VideoFeedCell
    }

    private fun preloadAround(pos: Int) {
        val eng = engine ?: return
        val snap = config.snapshot()
        val items = object : AbstractList<MessageObject?>() {
            override val size: Int get() = eng.size()
            override fun get(index: Int): MessageObject? = eng.itemAt(index)
        }
        VideoFeedPreloader.preloadAround(currentAccount, items, pos, snap.preloadAhead, snap.preloadOnMetered)
        eng.onConsumed()
        pruneFeed()
    }

    private fun pruneFeed() {
        val eng = engine ?: return
        if (eng.feedSize() > 600 && currentPosition > 200) {
            val removed = eng.dropBefore(currentPosition - 2)
            if (removed > 0) {
                currentPosition -= removed
                adapter?.notifyItemRangeRemoved(0, removed)
            }
        }
    }

    private fun pauseAll() {
        val list = listView ?: return
        for (i in 0 until list.childCount) {
            (list.getChildAt(i) as? VideoFeedCell)?.pause()
        }
    }

    private fun resumePlayback() {
        val cell = findCell(currentPosition)
        cell?.play()
    }

    private fun updateEmptyLoadingState() {
        val empty = (engine?.size() ?: 0) == 0
        val scanning = engine?.isScanning() == true
        emptyView?.visibility = if (empty && !scanning) View.VISIBLE else View.GONE
        loadingView?.visibility = if (empty && scanning) View.VISIBLE else View.GONE
    }

    override fun onFeedUpdated(reset: Boolean) {
        AndroidUtilities.runOnUIThread {
            adapter?.notifyDataSetChanged()
            updateEmptyLoadingState()
            if (reset) {
                currentPosition = 0
                listView?.scrollToPosition(0)
                notifyShown(0)
            } else {
                settle()
            }
        }
    }

    override fun onFeedInserted(position: Int, count: Int) {
        AndroidUtilities.runOnUIThread {
            if (count > 0) {
                adapter?.notifyItemRangeInserted(position, count)
            }
            updateEmptyLoadingState()
            settle()
        }
    }

    override fun onFeedMoved(from: Int, to: Int) {
        AndroidUtilities.runOnUIThread {
            if (from != to) {
                adapter?.notifyItemMoved(from, to)
            }
        }
    }

    override fun onFeedExhausted() {
        AndroidUtilities.runOnUIThread {
            loadingView?.visibility = View.GONE
            if ((engine?.size() ?: 0) <= currentPosition) {
                emptyView?.visibility = View.VISIBLE
                emptyView?.let { (it as? TextView)?.text = S.Exhausted }
            }
        }
    }

    override fun didReceivedNotification(id: Int, account: Int, vararg args: Any?) {}

    private inner class CellCallbacks : VideoFeedCell.Callbacks {
        override fun onShare(message: MessageObject) {
            ShareAlert.createShareAlert(activity, message, null, false, null, false).show()
        }

        override fun onJump(message: MessageObject) {
            val peer = message.messageOwner.peer_id
            val args = Bundle()
            if (peer != null && peer.channel_id != 0L) {
                args.putLong("chat_id", peer.channel_id)
            } else if (peer != null && peer.chat_id != 0L) {
                args.putLong("chat_id", peer.chat_id)
            } else {
                val dialogId = message.getDialogId()
                if (dialogId < 0) args.putLong("chat_id", -dialogId) else args.putLong("user_id", dialogId)
            }
            args.putInt("message_id", message.getRealId())
            args.putBoolean("need_remove_previous_same_chat_activity", false)
            var attempts = 0
            fun attempt() {
                detachFor { fragment ->
                    val chat = ChatActivity(args)
                    if (org.telegram.messenger.MessagesController.getInstance(currentAccount)
                            .checkCanOpenChat(args, fragment)
                    ) {
                        if (fragment.presentFragment(chat, false, true)) {
                            chat
                        } else if (++attempts < 6) {
                            // transient veto (nav still settling, delegate busy) — retry shortly
                            AndroidUtilities.runOnUIThread({ attempt() }, 250)
                            null
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                }
            }
            attempt()
        }

        override fun onMuteChanged(muted: Boolean) {
            this@VideoFeedWindow.muted = muted
        }

        override fun onShown(message: MessageObject) {
            engine?.onShown(message)
        }

        override fun onSwitchTo(message: MessageObject) {
            val eng = engine ?: return
            val pos = eng.jumpTo(message, currentPosition + 1)
            if (pos != currentPosition) {
                listView?.smoothScrollToPosition(pos)
            }
        }

        override fun onPlaybackState(active: Boolean) {
            keepScreenOn = active || anyCellPlaying()
        }

        private fun anyCellPlaying(): Boolean {
            val count = adapter?.itemCount ?: 0
            for (i in 0 until count) {
                if (findCell(i)?.isPlayerActive() == true) return true
            }
            return false
        }

        override fun onControlsVisibilityChanged(visible: Boolean) {
            toggleActionBar(visible, true)
        }

        override fun isMuted(): Boolean = muted
    }

    private inner class FeedAdapter(private val context: Context) : RecyclerListView.SelectionAdapter() {
        private val callbacks = CellCallbacks()
        val cells = mutableSetOf<VideoFeedCell>()
        var pageHeight = 0

        override fun isEnabled(holder: RecyclerView.ViewHolder): Boolean = true
        override fun getItemCount(): Int = engine?.size() ?: 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val cell = VideoFeedCell(context, currentAccount, null, callbacks)
            cells.add(cell)
            cell.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, pageHeight.coerceAtLeast(1))
            return RecyclerListView.Holder(cell)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val cell = holder.itemView as? VideoFeedCell ?: return
            val mo = engine?.itemAt(position) ?: return
            cell.bind(mo, position == currentPosition)
            if (position == currentPosition) cell.play()
        }

        override fun onViewAttachedToWindow(holder: RecyclerView.ViewHolder) {
            super.onViewAttachedToWindow(holder)
            if (holder.layoutPosition == currentPosition) (holder.itemView as? VideoFeedCell)?.play()
        }

        override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
            (holder.itemView as? VideoFeedCell)?.releasePlayer()
            super.onViewRecycled(holder)
        }
    }

    companion object {
        private const val MENU_FILTER = 2
        private const val MENU_REFRESH = 3

        @Volatile
        var active: VideoFeedWindow? = null
            private set
    }
}
