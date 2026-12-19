package app.entinyflow.videofeed

import org.telegram.messenger.LocaleController

// entiny: plugin strings, en/uk/zh, resolved lazily so locale changes apply
object S {
    private val uk get() = LocaleController.getLocaleStringIso639() == "uk"
    private val zh get() = LocaleController.getLocaleStringIso639().startsWith("zh")

    private fun pick(en: String, ua: String, zh: String) = when {
        uk -> ua
        this.zh -> zh
        else -> en
    }

    @JvmStatic
    fun fmt(template: String, vararg args: Any?): String = J.fmt(template, *args)

    val VideoFeed get() = pick("Video feed", "Стрічка відео", "视频流")
    val Filter get() = pick("Filters", "Фільтри", "筛选")
    val Refresh get() = pick("Reload feed", "Оновити стрічку", "重新加载")
    val Empty get() = pick("No videos found in your chats yet.", "У ваших чатах поки немає відео.", "你的聊天中暂无视频。")
    val Exhausted get() = pick("You have seen all available videos.", "Ви переглянули всі доступні відео.", "已看完所有可用视频。")

    val BookmarkAdded get() = pick("Added to bookmarks", "Додано до закладок", "已加入书签")
    val BookmarkRemoved get() = pick("Bookmark removed", "Закладку видалено", "已取消书签")
    val BookmarksLimit get() = pick("Bookmark limit reached (%1${'$'}d per chat)", "Досягнуто ліміту закладок (%1${'$'}d на чат)", "已达书签上限（每个聊天 %1${'$'}d 个）")

    val Sources get() = pick("Sources", "Джерела", "视频源")
    val SourcesPick get() = pick("Select sources", "Вибрати джерела", "选择视频源")
    val SourcesAll get() = pick("All groups and channels", "Усі групи та канали", "所有群组和频道")
    val SourcesCount get() = pick("%1${'$'}d selected", "Вибрано: %1${'$'}d", "已选 %1${'$'}d 个")
    val SourcesInfo get() = pick(
        "Choose groups and channels to pull videos from. Leave empty to use all of them.",
        "Виберіть групи та канали, звідки брати відео. Залиште порожнім, щоб використовувати всі.",
        "选择要从中获取视频的群组和频道。留空则使用全部。"
    )
    val NoSources get() = pick("No groups or channels found.", "Груп чи каналів не знайдено.", "未找到群组或频道。")
    val NoSourceMatch get() = pick("No chats match your search.", "Немає чатів, що відповідають пошуку.", "没有匹配搜索的聊天。")

    val Duration get() = pick("Duration", "Тривалість", "时长")
    val DurAny get() = pick("Any length", "Будь-яка тривалість", "不限时长")
    val Dur5m get() = pick("Under 5 min", "До 5 хв", "5 分钟以内")
    val Dur10m get() = pick("Under 10 min", "До 10 хв", "10 分钟以内")
    val Dur30m get() = pick("Under 30 min", "До 30 хв", "30 分钟以内")
    val Dur1h get() = pick("Under 1 hour", "До 1 год", "1 小时以内")

    val Orientation get() = pick("Orientation", "Орієнтація", "方向")
    val OrientAny get() = pick("Any", "Будь-яка", "不限")
    val OrientPortrait get() = pick("Portrait", "Вертикальні", "竖屏")
    val OrientLandscape get() = pick("Landscape", "Горизонтальні", "横屏")

    val Size get() = pick("File size", "Розмір файлу", "文件大小")
    val SizeAny get() = pick("Any size", "Будь-який розмір", "不限大小")
    val SizeSmall get() = pick("Under 300 MB", "До 300 МБ", "300 MB 以内")
    val SizeMedium get() = pick("Under 500 MB", "До 500 МБ", "500 MB 以内")
    val SizeLarge get() = pick("Under 1 GB", "До 1 ГБ", "1 GB 以内")

    val Network get() = pick("Network", "Мережа", "网络")
    val PreloadMetered get() = pick("Preload on mobile data", "Попереднє завантаження в мобільній мережі", "移动网络下预加载")

    val Quality get() = pick("Stream quality", "Якість стрімінгу", "在线播放画质")
    val QualityAuto get() = pick("Auto (highest)", "Авто (найвища)", "自动（最高画质）")
    val Quality1080 get() = pick("Up to 1080p", "До 1080p", "1080P 及以下")
    val Quality720 get() = pick("Up to 720p", "До 720p", "720P 及以下")
    val Quality480 get() = pick("Up to 480p", "До 480p", "480P 及以下")

    val OpenFailed get() = pick("Can't open this chat right now", "Наразі не вдається відкрити цей чат", "暂时无法打开该聊天")
}
