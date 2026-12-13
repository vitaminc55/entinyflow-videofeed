package app.entinyflow.videofeed.settings

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import app.entinyflow.videofeed.FeedIds
import app.entinyflow.videofeed.J
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.TextCell
import org.telegram.ui.Components.RecyclerListView
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalFragment
import org.telegram.utils.glass.BaseFragmentSimpleGlass
import java.util.Locale

// entiny: minimal settings page base for the plugin, mirrors the fork's SettingsPageActivity chrome
abstract class FeedSettingsPage : UniversalFragment() {

    @Suppress("OVERRIDE_DEPRECATION")
    override fun isSupportEdgeToEdge(): Boolean = true

    override fun getListViewForSimpleGlass(): RecyclerListView? = listView

    override fun useSimpleActionBar(): Boolean = true

    override fun createView(context: Context): View {
        parentActivity?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        setHasOwnBackground(true)
        return super.createView(context).also {
            listView.setSections()
            listView.setSectionsDrawBackground(true)
            listView.clipToPadding = false
            listView.setOnItemClickListener { view, position, x, y ->
                val item = listView.adapter.getItem(position) ?: return@setOnItemClickListener
                onClick(item, view, position, x, y)
                listView.adapter.update(true)
            }
        }
    }

    override fun onInsets(left: Int, top: Int, right: Int, bottom: Int) {
        updateListPadding()
    }

    private fun updateListPadding() {
        BaseFragmentSimpleGlass.setListViewParams(
            listView ?: return,
            mSystemInsets.top,
            mSystemInsets.bottom,
            ActionBar.getCurrentActionBarHeight(),
            0,
        )
    }

    protected fun mkSubPageButton(id: Int, text: CharSequence, value: CharSequence?): UItem {
        return UItem.asButton(id, text, value).also {
            it.bind = org.telegram.messenger.Utilities.Callback { view ->
                val cell = view as? TextCell ?: return@Callback
                val iv = cell.valueImageView
                iv.setImageResource(R.drawable.msg_arrowright)
                iv.scaleX = if (LocaleController.isRTL) -1f else 1f
                iv.colorFilter = PorterDuffColorFilter(
                    Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon),
                    PorterDuff.Mode.MULTIPLY,
                )
                iv.visibility = View.VISIBLE
            }
        }
    }

    protected fun addSearch(
        id: Int = 0,
        locale: Locale = Locale.getDefault(),
        trim: Boolean = false,
        onExpand: ((Boolean) -> Unit)? = null,
        onQuery: (String) -> Unit,
    ): ActionBarMenuItem {
        val item = simpleActionBar.createMenu().addItem(id, R.drawable.outline_header_search).setIsSearchField(true)
        item.setSearchFieldHint(LocaleController.getString(R.string.Search))
        item.setActionBarMenuItemSearchListener(object : ActionBarMenuItem.ActionBarMenuItemSearchListener() {
            override fun onSearchExpand() {
                onExpand?.invoke(true)
            }

            override fun onSearchCollapse() {
                onExpand?.invoke(false)
            }

            override fun onTextChanged(editText: EditText) {
                val text = editText.text.toString()
                onQuery(J.lower(if (trim) text.trim() else text, locale))
            }
        })
        return item
    }

    final override fun onLongClick(item: UItem, view: View, position: Int, x: Float, y: Float): Boolean = false

    companion object {
        fun nextId(): Int = FeedIds.generateId()
    }
}
