package org.openl.conf;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

import org.openl.binding.INameSpacedTypeFactory;
import org.openl.binding.exception.AmbiguousTypeException;
import org.openl.rules.binding.TableProperties;
import org.openl.rules.calc.AnySpreadsheetResult;
import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.enumeration.CaProvincesEnum;
import org.openl.rules.enumeration.CaRegionsEnum;
import org.openl.rules.enumeration.CountriesEnum;
import org.openl.rules.enumeration.CurrenciesEnum;
import org.openl.rules.enumeration.DTEmptyResultProcessingEnum;
import org.openl.rules.enumeration.LanguagesEnum;
import org.openl.rules.enumeration.OriginsEnum;
import org.openl.rules.enumeration.RecalculateEnum;
import org.openl.rules.enumeration.RegionsEnum;
import org.openl.rules.enumeration.UsRegionsEnum;
import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.enumeration.ValidateDTEnum;
import org.openl.rules.helpers.CharRange;
import org.openl.rules.helpers.DateRange;
import org.openl.rules.helpers.DoubleRange;
import org.openl.rules.helpers.IntRange;
import org.openl.rules.helpers.StringRange;
import org.openl.types.IOpenClass;
import org.openl.types.NullOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ClassUtils;
import org.openl.util.RuntimeExceptionWrapper;

/**
 * Resolves Java types to OpenClass types by a simple or canonical class name.
 *
 * @author Yury Molchan
 */
// Rules may refer to every java.lang and java.util type by its short name, the deprecated ones included.
@SuppressWarnings("java:S5738")
public class TypeResolver implements INameSpacedTypeFactory {

    /** The mark between the name of a package and the name of a class in it. */
    private static final String PACKAGE_SEPARATOR = ".";

    private static final HashMap<String, IOpenClass> CORE_CLASSES = new HashMap<>();

