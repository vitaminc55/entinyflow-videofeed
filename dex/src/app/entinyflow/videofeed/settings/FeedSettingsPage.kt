package app.entinyflow.videofeed.settings

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.view.View
import android.widget.EditText
import app.entinyflow.videofeed.FeedIds
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.TextCell
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalFragment
import java.util.Locale

// entiny: minimal settings page base for the plugin, replaces the fork's SettingsPageActivity
abstract class FeedSettingsPage : UniversalFragment() {

    override fun useSimpleActionBar(): Boolean = true

    override fun createView(context: Context): View {
        return super.createView(context).also {
            listView.setSections()
            listView.setSectionsDrawBackground(true)
            listView.clipToPadding = false
        }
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
                onQuery((if (trim) text.trim() else text).lowercase(locale))
            }
        })
        return item
    }

    final override fun onLongClick(item: UItem, view: View, position: Int, x: Float, y: Float): Boolean = false

    companion object {
        fun nextId(): Int = FeedIds.generateId()
    }
}
