package app.entinyflow.videofeed

import android.database.sqlite.SQLiteDatabase
import android.util.SparseArray
import java.util.concurrent.ConcurrentHashMap

// entiny: plugin-local bookmark store, replaces the fork's inu_bookmarks table
object FeedBookmarks {
    const val MAX_PER_CHAT = 500

    enum class Result { ADDED, REMOVED, LIMIT }

    private val cache = SparseArray<MutableMap<Long, LinkedHashSet<Int>>>()
    private val dbs = ConcurrentHashMap<Int, SQLiteDatabase>()

    private fun db(account: Int): SQLiteDatabase = dbs.getOrPut(account) {
        val ctx = FeedPlugin.appContext()
        SQLiteDatabase.openOrCreateDatabase(ctx.getDatabasePath("videofeed_$account.db"), null).apply {
            execSQL("CREATE TABLE IF NOT EXISTS bookmarks(dialog_id INTEGER NOT NULL, msg_id INTEGER NOT NULL, PRIMARY KEY(dialog_id, msg_id))")
        }
    }

    @JvmStatic
    fun load(account: Int) {
        val map = HashMap<Long, LinkedHashSet<Int>>()
        try {
            db(account).rawQuery("SELECT dialog_id, msg_id FROM bookmarks", null).use { c ->
                while (c.moveToNext()) {
                    map.getOrPut(c.getLong(0)) { LinkedHashSet() }.add(c.getInt(1))
                }
            }
        } catch (_: Throwable) {
        }
        synchronized(cache) { cache.put(account, map) }
    }

    @JvmStatic
    fun isBookmarked(account: Int, dialogId: Long, msgId: Int): Boolean = synchronized(cache) {
        cache.get(account)?.get(dialogId)?.contains(msgId) == true
    }

    @JvmStatic
    fun toggle(account: Int, dialogId: Long, msgIds: Collection<Int>): Result {
        val ids = msgIds.filter { it != 0 }.distinct()
        if (ids.isEmpty()) return Result.REMOVED
        val adding: Boolean
        synchronized(cache) {
            val map = cache.get(account) ?: HashMap<Long, LinkedHashSet<Int>>().also { cache.put(account, it) }
            val set = map.getOrPut(dialogId) { LinkedHashSet() }
            adding = !set.containsAll(ids)
            if (adding) {
                if (set.size + ids.count { it !in set } > MAX_PER_CHAT) return Result.LIMIT
                set.addAll(ids)
            } else {
                set.removeAll(ids.toSet())
            }
        }
        try {
            val d = db(account)
            d.beginTransaction()
            try {
                for (id in ids) {
                    if (adding) {
                        d.execSQL("INSERT OR IGNORE INTO bookmarks(dialog_id, msg_id) VALUES(?, ?)", arrayOf(dialogId, id))
                    } else {
                        d.execSQL("DELETE FROM bookmarks WHERE dialog_id=? AND msg_id=?", arrayOf(dialogId, id))
                    }
                }
                d.setTransactionSuccessful()
            } finally {
                d.endTransaction()
            }
        } catch (_: Throwable) {
        }
        return if (adding) Result.ADDED else Result.REMOVED
    }
}