    static {
        // For backward compatibility with old types in rules
        putLegacy("BigDecimalValue", BigDecimal.class);
        putLegacy("DoubleValue", Double.class);
        putLegacy("DoubleValuePercent", Double.class);
        putLegacy("FloatValue", Float.class);
        putLegacy("BigIntegerValue", BigInteger.class);
        putLegacy("LongValue", Long.class);
        putLegacy("IntValue", Integer.class);
        putLegacy("ShortValue", Short.class);
        putLegacy("ByteValue", Byte.class);
        putLegacy("StringValue", String.class);
        putLegacy("ObjectValue", Object.class);

        // Primitives
        putClass(int.class);
        putClass(long.class);
        putClass(char.class);
        putClass(short.class);
        putClass(byte.class);
        putClass(double.class);
        putClass(float.class);
        putClass(boolean.class);
        putClass(void.class);

        // java.lang: Standard final types
        putClass(Integer.class);
        putClass(Long.class);
        putClass(Character.class);
        putClass(Short.class);
        putClass(Byte.class);
        putClass(Double.class);
        putClass(Float.class);
        putClass(Boolean.class);
        putClass(Void.class);
        putClass(String.class);

        // java.lang: Base classes
        putClass(Number.class);
        putClass(Object.class);
        putClass(Record.class);
        putClass(Class.class);
        putClass(Enum.class);

        // java.lang: Exceptions
        putClass(AbstractMethodError.class);
        putClass(ArithmeticException.class);
        putClass(ArrayIndexOutOfBoundsException.class);
        putClass(ArrayStoreException.class);
        putClass(AssertionError.class);
        putClass(BootstrapMethodError.class);
        putClass(ClassCastException.class);
        putClass(ClassCircularityError.class);
        putClass(ClassFormatError.class);
        putClass(ClassNotFoundException.class);
        putClass(CloneNotSupportedException.class);
        putClass(EnumConstantNotPresentException.class);
        putClass(Error.class);
        putClass(Exception.class);
        putClass(ExceptionInInitializerError.class);
        putClass(IllegalAccessError.class);
        putClass(IllegalAccessException.class);
        putClass(IllegalArgumentException.class);
        putClass(IllegalCallerException.class);
        putClass(IllegalMonitorStateException.class);
        putClass(IllegalStateException.class);
        putClass(IllegalThreadStateException.class);
        putClass(IncompatibleClassChangeError.class);
        putClass(IndexOutOfBoundsException.class);
        putClass(InstantiationError.class);
        putClass(InstantiationException.class);
        putClass(InternalError.class);
        putClass(InterruptedException.class);
        putClass(LayerInstantiationException.class);
        putClass(LinkageError.class);
        putClass(MatchException.class);
        putClass(NegativeArraySizeException.class);
        putClass(NoClassDefFoundError.class);
        putClass(NoSuchFieldError.class);
        putClass(NoSuchFieldException.class);
        putClass(NoSuchMethodError.class);
        putClass(NoSuchMethodException.class);
        putClass(NullPointerException.class);
        putClass(NumberFormatException.class);
        putClass(OutOfMemoryError.class);
        putClass(ReflectiveOperationException.class);
        putClass(RuntimeException.class);
        putClass(SecurityException.class);
        putClass(StackOverflowError.class);
        putClass(StringIndexOutOfBoundsException.class);
        putClass(Throwable.class);
        putClass(TypeNotPresentException.class);
        putClass(UnknownError.class);
        putClass(UnsatisfiedLinkError.class);
        putClass(UnsupportedClassVersionError.class);
        putClass(UnsupportedOperationException.class);
        putClass(VerifyError.class);
        putClass(VirtualMachineError.class);
        putClass(WrongThreadException.class);

        // java.lang: Annotations
        putClass(Deprecated.class);
        putClass(FunctionalInterface.class);
        putClass(Override.class);
        putClass(SafeVarargs.class);
        putClass(SuppressWarnings.class);

        // java.lang: Interfaces
        putClass(Appendable.class);
        putClass(AutoCloseable.class);
        putClass(CharSequence.class);
        putClass(Cloneable.class);
        putClass(Comparable.class);
        putClass(Iterable.class);
        putClass(ProcessHandle.class);
        putClass(Readable.class);
        putClass(Runnable.class);

        // java.lang
        putClass(ClassLoader.class);
        putClass(ClassValue.class);
        putClass(InheritableThreadLocal.class);
        putClass(Math.class);
        putClass(Module.class);
        putClass(ModuleLayer.class);
        putClass(Package.class);
        putClass(Process.class);
        putClass(ProcessBuilder.class);
        putClass(Runtime.class);
        putClass(RuntimePermission.class);
        putClass(StackTraceElement.class);
        putClass(StackWalker.class);
        putClass(StrictMath.class);
        putClass(StringBuffer.class);
        putClass(StringBuilder.class);
        putClass(System.class);
        putClass(Thread.class);
        putClass(ThreadGroup.class);
        putClass(ThreadLocal.class);

        // java.util
        putClass(AbstractCollection.class);
        putClass(AbstractList.class);
        putClass(AbstractMap.class);
        putClass(AbstractQueue.class);
        putClass(AbstractSequentialList.class);
        putClass(AbstractSet.class);
        putClass(ArrayDeque.class);
        putClass(ArrayList.class);
        putClass(Arrays.class);
        putClass(Base64.class);
        putClass(BitSet.class);
        putClass(Calendar.class);
        putClass(Collection.class);
        putClass(Collections.class);
        putClass(Comparator.class);
        putClass(ConcurrentModificationException.class);
        putClass(Currency.class);
        putClass(Date.class);
        putClass(Deque.class);
        putClass(Dictionary.class);
        putClass(DoubleSummaryStatistics.class);
        putClass(DuplicateFormatFlagsException.class);
        putClass(EmptyStackException.class);
        putClass(Enumeration.class);
        putClass(EnumMap.class);
        putClass(EnumSet.class);
        putClass(EventListener.class);
        putClass(EventListenerProxy.class);
        putClass(EventObject.class);
        putClass(FormatFlagsConversionMismatchException.class);
        putClass(Formattable.class);
        putClass(FormattableFlags.class);
        putClass(Formatter.class);
        putClass(FormatterClosedException.class);
        putClass(GregorianCalendar.class);
        putClass(HashMap.class);
        putClass(HashSet.class);
        putClass(Hashtable.class);
        putClass(IdentityHashMap.class);
        putClass(IllegalFormatCodePointException.class);
        putClass(IllegalFormatConversionException.class);
        putClass(IllegalFormatException.class);
        putClass(IllegalFormatFlagsException.class);
        putClass(IllegalFormatPrecisionException.class);
        putClass(IllegalFormatWidthException.class);
        putClass(IllformedLocaleException.class);
        putClass(InputMismatchException.class);
        putClass(IntSummaryStatistics.class);
        putClass(InvalidPropertiesFormatException.class);
        putClass(Iterator.class);
        putClass(LinkedHashMap.class);
        putClass(LinkedHashSet.class);
        putClass(LinkedList.class);
        putClass(List.class);
        putClass(ListIterator.class);
        putClass(ListResourceBundle.class);
        putClass(Locale.class);
        putClass(LongSummaryStatistics.class);
        putClass(Map.class);
        putClass(MissingFormatArgumentException.class);
        putClass(MissingFormatWidthException.class);
        putClass(MissingResourceException.class);
        putClass(NavigableMap.class);
        putClass(NavigableSet.class);
        putClass(NoSuchElementException.class);
        putClass(Objects.class);
        putClass(Optional.class);
        putClass(OptionalDouble.class);
        putClass(OptionalInt.class);
        putClass(OptionalLong.class);
        putClass(PrimitiveIterator.class);
        putClass(PriorityQueue.class);
        putClass(Properties.class);
        putClass(PropertyPermission.class);
        putClass(PropertyResourceBundle.class);
        putClass(Queue.class);
        putClass(Random.class);
        putClass(RandomAccess.class);
        putClass(ResourceBundle.class);
        putClass(Scanner.class);
        putClass(ServiceConfigurationError.class);
        putClass(ServiceLoader.class);
        putClass(Set.class);
        putClass(SimpleTimeZone.class);
        putClass(SortedMap.class);
        putClass(SortedSet.class);
        putClass(Spliterator.class);
        putClass(Spliterators.class);
        putClass(SplittableRandom.class);
        putClass(Stack.class);
        putClass(StringJoiner.class);
        putClass(StringTokenizer.class);
        putClass(Timer.class);
        putClass(TimerTask.class);
        putClass(TimeZone.class);
        putClass(TooManyListenersException.class);
        putClass(TreeMap.class);
        putClass(TreeSet.class);
        putClass(UnknownFormatConversionException.class);
        putClass(UnknownFormatFlagsException.class);
        putClass(UUID.class);
        putClass(Vector.class);
        putClass(WeakHashMap.class);

        //java.math
        putClass(BigDecimal.class);
        putClass(BigInteger.class);
        putClass(MathContext.class);
        putClass(RoundingMode.class);

        // OpenL types
        putClass(CharRange.class);
        putClass(DateRange.class);
        putClass(IntRange.class);
        putClass(StringRange.class);
        putClass(DoubleRange.class);

        putClass(SpreadsheetResult.class);
        putClass(AnySpreadsheetResult.class);
        putClass(TableProperties.class);

        // OpenL generated enums
        putClass(CaProvincesEnum.class);
        putClass(CaRegionsEnum.class);
        putClass(CountriesEnum.class);
        putClass(CurrenciesEnum.class);
        putClass(LanguagesEnum.class);
        putClass(RegionsEnum.class);
        putClass(OriginsEnum.class);
        putClass(UsRegionsEnum.class);
        putClass(UsStatesEnum.class);
        putClass(DTEmptyResultProcessingEnum.class);
        putClass(RecalculateEnum.class);
        putClass(ValidateDTEnum.class);
    }

