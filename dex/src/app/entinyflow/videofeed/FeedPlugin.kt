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
            VideoFeedWindow(activity, account).show()
        }
    }

    @JvmStatic
    fun appContext() = ApplicationLoader.applicationContext
}
