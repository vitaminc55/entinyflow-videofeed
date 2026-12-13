package kotlin.text;

public final class StringsKt {
    private StringsKt() {}

    public static boolean contains$default(CharSequence $this, CharSequence other, boolean ignoreCase, int flags, Object marker) {
        return indexOf($this, other, 0, ignoreCase) >= 0;
    }

    public static boolean startsWith$default(String $this, String prefix, boolean ignoreCase, int flags, Object marker) {
        return regionMatches($this, prefix, 0, ignoreCase);
    }

    public static boolean regionMatches(String s, String prefix, int startIndex, boolean ignoreCase) {
        int len = prefix.length();
        if (startIndex < 0 || startIndex + len > s.length()) return false;
        for (int i = 0; i < len; i++) {
            char a = s.charAt(startIndex + i);
            char b = prefix.charAt(i);
            if (ignoreCase) {
                if (Character.toLowerCase(a) != Character.toLowerCase(b)
                        && Character.toUpperCase(a) != Character.toUpperCase(b)) return false;
            } else if (a != b) return false;
        }
        return true;
    }

    public static int indexOf(CharSequence s, CharSequence other, int startIndex, boolean ignoreCase) {
        if (other.length() == 0) return Math.min(startIndex, s.length());
        for (int i = Math.max(0, startIndex); i + other.length() <= s.length(); i++) {
            boolean match = true;
            for (int j = 0; j < other.length(); j++) {
                char a = s.charAt(i + j);
                char b = other.charAt(j);
                if (ignoreCase) {
                    if (Character.toLowerCase(a) != Character.toLowerCase(b)
                            && Character.toUpperCase(a) != Character.toUpperCase(b)) { match = false; break; }
                } else if (a != b) { match = false; break; }
            }
            if (match) return i;
        }
        return -1;
    }

    public static Long toLongOrNull(String s) {
        try {
            return Long.valueOf(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static CharSequence trim(CharSequence s) {
        return s.toString().trim();
    }
}