    private final ClassLoader classLoader;

    /** The types found by their short names among the imports, with the import that gives each. */
    private final ConcurrentHashMap<String, Imported> aliases = new ConcurrentHashMap<>();

    /** The classes the module imports by name, by their simple names; checked like any class when first resolved. */
    private final Map<String, Class<?>> imported = new HashMap<>();

    private final Collection<String> packages;

    /** Tells the names of the classes the module generates itself, such as the beans of its Datatypes. */
    private final Predicate<String> generated;

    /**
     * Records the imports that give the types the module finds. It is {@code null} when the module keeps no record.
     */
    private final @Nullable ImportUsage usage;

    /** The project classes whose named classes all have been loaded. */
    private final Set<Class<?>> complete = ConcurrentHashMap.newKeySet();

    public TypeResolver(ClassLoader classLoader) {
        this.classLoader = classLoader;
        packages = List.of();
        generated = name -> false;
        usage = null;
    }

    /**
     * @param generated tells whether the module generates the class of the given name itself, so a project class
     *                  may name it before it exists
     * @param usage     records the short names the module looks for among its imports. It also records the import
     *                  that gives a found type, unless OpenL gives the same type by default. {@code null} keeps no
     *                  record
     */
    public TypeResolver(ClassLoader classLoader,
                        Collection<Class<?>> classes,
                        Collection<String> packages,
                        Predicate<String> generated,
                        @Nullable ImportUsage usage) {
        this.classLoader = classLoader;
        this.generated = generated;
        this.usage = usage;
        for (var cls : classes) {
            imported.put(cls.getSimpleName(), cls);
        }
        this.packages = packages;
    }

