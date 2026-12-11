package org.openl.rules.cloner;

import java.lang.ref.WeakReference;
import java.lang.reflect.Array;
import java.lang.reflect.InvocationHandler;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URI;
import java.net.URL;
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
import java.util.Collections;
import java.util.Date;
import java.util.Deque;
import java.util.EnumMap;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TimeZone;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.regex.Pattern;

import groovy.lang.MetaObjectProtocol;
import org.slf4j.Logger;

import org.openl.rules.calc.AnySpreadsheetResult;
import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.calc.StubSpreadSheetResult;
import org.openl.rules.helpers.CharRange;
import org.openl.rules.helpers.DateRange;
import org.openl.rules.helpers.DoubleRange;
import org.openl.rules.helpers.IntRange;
import org.openl.rules.helpers.StringRange;
import org.openl.rules.table.ILogicalTable;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMember;

/**
 * The cloner is used to deep cloning of Java Beans, Java collections and arrays. There was not a goal to do
 * the universal solution to cover all possible cases. It was inspired to create alternative which will work
 * on Java 17+ without illegal reflective access to the closed fields.
 *
 * @author Yury Molchan
 */
public final class Cloner {

    private Cloner() {
        // Utility class
    }

    private static final Set<Object> constants = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Set<Class<?>> immutable = Set.of(
            Void.class, String.class, Double.class, Integer.class, Long.class, Boolean.class, BigDecimal.class,
            BigInteger.class, Character.class, Byte.class, Short.class, Float.class, LocalDate.class, LocalTime.class,
            LocalDateTime.class, ZonedDateTime.class, OffsetDateTime.class, OffsetTime.class, Duration.class,
            Instant.class, Period.class, Locale.class, UUID.class, URI.class, URL.class, Year.class, Month.class,
            YearMonth.class, MonthDay.class, DayOfWeek.class, Class.class, Pattern.class, CharRange.class,
            DateRange.class, IntRange.class, DoubleRange.class, StringRange.class);
    private static final Set<Class<?>> doNotClone = Set.of(
            Path.class, Enum.class, MetaObjectProtocol.class, IOpenClass.class, IOpenMember.class,
            InvocationHandler.class, ILogicalTable.class, Logger.class);
    private static final Map<Class<?>, ICloner<?>> cloners = new HashMap<>();
    private static final Map<Class<?>, WeakReference<ICloner<?>>> cache = new WeakHashMap<>();

    static {
        constants.add(Collections.emptySet());
        constants.add(Collections.emptyNavigableSet());
        constants.add(Collections.emptySortedSet());

        constants.add(Collections.emptyMap());
        constants.add(Collections.emptyNavigableMap());
        constants.add(Collections.emptySortedMap());

        constants.add(Collections.emptyList());
        constants.add(Collections.emptyEnumeration());
        constants.add(Collections.emptyIterator());
        constants.add(Collections.emptyListIterator());
    }

    static {
        cloners.put(GregorianCalendar.class, ICloner.<GregorianCalendar>create(x -> {
            var result = new GregorianCalendar((TimeZone) x.getTimeZone().clone());
            result.setTimeInMillis(x.getTimeInMillis());
            return result;
        }));

        cloners.put(Date.class, ICloner.<Date>create(x1 -> new Date(x1.getTime())));
        cloners.put(Time.class, ICloner.<Date>create(x1 -> new Time(x1.getTime())));
        cloners.put(Timestamp.class, ICloner.<Date>create(x1 -> new Timestamp(x1.getTime())));
        cloners.put(java.sql.Date.class, ICloner.<Date>create(x1 -> new java.sql.Date(x1.getTime())));

        var listCloner = CollectionCloner.create(x -> new ArrayList<>(x.size()));
        var linkedListCloner = CollectionCloner.<Deque<Object>>create(x -> new LinkedList<>());
        var setCloner = CollectionCloner.<Set<Object>>create(x -> HashSet.newHashSet(x.size()));
        var linkedHashSetCloner = CollectionCloner.<Set<Object>>create(x -> LinkedHashSet.newLinkedHashSet(x.size()));
        var treeSetCloner = CollectionCloner.<SortedSet<Object>>create(x -> new TreeSet<>(x.comparator()));
        var mapCloner = MapCloner.<Map<Object, Object>, HashMap<Object, Object>>create(x -> HashMap.newHashMap(x.size()));
        var linkedMapCloner = MapCloner.<Map<Object, Object>, LinkedHashMap<Object, Object>>create(x -> LinkedHashMap.newLinkedHashMap(x.size()));
        var treeMapCloner = MapCloner.<SortedMap<Object, Object>, TreeMap<Object, Object>>create(x -> new TreeMap<>(x.comparator()));

        cloners.put(ArrayList.class, listCloner);
        cloners.put(LinkedList.class, linkedListCloner);
        cloners.put(HashSet.class, setCloner);
        cloners.put(HashMap.class, mapCloner);
        cloners.put(TreeMap.class, treeMapCloner);
        cloners.put(TreeSet.class, treeSetCloner);
        cloners.put(LinkedHashMap.class, linkedMapCloner);
        cloners.put(ConcurrentHashMap.class, MapCloner.create(x -> new ConcurrentHashMap<>(x.size())));
        cloners.put(ConcurrentLinkedQueue.class, CollectionCloner.create(x -> new ConcurrentLinkedQueue<>()));
        cloners.put(EnumMap.class, MapCloner.<EnumMap, EnumMap>create(x -> new EnumMap<>(x)));
        cloners.put(LinkedHashSet.class, linkedHashSetCloner);
        cloners.put(SpreadsheetResult.class, ICloner.<SpreadsheetResult>create(x -> {
            var result = new SpreadsheetResult(x);
            result.setResults(clone(x.getResults()));
            return result;
        }));
        cloners.put(StubSpreadSheetResult.class, ICloner.doNotClone);
        cloners.put(AnySpreadsheetResult.class, ICloner.doNotClone);

        // register private classes
        registerCloner("java.util.AbstractList$SubList", listCloner);
        registerCloner("java.util.ArrayList$SubList", listCloner);
        registerCloner("java.util.ImmutableCollections$List12", listCloner);
        registerCloner("java.util.ImmutableCollections$ListN", listCloner);
        registerCloner("java.util.ImmutableCollections$Set12", setCloner);
        registerCloner("java.util.ImmutableCollections$SetN", setCloner);
        registerCloner("java.util.ImmutableCollections$Map1", mapCloner);
        registerCloner("java.util.ImmutableCollections$MapN", mapCloner);

        registerCloner("java.util.Collections$UnmodifiableCollection", UnmodifiableCloner.create(Collections::unmodifiableCollection, listCloner));
        registerCloner("java.util.Collections$UnmodifiableRandomAccessList", UnmodifiableCloner.<List<Object>>create(Collections::unmodifiableList, listCloner));
        registerCloner("java.util.Collections$UnmodifiableSet", UnmodifiableCloner.create(Collections::unmodifiableSet, setCloner));
        registerCloner("java.util.Collections$UnmodifiableNavigableSet", UnmodifiableCloner.<NavigableSet<Object>>create(Collections::unmodifiableNavigableSet, treeSetCloner));
        registerCloner("java.util.Collections$UnmodifiableSortedSet", UnmodifiableCloner.create(Collections::unmodifiableSortedSet, treeSetCloner));
        registerCloner("java.util.Collections$UnmodifiableMap", UnmodifiableCloner.create(Collections::unmodifiableMap, mapCloner));
        registerCloner("java.util.Collections$UnmodifiableNavigableMap", UnmodifiableCloner.<NavigableMap<Object, Object>>create(Collections::unmodifiableNavigableMap, treeMapCloner));
        registerCloner("java.util.Collections$UnmodifiableSortedMap", UnmodifiableCloner.create(Collections::unmodifiableSortedMap, treeMapCloner));
    }

