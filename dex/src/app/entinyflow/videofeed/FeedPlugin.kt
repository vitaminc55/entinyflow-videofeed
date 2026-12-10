package app.entinyflow.videofeed

import android.os.Handler
import android.os.Looper
import app.entinyflow.videofeed.ui.VideoFeedActivity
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
            val fragment = LaunchActivity.getSafeLastFragment() ?: return@post
            UserConfig.selectedAccount = account
            fragment.presentFragment(VideoFeedActivity())
        }
    }

    @JvmStatic
    fun appContext() = ApplicationLoader.applicationContext
}