    /** Registers an old type of rules by its short and its qualified name. */
    private static void putLegacy(String name, Class<?> type) {
        var openClass = JavaOpenClass.getOpenClass(type);
        CORE_CLASSES.put(name, openClass);
        CORE_CLASSES.put("org.openl.meta." + name, openClass);
    }

    private static void putClass(Class<?> clazz) {
        CORE_CLASSES.put(clazz.getSimpleName(), JavaOpenClass.getOpenClass(clazz));
        CORE_CLASSES.put(clazz.getCanonicalName(), JavaOpenClass.getOpenClass(clazz));
    }

    /** Whether OpenL gives the class by its short name to every module, with no import. */
    public static boolean isDefault(Class<?> type) {
        return defaultType(type.getSimpleName()) == type;
    }

    /** The class that OpenL gives by this short name to every module, with no import, or {@code null}. */
    public static @Nullable Class<?> defaultType(String name) {
        var core = CORE_CLASSES.get(name);
        return core == null ? null : core.getInstanceClass();
    }

    private final ConcurrentHashMap<String, IOpenClass> found = new ConcurrentHashMap<>();

    @Override
    public @Nullable IOpenClass getType(String name) throws AmbiguousTypeException {
        if (name.indexOf(' ') >= 0) {
            // The name of a type of the rules, such as the merged result of several spreadsheets: 'A & B'
            return null;
        }
        var foundTypes = new HashSet<IOpenClass>();

        var cls = CORE_CLASSES.get(name);
        if (cls == null) {
            // If a type absent in the core classes, try to find in Java class loaders.
            cls = found.get(name);
            if (cls == null) {
                cls = loadClass(name);
                if (cls == null) {
                    cls = NullOpenClass.the;
                }
                found.put(name, cls);
            }
        }
        if (cls != NullOpenClass.the) {
            foundTypes.add(cls);
        }

        var alias = findInPackages(name);
        if (alias.from() != null) {
            foundTypes.add(alias.type());
            if (usage != null && !alias.type().equals(cls)) {
                usage.use(alias.from());
            }
        }

        return switch (foundTypes.size()) {
            case 0 -> null;
            case 1 -> foundTypes.iterator().next();
            default -> throw new AmbiguousTypeException(name, new ArrayList<>(foundTypes));
        };
    }

