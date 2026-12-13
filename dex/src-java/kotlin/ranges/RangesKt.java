package kotlin.ranges;

public final class RangesKt {
    private RangesKt() {}

    public static float coerceAtLeast(float v, float min) { return v < min ? min : v; }
    public static int coerceAtLeast(int v, int min) { return v < min ? min : v; }
    public static long coerceAtLeast(long v, long min) { return v < min ? min : v; }
    public static int coerceAtMost(int v, int max) { return v > max ? max : v; }
    public static float coerceIn(float v, float min, float max) { return v < min ? min : (v > max ? max : v); }
    public static int coerceIn(int v, int min, int max) { return v < min ? min : (v > max ? max : v); }
    public static long coerceIn(long v, long min, long max) { return v < min ? min : (v > max ? max : v); }
}
