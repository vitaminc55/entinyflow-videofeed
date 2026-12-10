package app.entinyflow.videofeed

import android.content.Context
import android.content.SharedPreferences
import org.telegram.messenger.ApplicationLoader

object FeedPrefs {
    @JvmStatic
    fun of(name: String): SharedPreferences =
        ApplicationLoader.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
}
