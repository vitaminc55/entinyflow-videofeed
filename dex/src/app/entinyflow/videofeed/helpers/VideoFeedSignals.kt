package app.entinyflow.videofeed.helpers

import app.entinyflow.videofeed.FeedPrefs

// entiny: last-shown timestamps for feed cooldown dedup; bounded prefs storage
object VideoFeedSignals {

    private const val PREFS_PREFIX = "videofeed_signals_"
    private const val MAX_SEEN_KEYS = 4000

    private fun prefs(account: Int) = FeedPrefs.of(PREFS_PREFIX + account)

    private fun key(dialogId: Long, msgId: Int) = "$dialogId:$msgId"

    @JvmStatic
    fun lastShown(account: Int, dialogId: Long, msgId: Int): Long {
        return prefs(account).getLong("seen_" + key(dialogId, msgId), 0L)
    }

    @JvmStatic
    fun markShown(account: Int, dialogId: Long, msgId: Int) {
        val p = prefs(account)
        val seenKey = "seen_" + key(dialogId, msgId)
        val isNew = !p.contains(seenKey)
        val seenCount = p.getInt("seen_count", 0) + if (isNew) 1 else 0
        val editor = p.edit().putLong(seenKey, System.currentTimeMillis())
        if (isNew) editor.putInt("seen_count", seenCount)
        editor.apply()
        if (seenCount > MAX_SEEN_KEYS) pruneSeen(account)
    }

    private fun pruneSeen(account: Int) {
        val p = prefs(account)
        val all = p.all
        val cutoff = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        val editor = p.edit()
        val remaining = ArrayList<Pair<String, Long>>()
        for ((k, v) in all) {
            if (k.startsWith("seen_") && v is Long) {
                if (v < cutoff) {
                    editor.remove(k)
                } else {
                    remaining.add(k to v)
                }
            }
        }
        // If more than MAX_SEEN_KEYS were watched within the last 7 days, evict oldest entries
        // down to half capacity so pruning does not trigger on every subsequent swipe.
        var kept = remaining.size
        if (remaining.size > MAX_SEEN_KEYS) {
            remaining.sortBy { it.second }
            val dropCount = remaining.size - MAX_SEEN_KEYS / 2
            for (i in 0 until dropCount) {
                editor.remove(remaining[i].first)
            }
            kept = remaining.size - dropCount
        }
        editor.putInt("seen_count", kept.coerceAtLeast(0)).apply()
    }

    fun clear(account: Int) {
        prefs(account).edit().clear().apply()
    }
}
