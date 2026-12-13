package kotlin.collections;

import java.util.Collections;
import java.util.Set;

public final class SetsKt {
    private SetsKt() {}

    public static <T> Set<T> emptySet() {
        return Collections.emptySet();
    }
}
