package app.entinyflow.videofeed

import android.os.Handler
import android.os.Looper
import app.entinyflow.videofeed.ui.VideoFeedWindow
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.UserConfig
import org.telegram.ui.LaunchActivity

object FeedPlugin {

    @JvmStatic
    fun init(account: Int) {
        FeedBookmarks.load(account)
    }

    @JvmStatic
    fun open(account: Int) {
        Handler(Looper.getMainLooper()).post {
            val activity = LaunchActivity.instance ?: return@post
            UserConfig.selectedAccount = account
            val existing = VideoFeedWindow.active
            when {
                existing == null || existing.isClosed -> VideoFeedWindow(activity, account).show()
                existing.currentAccount != account -> {
                    existing.close(false)
                    VideoFeedWindow(activity, account).show()
                }
                else -> existing.attach()
            }
        }
    }

    @JvmStatic
    fun appContext() = ApplicationLoader.applicationContext
}
