package app.entinyflow.videofeed;

import java.util.Locale;

public final class J {
    private J() {}

    public static String fmt(String format, Object... args) {
        return String.format(format, args);
    }

    public static String fmt(Locale locale, String format, Object... args) {
        return String.format(locale, format, args);
    }

    public static String lower(String s, Locale locale) {
        return s.toLowerCase(locale);
    }
}
