package org.openl.rules.cloner;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.io.File;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.MonthDay;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.EnumMap;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import lombok.Getter;
import lombok.Setter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ClonerTest {

    static Stream<Arguments> testCloneImmutableObjects() {
        return Stream.of(
                arguments("immutable string"),
                arguments(1),
                arguments(2L),
                arguments(3.0),
                arguments(4.0f),
                arguments(false),
                arguments((Object) null),
                arguments(new BigDecimal("123.45")),
                arguments(new BigInteger("12345")),
                arguments(LocalDate.now()),
                arguments(LocalDateTime.now()),
                arguments(LocalTime.now()),
                arguments(ZonedDateTime.now()),
                arguments(OffsetDateTime.now()),
                arguments(OffsetTime.now()),
                arguments(Instant.now()),
                arguments(Duration.ofDays(2)),
                arguments(Period.ofDays(3)),
                arguments(UUID.randomUUID()),
                arguments(Year.now()),
                arguments(Month.JULY),
                arguments(YearMonth.now()),
                arguments(MonthDay.now()),
                arguments(DayOfWeek.THURSDAY),
                arguments(Pattern.compile(".+")),
                arguments(File.class),
                arguments(new Object()),

                arguments(Path.of("/some/path")),
                arguments(RoundingMode.FLOOR));
    }

    @ParameterizedTest
    @MethodSource
    void testCloneImmutableObjects(Object value) {
        assertNotCloned(value);
    }

    @Test
    void beanWithoutDefaultConstructorIsNotCloned() {
        var bean = new NoDefaultConstructor("value");

        var e = assertThrows(IllegalArgumentException.class, () -> Cloner.clone(bean));
        assertEquals(NoDefaultConstructor.class.getName() + " bean is non-public or haven't the default constructor.",
                e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> Cloner.clone(bean));
    }

    @Test
    void beansAreClonedFromManyThreadsAtOnce() throws Exception {
        var bean = new Beans();
        bean.setStr("text");
        bean.setBean(new Beans());
        try (var pool = Executors.newFixedThreadPool(4)) {
            var copies = pool.invokeAll(Collections.nCopies(8, () -> Cloner.clone(bean)));
            for (var copy : copies) {
                var cloned = (Beans) copy.get();
                assertNotSame(bean, cloned);
                assertEquals("text", cloned.getStr());
                assertNotSame(bean.getBean(), cloned.getBean());
            }
        }
    }

    @Test
    void testCloneEnumMap() {
        var enumMap = new EnumMap<DayOfWeek, String>(DayOfWeek.class);
        enumMap.put(DayOfWeek.MONDAY, "Monday");
        assertCloned(enumMap);
    }

    @Test
    void testCloneList() {
        assertCloned(List.of());
        assertCloned(List.of("one"));
        assertCloned(List.of("one", "two"));
        assertCloned(List.of("one", "two", "three"));

        assertCloned(new ArrayList<>(List.of()));
        assertCloned(new ArrayList<>(List.of("one")));
        assertCloned(new ArrayList<>(List.of("one", "two")));
        assertCloned(new ArrayList<>(List.of("one", "two", "three")));

        assertCloned(new LinkedList<>(List.of()));
        assertCloned(new LinkedList<>(List.of("one")));
        assertCloned(new LinkedList<>(List.of("one", "two")));
        assertCloned(new LinkedList<>(List.of("one", "two", "three")));
    }

    @Test
    void testCloneSet() {
        assertCloned(Set.of());
        assertCloned(Set.of(1));
        assertCloned(Set.of(1, 2));
        assertCloned(Set.of(1, 2, 3));

        assertCloned(new HashSet<>(Set.of()));
        assertCloned(new HashSet<>(Set.of(1)));
        assertCloned(new HashSet<>(Set.of(1, 2)));
        assertCloned(new HashSet<>(Set.of(1, 2, 3)));

        assertCloned(new LinkedHashSet<>(Set.of()));
        assertCloned(new LinkedHashSet<>(Set.of(1)));
        assertCloned(new LinkedHashSet<>(Set.of(1, 2)));
        assertCloned(new LinkedHashSet<>(Set.of(1, 2, 3)));

        assertCloned(new TreeSet<>(Set.of()));
        assertCloned(new TreeSet<>(Set.of(1)));
        assertCloned(new TreeSet<>(Set.of(1, 2)));
        assertCloned(new TreeSet<>(Set.of(1, 2, 3)));
    }

    @Test
    void testCloneMap() {
        assertCloned(Map.of());
        assertCloned(Map.of("one", 1));
        assertCloned(Map.of("one", 1, "two", 2));
        assertCloned(Map.of("one", 1, "two", 2, "three", 3));

        assertCloned(new HashMap<>(Map.of()));
        assertCloned(new HashMap<>(Map.of("one", 1)));
        assertCloned(new HashMap<>(Map.of("one", 1, "two", 2)));
        assertCloned(new HashMap<>(Map.of("one", 1, "two", 2, "three", 3)));

        assertCloned(new LinkedHashMap<>(Map.of()));
        assertCloned(new LinkedHashMap<>(Map.of("one", 1)));
        assertCloned(new LinkedHashMap<>(Map.of("one", 1, "two", 2)));
        assertCloned(new LinkedHashMap<>(Map.of("one", 1, "two", 2, "three", 3)));

        assertCloned(new ConcurrentHashMap<>(Map.of()));
        assertCloned(new ConcurrentHashMap<>(Map.of("one", 1)));
        assertCloned(new ConcurrentHashMap<>(Map.of("one", 1, "two", 2)));
        assertCloned(new ConcurrentHashMap<>(Map.of("one", 1, "two", 2, "three", 3)));

        assertCloned(new TreeMap<>(Map.of()));
        assertCloned(new TreeMap<>(Map.of("one", 1)));
        assertCloned(new TreeMap<>(Map.of("one", 1, "two", 2)));
        assertCloned(new TreeMap<>(Map.of("one", 1, "two", 2, "three", 3)));
    }

    @Test
    void testCloneEmptyCollections() {
        assertNotCloned(Collections.emptySet());
        assertNotCloned(Collections.emptyNavigableSet());
        assertNotCloned(Collections.emptySortedSet());

        assertNotCloned(Collections.emptyMap());
        assertNotCloned(Collections.emptyNavigableMap());
        assertNotCloned(Collections.emptySortedMap());

        assertNotCloned(Collections.emptyList());
        assertNotCloned(Collections.emptyEnumeration());
        assertNotCloned(Collections.emptyIterator());
        assertNotCloned(Collections.emptyListIterator());
    }

    @Test
    void testCloneUnmodifiableCollections() {
        assertCloned(Collections.unmodifiableCollection(new ArrayList<>()));
        assertCloned(Collections.unmodifiableCollection(new ArrayList<>(List.of("one", "two"))));
        assertCloned(Collections.unmodifiableList(new ArrayList<>()));
        assertCloned(Collections.unmodifiableList(new ArrayList<>(List.of("one", "two"))));

        assertCloned(Collections.unmodifiableSet(new HashSet<>()));
        assertCloned(Collections.unmodifiableSet(new HashSet<>(Set.of("one", "two"))));
        assertCloned(Collections.unmodifiableNavigableSet(new TreeSet<>()));
        assertCloned(Collections.unmodifiableNavigableSet(new TreeSet<>(Set.of(1, 2))));
        assertCloned(Collections.unmodifiableSortedSet(new TreeSet<>()));
        assertCloned(Collections.unmodifiableSortedSet(new TreeSet<>(Set.of(1, 2))));

        assertCloned(Collections.unmodifiableMap(new HashMap<>()));
        assertCloned(Collections.unmodifiableMap(new HashMap<>(Map.of("one", "two"))));
        assertCloned(Collections.unmodifiableNavigableMap(new TreeMap<>()));
        assertCloned(Collections.unmodifiableNavigableMap(new TreeMap<>(Map.of(1, 2))));
        assertCloned(Collections.unmodifiableSortedMap(new TreeMap<>()));
        assertCloned(Collections.unmodifiableSortedMap(new TreeMap<>(Map.of(1, 2))));
    }

    @Test
    void testCloneCustomObjects() {
        assertCloned(new GregorianCalendar());
        assertCloned(new Date());
        assertCloned(new Timestamp(300));
        assertCloned(new Time(200));
        assertCloned(new java.sql.Date(100));
    }

    @Test
    void testCloneIntArrays() {
        assertNotCloned(new int[0]);
        assertCloned(new int[]{1});
        assertCloned(new int[]{1, 2});
        assertCloned(new int[]{1, 2, 3});
        assertCloned(new int[]{1, 2, 3, 4});
    }

    @Test
    void testCloneIntegerArrays() {
        assertNotCloned(new Integer[0]);
        assertCloned(new Integer[]{1});
        assertCloned(new Integer[]{1, 2});
        assertCloned(new Integer[]{1, 2, 3});
        assertCloned(new Integer[]{1, 2, 3, 4});

        assertNotCloned(new Integer[]{});
        assertCloned(new Integer[]{null});
        assertCloned(new Integer[]{null, null});
        assertCloned(new Integer[]{null, null, null});
        assertCloned(new Integer[]{null, 2, null, 4});
    }

    @Test
    void testCloneDateArrays() {
        assertNotCloned(new Date[]{});
        assertCloned(new Date[]{new Date(12)});
        assertCloned(new Date[]{new Date(23), new Date(44)});
        assertCloned(new Date[]{new Date(23), null, new Date(44)});
        assertCloned(new Date[]{null});
    }

    @Test
    void testCloneObjectArrays() {
        assertNotCloned(new Object[0]);
        assertCloned(new Object[]{1});
        assertCloned(new Object[]{1, 2});
        assertCloned(new Object[]{1, 2, 3});
        assertCloned(new Object[]{1, 2, 3, 4});

        assertCloned(new Object[]{null});
        assertCloned(new Object[]{new Object()});
        assertCloned(new Object[]{new Object(), null, new Object()});
        assertCloned(new Object[]{new Object(), new Object(), new Object()});

        assertNotCloned(new Beans[0]);
        assertCloned(new Beans[1]);
    }

    @Test
    void testCloneArrayElements() {
        // Case 1
        Object[] arr1 = {new Beans()};
        Object[] cloned1 = Cloner.clone(arr1);
        assertNotSame(arr1, cloned1);
        assertEquals(arr1.length, cloned1.length);
        assertNotSame(arr1[0], cloned1[0]); // Not immutable

        // Case 2
        Object[] arr2 = {new Object()};
        Object[] cloned2 = Cloner.clone(arr2);
        assertNotSame(arr2, cloned2);
        assertEquals(arr2.length, cloned2.length);
        assertSame(arr2[0], cloned2[0]); // Immutable
    }

    @Test
    void testCloneWithNull() {
        assertNull(Cloner.clone(null));
    }

    @Test
    void testCloneWithCycles() {
        var list1 = new ArrayList<>();
        var list2 = new ArrayList<>();
        list1.add(list2);
        list2.add(list1);

        var clonedList1 = Cloner.clone(list1);
        var clonedList2 = (List<Object>) clonedList1.getFirst();

        assertNotSame(list1, clonedList1);
        assertNotSame(list2, clonedList2);
        assertSame(clonedList1, clonedList2.getFirst());
    }

    @Test
    void testCloneOfSameObject() {
        var o1 = new Object();
        var o2 = new Object();

        var obj1 = new Fields();
        obj1.f1 = o1;
        obj1.f2 = o2;
        obj1.f3 = o1;
        obj1.f4 = o2;
        var clone = Cloner.clone(obj1);
        assertSame(clone.f1, clone.f3);
        assertSame(clone.f2, clone.f4);

        var h1 = Set.of(1);
        var h2 = Set.of(1);
        obj1.f1 = h1;
        obj1.f2 = h2;
        obj1.f3 = h1;
        obj1.f4 = h2;
        clone = Cloner.clone(obj1);
        assertSame(clone.f1, clone.f3);
        assertSame(clone.f2, clone.f4);
        assertNotSame(clone.f1, clone.f2);
        assertNotSame(clone.f3, clone.f4);
    }

    @Test
    void testCloneBean() {

        var cache = new HashMap<>();
        var date = new Date(1234);
        var bean1 = new Beans();
        var bean2 = new Beans();
        bean1.setBean(bean2);
        bean2.setBean(bean1);

        bean1.setAge(10);
        bean2.setAge(20);
        bean1.setStr("100");
        bean2.setStr("200");
        bean1.setDate(date);
        bean2.setDate(date);

        var clone1 = Cloner.clone(bean1, cache);
        var clone2 = Cloner.clone(bean2, cache);
        assertNotSame(clone1, bean1);
        assertNotSame(clone2, bean2);

        assertSame(clone1, clone1.getBean().getBean());
        assertSame(clone1.getDate(), clone1.getBean().getDate());
        assertNotSame(bean1.getDate(), clone1.getBean().getDate());
        assertSame(bean1.getAge(), clone1.getAge());
        assertSame(bean1.getStr(), clone1.getStr());
        assertSame(bean2.getAge(), clone2.getAge());
        assertSame(bean2.getStr(), clone2.getStr());

        assertSame(clone1, clone2.getBean());
        assertSame(clone2, clone1.getBean());
    }

    private static void assertCloned(Object obj) {
        Object cloned = Cloner.clone(obj);
        assertNotSame(obj, cloned);
        assertEquals(obj, cloned);
    }

    private static void assertCloned(List<?> obj) {
        var cloned = Cloner.clone(obj);
        assertNotSame(obj, cloned);
        assertIterableEquals(obj, cloned);
    }

    private static void assertCloned(Collection<?> obj) {
        var cloned = Cloner.clone(obj);
        assertNotSame(obj, cloned);
        if (obj.equals(cloned) || obj.containsAll(cloned) && cloned.containsAll(obj)) {
            return;
        }
        assertEquals(obj, cloned);
    }

    private static void assertCloned(Object[] arr) {
        Object[] cloned = Cloner.clone(arr);
        assertNotSame(arr, cloned);
        assertArrayEquals(arr, cloned);
    }

    private static void assertCloned(int[] arr) {
        int[] cloned = Cloner.clone(arr);
        assertNotSame(arr, cloned);
        assertArrayEquals(arr, cloned);
    }

    private static void assertNotCloned(Object obj) {
        Object cloned = Cloner.clone(obj);
        assertSame(obj, cloned);
    }

    public static class NoDefaultConstructor {
        @Getter
        private final String value;

        public NoDefaultConstructor(String value) {
            this.value = value;
        }
    }

    public static class Fields {
        public Object f1, f2, f3, f4;
    }

    public static class Beans {
        @Getter
        @Setter
        private String str;
        @Getter
        @Setter
        private Date date;
        @Getter
        @Setter
        private int age;
        @Getter
        @Setter
        private Beans bean;
    }
}