    /**
     * Finds the type by its simple name among the imported classes or in the imported packages.
     *
     * @return the found type with its import, or {@link Imported#NONE} when none is found
     */
    private Imported findInPackages(String name) {
        var alias = aliases.get(name);
        if (alias == null) {
            var candidates = usage == null ? packages : lookUp(usage, name);
            // A class is loaded outside the lock of the map, as loading it may take long
            alias = loadImported(name, candidates);
            aliases.put(name, alias);
        }
        return alias;
    }

    /**
     * Records the class of the short name in each imported package that has one. The classes are only loaded, so a
     * class the module does not take does not fail the compilation. A class that cannot be loaded is recorded as such:
     * the search of the type fails on it when it tries that package.
     *
     * @return the packages that may have the class, in the order the search tries them
     */
    private List<String> lookUp(ImportUsage usage, String name) {
        var candidates = new ArrayList<>(packages);
        var classes = new HashMap<String, Class<?>>();
        var failed = false;
        for (var pckg : packages) {
            try {
                classes.put(pckg, classLoader.loadClass(classNameIn(pckg, name)));
            } catch (ClassNotFoundException ignored) {
                candidates.remove(pckg);
            } catch (NoClassDefFoundError e) {
                // The search of the type skips a class of another name, and fails on a class it cannot complete
                failed |= e.getCause() instanceof ClassNotFoundException;
            } catch (Exception | LinkageError e) {
                failed = true;
            }
        }
        usage.lookUp(name, classes, failed);
        return candidates;
    }

    /** The Java name of the class of the short name in the package. */
    private static String classNameIn(String pckg, String name) {
        return pckg + PACKAGE_SEPARATOR + name;
    }

    private Imported loadImported(String name, Collection<String> candidates) {
        var importedClass = imported.get(name);
        if (importedClass != null) {
            var type = loadClass(importedClass.getName());
            return type == null ? Imported.NONE : new Imported(type, new ImportTarget.Type(importedClass));
        }
        for (var pckg : candidates) {
            var type = loadClass(classNameIn(pckg, name));
            if (type != null) {
                return new Imported(type, new ImportTarget.Package(pckg));
            }
        }
        return Imported.NONE;
    }

    /**
     * A type found by its short name, with the import that gives it.
     *
     * @param from the import, or {@code null} when no import gives the type
     */
    private record Imported(IOpenClass type, @Nullable ImportTarget from) {
        static final Imported NONE = new Imported(NullOpenClass.the, null);
    }

    /**
     * Loads the classes the members of a project class name, and those of the project classes among them, each class
     * once. A class absent from the classpath of the project fails the load with {@link NoClassDefFoundError} when the
     * type is resolved, rather than when a rule first reads a member of the class.
     *
     * <p>Classes of the JDK and of OpenL itself are complete: their members are not walked. A class the module
     * generates itself may be absent yet: a project class naming it is taken as it is.
     */
    private void checkTypesPresent(Class<?> type) {
        var checked = new HashSet<Class<?>>();
        var deferred = new HashSet<Class<?>>();
        var pending = new ArrayDeque<Class<?>>();
        pending.push(type);
        while (!pending.isEmpty()) {
            var next = pending.pop();
            if (isProjectClass(next) && !complete.contains(next) && checked.add(next)) {
                var named = presentTypesOf(next);
                if (named == null) {
                    deferred.add(next);
                } else {
                    named.forEach(other -> pending.push(componentOf(other)));
                }
            }
        }
        // a walk that met a class naming a class the module has not generated yet marks nothing complete: the classes
        // reaching it are checked again on the next walk
        if (deferred.isEmpty()) {
            complete.addAll(checked);
        }
    }

