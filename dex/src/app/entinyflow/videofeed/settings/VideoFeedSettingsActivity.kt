package app.entinyflow.videofeed.settings

import android.content.Context
import android.view.View
import app.entinyflow.videofeed.FeedIds
import app.entinyflow.videofeed.helpers.VideoFeedConfig
import app.entinyflow.videofeed.helpers.VideoFeedEngine
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import app.entinyflow.videofeed.S
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter

// entiny: video feed settings, sources are picked on a dedicated chat list page
class VideoFeedSettingsActivity : FeedSettingsPage() {

    private val config get() = VideoFeedConfig.getInstance(currentAccount)

    override fun getTitle(): CharSequence = S.VideoFeed

    override fun onResume() {
        super.onResume()
        listView?.adapter?.update(true)
    }

    override fun finishFragment(animated: Boolean): Boolean {
        val win = app.entinyflow.videofeed.ui.VideoFeedWindow.active
        if (win != null && !win.isClosed) {
            win.attach()
            return super.finishFragment(false)
        }
        return super.finishFragment(animated)
    }

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        val snap = config.snapshot()

        items.add(UItem.asHeader(S.Sources))
        items.add(
            mkSubPageButton(
                BTN_SOURCES,
                S.SourcesPick,
                if (snap.sourcesAll)
                    S.SourcesAll
                else
                    S.fmt(S.SourcesCount, snap.selectedDialogIds.size)
            )
        )
        items.add(UItem.asShadow(S.SourcesInfo))

        items.add(UItem.asHeader(S.Duration))
        for (p in DURATION_PRESETS) {
            items.add(UItem.asRadio(p.id, p.label()).setChecked(snap.minDurationSec == p.min && snap.maxDurationSec == p.max))
        }

        items.add(UItem.asHeader(S.Orientation))
        for (o in VideoFeedConfig.Orientation.entries) {
            items.add(UItem.asRadio(orientationId(o), orientationLabel(o)).setChecked(snap.orientation == o))
        }

        items.add(UItem.asHeader(S.Size))
        for (p in SIZE_PRESETS) {
            items.add(UItem.asRadio(p.id, p.label()).setChecked(snap.minSizeMb == p.min && snap.maxSizeMb == p.max))
        }

        items.add(UItem.asHeader(S.Quality))
        for (p in QUALITY_PRESETS) {
            items.add(UItem.asRadio(p.id, p.label()).setChecked(snap.streamQualityPx == p.px))
        }

        items.add(UItem.asHeader(S.Network))
        items.add(UItem.asCheck(CHECK_METERED, S.PreloadMetered).setChecked(snap.preloadOnMetered))
        items.add(UItem.asShadow(null))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        when (item.id) {
            BTN_SOURCES -> presentFragment(VideoFeedSourcePickerActivity())
            in DURATION_IDS -> {
                val p = DURATION_PRESETS.first { it.id == item.id }
                applyConfig { update(minDurationSec = p.min, maxDurationSec = p.max) }
            }
            in ORIENTATION_IDS -> {
                val o = VideoFeedConfig.Orientation.entries[ORIENTATION_IDS.indexOf(item.id)]
                applyConfig { update(orientation = o) }
            }
            in SIZE_IDS -> {
                val p = SIZE_PRESETS.first { it.id == item.id }
                applyConfig { update(minSizeMb = p.min, maxSizeMb = p.max) }
            }
            CHECK_METERED -> applyConfig { update(preloadOnMetered = !preloadOnMetered) }
            in QUALITY_IDS -> {
                val p = QUALITY_PRESETS.first { it.id == item.id }
                applyConfig { update(streamQualityPx = p.px) }
            }
        }
    }

    private fun applyConfig(change: VideoFeedConfig.() -> Unit) {
        config.change()
        VideoFeedEngine.getInstance(currentAccount).scheduleRestart()
        listView?.adapter?.update(true)
    }

    private fun orientationId(o: VideoFeedConfig.Orientation): Int = ORIENTATION_IDS[o.ordinal]

    private fun orientationLabel(o: VideoFeedConfig.Orientation): String = when (o) {
        VideoFeedConfig.Orientation.ANY -> S.OrientAny
        VideoFeedConfig.Orientation.PORTRAIT -> S.OrientPortrait
        VideoFeedConfig.Orientation.LANDSCAPE -> S.OrientLandscape
    }

    private class RangePreset(val id: Int, val min: Int, val max: Int, val label: () -> String)

    companion object {
        private val BTN_SOURCES = FeedIds.generateId()
        private val CHECK_METERED = FeedIds.generateId()

        private val DURATION_PRESETS = listOf(
            RangePreset(FeedIds.generateId(), 0, 0) { S.DurAny },
            RangePreset(FeedIds.generateId(), 0, 300) { S.Dur5m },
            RangePreset(FeedIds.generateId(), 0, 600) { S.Dur10m },
            RangePreset(FeedIds.generateId(), 0, 1800) { S.Dur30m },
            RangePreset(FeedIds.generateId(), 0, 3600) { S.Dur1h },
        )
        private val DURATION_IDS = DURATION_PRESETS.map { it.id }

        private val ORIENTATION_IDS = VideoFeedConfig.Orientation.entries.map { FeedIds.generateId() }
        private val SIZE_PRESETS = listOf(
            RangePreset(FeedIds.generateId(), 0, 0) { S.SizeAny },
            RangePreset(FeedIds.generateId(), 0, 300) { S.SizeSmall },
            RangePreset(FeedIds.generateId(), 0, 500) { S.SizeMedium },
            RangePreset(FeedIds.generateId(), 0, 1024) { S.SizeLarge },
        )
        private val SIZE_IDS = SIZE_PRESETS.map { it.id }

        private class QualityPreset(val id: Int, val px: Int, val label: () -> String)

        private val QUALITY_PRESETS = listOf(
            QualityPreset(FeedIds.generateId(), 0, { S.QualityAuto }),
            QualityPreset(FeedIds.generateId(), 1920 * 1080, { S.Quality1080 }),
            QualityPreset(FeedIds.generateId(), 1280 * 720, { S.Quality720 }),
            QualityPreset(FeedIds.generateId(), 854 * 480, { S.Quality480 }),
        )
        private val QUALITY_IDS = QUALITY_PRESETS.map { it.id }
    }
}
