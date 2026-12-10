package app.entinyflow.videofeed

import java.util.concurrent.atomic.AtomicInteger

object FeedIds {
    private val nextId = AtomicInteger(1)

    @JvmStatic
    fun generateId(): Int = nextId.getAndIncrement()
}