    private static void registerCloner(String privateClass, ICloner<?> fastCloner) {
        try {
            var classLoader = Cloner.class.getClassLoader();
            var subListClz = classLoader.loadClass(privateClass);
            cloners.put(subListClz, fastCloner);
        } catch (ClassNotFoundException ignore) {
            // ignore, seems a jdk does not have mentioned private class
        }
    }

    private static boolean skipClone(Class<?> clazz) {
        return clazz.isPrimitive() || isImmutable(clazz) || skipCloneInstanceOf(clazz);
    }

    /**
     * Whether the values of {@code clazz} never change, so a value is shared instead of copied: texts, numbers,
     * the dates and times of {@code java.time} and the ranges of OpenL, among others.
     */
    public static boolean isImmutable(Class<?> clazz) {
        return immutable.contains(clazz);
    }

    private static boolean skipCloneInstanceOf(Class<?> clazz) {
        for (Class<?> clz : doNotClone) {
            if (clz.isAssignableFrom(clazz)) {
                return true;
            }
        }
        return false;
    }

    public static <T> T clone(final T source) {
        if (source == null) {
            return null;
        }
        var clones = new IdentityHashMap<>();
        return clone(source, clones);
    }

    public static <T> T clone(T source, Map<Object, Object> clones) {
        if (source == null || constants.contains(source)) {
            return source;
        }

        Class<?> clazz = source.getClass();
        if (skipClone(clazz) || clazz == Object.class || clazz.isArray() && Array.getLength(source) == 0) {
            return source;
        }

        // do not clone the same instance again
        var clone = clones.get(source);
        if (clone != null) {
            return (T) clone;
        }

        var cloner = getCloner(clazz);
        var instance = cloner.getInstance(source);
        var target = instance;
        if (instance instanceof Wrapper w) {
            target = w.target;
            instance = w.unmodifiable;
        }
        clones.put(source, instance);
        cloner.clone(source, x -> clone(x, clones), target);
        return (T) instance;
    }

    private static <T> ICloner getCloner(Class<T> clazz) {
        ICloner<?> cloner;
        if (clazz.isArray()) {
            cloner = skipClone(clazz.getComponentType()) ? ArrayImmutableCloner.theInstance : ArrayCloner.theInstance;
        } else {
            cloner = cloners.get(clazz);
        }

        if (cloner != null) {
            return cloner;
        }

        WeakReference<ICloner<?>> ref;
        synchronized (cache) {
            // A WeakHashMap drops the entries of unloaded classes on a read too, so a read takes the lock as well
            ref = cache.get(clazz);
        }
        if (ref != null) {
            cloner = ref.get();
            if (cloner != null) {
                return cloner;
            }
        }

        cloner = ContainerCloners.of(clazz);
        if (cloner == null) {
            cloner = new BeanCloner<>(clazz);
        }
        synchronized (cache) {
            // there is no problem if multiple instances of the same cloner will be instantiated and placed at the same time.
            cache.put(clazz, new WeakReference<>(cloner));
        }
        return cloner;
    }
}
