package kotlin.collections;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// entiny: minimal stdlib facade for apps whose kotlin-stdlib was R8-stripped
public final class CollectionsKt {
    private CollectionsKt() {}

    public static int collectionSizeOrDefault(Iterable<?> iterable, int defaultValue) {
        if (iterable instanceof Collection) return ((Collection<?>) iterable).size();
        int count = 0;
        for (Object ignored : iterable) count++;
        return count == 0 && defaultValue != 0 ? defaultValue : count;
    }

    public static <T> List<T> distinct(Iterable<T> iterable) {
        return new ArrayList<>(new LinkedHashSet<>(toSet(iterable)));
    }

    public static <T> List<T> emptyList() {
        return Collections.emptyList();
    }

    public static <T> T firstOrNull(List<T> list) {
        return list.isEmpty() ? null : list.get(0);
    }

    public static <T> T getOrNull(List<T> list, int index) {
        return index >= 0 && index < list.size() ? list.get(index) : null;
    }

    public static <T> List<T> listOf(T element) {
        return Collections.singletonList(element);
    }

    public static <T> List<T> listOf(T... elements) {
        List<T> list = new ArrayList<>(elements.length);
        Collections.addAll(list, elements);
        return list;
    }

    public static <T> void sortWith(List<T> list, Comparator<? super T> comparator) {
        list.sort(comparator);
    }

    public static void throwCountOverflow() {
        throw new ArithmeticException("Count overflow has happened.");
    }

    public static <T> List<T> toMutableList(Collection<T> collection) {
        return new ArrayList<>(collection);
    }

    public static <T> Set<T> toMutableSet(Iterable<T> iterable) {
        return new LinkedHashSet<>(toSet(iterable));
    }

    public static <T> Set<T> toSet(Iterable<T> iterable) {
        Set<T> set = new LinkedHashSet<>();
        for (T t : iterable) set.add(t);
        return set;
    }
}
