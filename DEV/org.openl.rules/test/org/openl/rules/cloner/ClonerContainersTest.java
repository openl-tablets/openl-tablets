package org.openl.rules.cloner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.time.DayOfWeek;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Vector;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The collections and the maps the cloner has no cloner of its own for keep their elements, cloned.
 */
class ClonerContainersTest {

    static Stream<Collection<Object>> sameClassCollections() {
        return Stream.of(new Vector<>(dates()),
                new ArrayDeque<>(dates()),
                new CopyOnWriteArrayList<>(dates()),
                new MyList(dates()),
                new PriorityQueue<>(dates()),
                new ConcurrentSkipListSet<>(dates()));
    }

    @ParameterizedTest
    @MethodSource
    void sameClassCollections(Collection<Object> source) {
        var clone = Cloner.clone(source);
        assertSame(source.getClass(), clone.getClass());
        assertElementsCloned(source, clone);
    }

    static Stream<Collection<Object>> viewCollections() {
        return Stream.of(Arrays.asList(dates().toArray()),
                Collections.singletonList(new Date(1)),
                Collections.unmodifiableList(new LinkedList<>(dates())),
                Collections.synchronizedList(new ArrayList<>(dates())),
                List.copyOf(dates()).subList(0, 2),
                new ArrayList<Object>(dates()).reversed());
    }

    @ParameterizedTest
    @MethodSource
    void viewCollections(Collection<Object> source) {
        var clone = Cloner.clone(source);
        assertInstanceOf(List.class, clone);
        assertElementsCloned(source, clone);
    }

    static Stream<Collection<?>> viewSets() {
        return Stream.of(Collections.singleton(new Date(1)), new HashMap<>(Map.of(new Date(1), 1)).keySet());
    }

    @ParameterizedTest
    @MethodSource
    void viewSets(Collection<?> source) {
        var clone = Cloner.clone(source);
        assertInstanceOf(Set.class, clone);
        assertElementsCloned(source, clone);
    }

    @ParameterizedTest
    @MethodSource
    void sortedViews(SortedSet<Object> source) {
        var clone = Cloner.clone(source);
        assertInstanceOf(SortedSet.class, clone);
        assertSame(source.comparator(), ((SortedSet<?>) clone).comparator());
        assertElementsCloned(source, clone);
    }

    static Stream<SortedSet<Object>> sortedViews() {
        var set = new TreeSet<Object>(Comparator.comparing(Date.class::cast).reversed());
        set.addAll(dates());
        return Stream.of(Collections.synchronizedSortedSet(set), set.headSet(new Date(0)));
    }

    @ParameterizedTest
    @MethodSource
    void maps(Map<Object, Object> source) {
        var clone = Cloner.clone(source);
        assertNotSame(source, clone);
        assertEquals(source, clone);
        if (source instanceof SortedMap && source.getClass().getName().startsWith("java.util.Collections$")) {
            assertInstanceOf(TreeMap.class, clone);
        } else if (source.getClass().getName().startsWith("java.util.Collections$")) {
            assertInstanceOf(LinkedHashMap.class, clone);
        } else {
            assertSame(source.getClass(), clone.getClass());
        }
        source.forEach((key, value) -> assertNotSame(value, clone.get(key)));
    }

    static Stream<Map<Object, Object>> maps() {
        var tree = new TreeMap<Object, Object>(Comparator.comparing(Integer.class::cast).reversed());
        tree.put(1, new Date(1));
        return Stream.of(new Hashtable<>(Map.of(1, new Date(1))),
                new WeakHashMap<>(Map.of(1, new Date(1))),
                new ConcurrentSkipListMap<>(Map.of(1, new Date(1), 2, new Date(2))),
                Collections.singletonMap(1, new Date(1)),
                Collections.synchronizedMap(new HashMap<>(Map.of(1, new Date(1)))),
                Collections.synchronizedSortedMap(tree));
    }

    @ParameterizedTest
    @MethodSource
    void enumSets(Set<DayOfWeek> source) {
        var clone = Cloner.clone(source);
        assertNotSame(source, clone);
        assertEquals(source, clone);
        assertInstanceOf(EnumSet.class, clone);
    }

    static Stream<Set<DayOfWeek>> enumSets() {
        return Stream.of(EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), EnumSet.noneOf(DayOfWeek.class));
    }

    private static List<Object> dates() {
        return new ArrayList<>(List.of(new Date(3), new Date(1), new Date(2)));
    }

    private static void assertElementsCloned(Collection<?> source, Object clone) {
        assertNotSame(source, clone);
        var cloned = (Collection<?>) clone;
        assertIterableEquals(new ArrayList<>(source), new ArrayList<>(cloned));
        var sourceElements = source.iterator();
        for (var element : cloned) {
            assertNotSame(sourceElements.next(), element);
        }
    }

    /** A list of a library: its own class without bean properties. */
    public static class MyList extends ArrayList<Object> {
        public MyList() {
        }

        MyList(Collection<Object> elements) {
            super(elements);
        }
    }
}
