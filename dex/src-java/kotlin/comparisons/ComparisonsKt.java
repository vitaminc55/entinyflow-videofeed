package kotlin.comparisons;

public final class ComparisonsKt {
    private ComparisonsKt() {}

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static int compareValues(Comparable a, Comparable b) {
        if (a == null) return b == null ? 0 : -1;
        if (b == null) return 1;
        return a.compareTo(b);
    }
}
