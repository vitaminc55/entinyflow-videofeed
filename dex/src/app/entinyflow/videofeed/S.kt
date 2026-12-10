package app.entinyflow.videofeed

import org.telegram.messenger.LocaleController

// entiny: plugin strings, en/uk, resolved lazily so locale changes apply
object S {
    private val uk get() = LocaleController.getLocaleStringIso639() == "uk"

    private fun pick(en: String, ua: String) = if (uk) ua else en

    @JvmStatic
    fun fmt(template: String, vararg args: Any?): String = String.format(template, *args)

    val VideoFeed get() = pick("Video feed", "Стрічка відео")
    val Filter get() = pick("Filters", "Фільтри")
    val Refresh get() = pick("Reload feed", "Оновити стрічку")
    val Empty get() = pick("No videos found in your chats yet.", "У ваших чатах поки немає відео.")
    val Exhausted get() = pick("You have seen all available videos.", "Ви переглянули всі доступні відео.")

    val BookmarkAdded get() = pick("Added to bookmarks", "Додано до закладок")
    val BookmarkRemoved get() = pick("Bookmark removed", "Закладку видалено")
    val BookmarksLimit get() = pick("Bookmark limit reached (%1${'$'}d per chat)", "Досягнуто ліміту закладок (%1${'$'}d на чат)")

    val Sources get() = pick("Sources", "Джерела")
    val SourcesPick get() = pick("Select sources", "Вибрати джерела")
    val SourcesAll get() = pick("All groups and channels", "Усі групи та канали")
    val SourcesCount get() = pick("%1${'$'}d selected", "Вибрано: %1${'$'}d")
    val SourcesInfo get() = pick(
        "Choose groups and channels to pull videos from. Leave empty to use all of them.",
        "Виберіть групи та канали, звідки брати відео. Залиште порожнім, щоб використовувати всі."
    )
    val NoSources get() = pick("No groups or channels found.", "Груп чи каналів не знайдено.")
    val NoSourceMatch get() = pick("No chats match your search.", "Немає чатів, що відповідають пошуку.")

    val Duration get() = pick("Duration", "Тривалість")
    val DurAny get() = pick("Any length", "Будь-яка тривалість")
    val Dur5m get() = pick("Under 5 min", "До 5 хв")
    val Dur10m get() = pick("Under 10 min", "До 10 хв")
    val Dur30m get() = pick("Under 30 min", "До 30 хв")
    val Dur1h get() = pick("Under 1 hour", "До 1 год")

    val Orientation get() = pick("Orientation", "Орієнтація")
    val OrientAny get() = pick("Any", "Будь-яка")
    val OrientPortrait get() = pick("Portrait", "Вертикальні")
    val OrientLandscape get() = pick("Landscape", "Горизонтальні")

    val Size get() = pick("File size", "Розмір файлу")
    val SizeAny get() = pick("Any size", "Будь-який розмір")
    val SizeSmall get() = pick("Under 300 MB", "До 300 МБ")
    val SizeMedium get() = pick("Under 500 MB", "До 500 МБ")
    val SizeLarge get() = pick("Under 1 GB", "До 1 ГБ")

    val Network get() = pick("Network", "Мережа")
    val PreloadMetered get() = pick("Preload on mobile data", "Попереднє завантаження в мобільній мережі")
}