    /**
     * The classes a project class names, or {@code null} when one of them is a class the module generates itself and
     * has not generated yet, so the others cannot be read.
     *
     * @throws NoClassDefFoundError when a class it names is absent
     */
    private @Nullable List<Class<?>> presentTypesOf(Class<?> type) {
        try {
            return namedTypes(type);
        } catch (NoClassDefFoundError e) {
            if (generated.test(absentName(e))) {
                return null;
            }
            throw e;
        }
    }

    /** The classes the members, the superclass and the interfaces of the given class name. */
    private static List<Class<?>> namedTypes(Class<?> type) {
        var named = new ArrayList<Class<?>>();
        for (var field : type.getDeclaredFields()) {
            named.add(field.getType());
        }
        for (var method : type.getDeclaredMethods()) {
            named.add(method.getReturnType());
            named.addAll(Arrays.asList(method.getParameterTypes()));
        }
        for (var constructor : type.getDeclaredConstructors()) {
            named.addAll(Arrays.asList(constructor.getParameterTypes()));
        }
        var superclass = type.getSuperclass();
        if (superclass != null) {
            named.add(superclass);
        }
        named.addAll(Arrays.asList(type.getInterfaces()));
        return named;
    }

    /** The name of the class whose absence the error reports. */
    private static String absentName(NoClassDefFoundError e) {
        var message = e.getCause() instanceof ClassNotFoundException cause ? cause.getMessage() : e.getMessage();
        return String.valueOf(message).replace('/', '.');
    }

    private static Class<?> componentOf(Class<?> type) {
        var component = type;
        while (component.isArray()) {
            component = component.getComponentType();
        }
        return component;
    }

    /** A class of the classpath of a project: neither of the JDK nor of OpenL. */
    private static boolean isProjectClass(Class<?> type) {
        return !ClassUtils.isOfJdk(type) && type.getClassLoader() != TypeResolver.class.getClassLoader();
    }

    // Acknowledged debt (DEV/AGENTS.md): blocking system classes is a security feature that needs a design.
    @SuppressWarnings("java:S1135")
    private @Nullable IOpenClass loadClass(String fullName) {
        // TODO add security ability to block access to system classes.
        try {
            var c = classLoader.loadClass(fullName);
            checkTypesPresent(c);
            return JavaOpenClass.getOpenClass(c);
        } catch (ClassNotFoundException ignored) {
            // Type is not found in the package. Search in another.
        } catch (NoClassDefFoundError e) {
            if (e.getCause() instanceof ClassNotFoundException) {
                // Type is found but cannot be loaded because of absent dependent class.
                var noClassMessage = e.getCause().getMessage();
                var message = "Cannot load type '%s' because of absent type '%s'."
                        .formatted(fullName, noClassMessage);
                throw RuntimeExceptionWrapper.wrap(message, e);
            }
            // NoClassDefFoundError can also be thrown in these cases:
            // 1. Class was compiled in one package but it was moved manually to another package in file system
            // without changing package in class binary
            // 2. Class was compiled with one name but was manually renamed in file system to another name
            // 3. If File System is case insensitive and we are trying to find the class org.work.address but
            // exists
            // the class org.work.Address
            // In all these cases NoClassDefFoundError will be thrown instead of ClassNotFoundException and
            // message
            // will be like:
            // java.lang.NoClassDefFoundError: org/work/address (wrong name: org/work/Address)
            // We just skip such classes and continue searching them in another packages.
        } catch (UnsupportedClassVersionError e) {
            // Type is found but it's compiled using newer version of JDK
            var message = "Cannot load the class '%s' that was compiled using newer version of JDK than current JRE (%s)".formatted(
                    fullName,
                    System.getProperty("java.version"));
            throw RuntimeExceptionWrapper.wrap(message, e);
        } catch (Exception | LinkageError e) {
            throw RuntimeExceptionWrapper.wrap("Cannot load type: " + fullName, e);
        }
        return null;
    }
}
