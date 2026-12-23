package org.openl.rules.validation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.conf.ImportTarget;
import org.openl.conf.ImportUsage;
import org.openl.conf.LibrariesRegistry;
import org.openl.conf.TypeResolver;
import org.openl.message.OpenLLintMessage;
import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.syntax.impl.IdentifierNode;

/**
 * Finds the imports of the Environment tables of a project that the project can do without.
 *
 * <p>Each import gets one message at most, the first that applies:
 * <ul>
 *     <li>The import names a package that does not exist, and no class of that name exists either.</li>
 *     <li>The module writes an import that gives the same as an import it writes before, such as {@code java.time}
 *     and {@code java.time.*}.</li>
 *     <li>The module gets the same import from a module of the project it depends on.</li>
 *     <li>OpenL gives the class, or the static methods of the class, to every module, such as
 *     {@code java.util.List}.</li>
 *     <li>No table of the project finds a type, a method or a field through the import.</li>
 *     <li>The import names a class, and an import of the package of the class gives the class too.</li>
 * </ul>
 *
 * <p>A module gets the imports of the modules it depends on. Thus an import counts as used when the module that writes
 * it uses it, or when a module that depends on that module uses it. The check looks at the modules of the project
 * together. It does not see a project that depends on this one, so an import that only such a project uses gets a
 * message too.
 *
 * <p>A message tells what can be removed with no compilation error. An import is told about only when each module that
 * gets it still finds the same class for each short type name it looks for. A package does not give a class declared
 * inside another class. An Environment table that several modules include is told about only when each of these
 * modules can do without the import.
 *
 * <p>The binder looks for a short name in the imported packages in an order that changes with any import of the
 * module. Two packages can give different classes of a name the module looks for. Then the module finds the class by
 * that order, and the removal of any import it gets can change it. An imported package can also have a class of the
 * name that cannot be loaded. Then the module finds the name only when it tries another import first. In such a
 * module, only an import that repeats the text of an import above it in the same module gets a message. While a table
 * of the checked modules has a compilation error, what that table uses is not known. Then only a repeated import and
 * an import of no class and no package get a message. An import of a class that cannot be loaded, such as a Groovy
 * class that does not compile, gets no message, as the compilation tells its error. A compilation in the execution
 * mode keeps no record of the imports, so nothing is told after it.
 *
 * <p>Every finding is a message of the linter, {@link OpenLLintMessage}, on the cell of the import. An import that no
 * table uses gets an information message: a project that depends on this one can use it. Every other finding is a
 * warning, as the project surely does not need the import.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ImportUsageCheck implements LintCheck {

    private static final ImportUsageCheck INSTANCE = new ImportUsageCheck();

    static ImportUsageCheck getInstance() {
        return INSTANCE;
    }

    @Override
    public List<OpenLMessage> check(LintScope scope) {
        if (scope.modules().stream().allMatch(module -> importNodesOf(module).isEmpty())) {
            return List.of();
        }
        var context = new Context(scope);
        var cells = new LinkedHashMap<String, List<Finding>>();
        for (var module : scope.modules()) {
            var usage = module.getImportUsage();
            var written = importNodesOf(module);
            var findings = usage == null || written.isEmpty()
                    ? List.<Finding>of()
                    : new ModuleImports(context, module, usage).findings(written);
            findings.forEach(finding -> cells.computeIfAbsent(finding.cell().getModule().getUri(),
                    cell -> new ArrayList<>()).add(finding));
        }
        return cells.values()
                .stream()
                .map(ImportUsageCheck::agreed)
                .flatMap(Optional::stream)
                .map(ImportUsageCheck::messageOf)
                .toList();
    }

    private static OpenLMessage messageOf(Finding finding) {
        var told = Objects.requireNonNull(finding.told());
        return new OpenLLintMessage(told.summary(),
                told.severity(),
                finding.cell(),
                ValidationUtils.sourceOf(finding.module()));
    }

    /**
     * The finding about a cell that several modules can read, such as a cell of an Environment table they include.
     * There is a finding only when each of these modules can do without the import. The least sure finding of these
     * modules is told.
     */
    private static Optional<Finding> agreed(List<Finding> findings) {
        if (findings.stream().anyMatch(finding -> finding.told() == null)) {
            return Optional.empty();
        }
        return findings.stream()
                .min(Comparator.comparing(finding -> Objects.requireNonNull(finding.told()).severity()));
    }

    /**
     * What a module tells about one cell of an import that it writes.
     *
     * @param told the message, or {@code null} when the module needs the import
     */
    private record Finding(XlsModuleOpenClass module, IdentifierNode cell, @Nullable Told told) {
    }

    /**
     * The text of a message and how sure the check is that the import can go. A warning tells about an import that
     * the project surely does not need. An information message tells about an import that no table of the project
     * uses, but that a project depending on this one can use.
     */
    private record Told(String summary, Severity severity) {

        static Told warning(String summary) {
            return new Told(summary, Severity.WARN);
        }

        static Told information(String summary) {
            return new Told(summary, Severity.INFO);
        }
    }

    /** What the check knows about all compiled modules. */
    private static final class Context {

        /** The modules of the project. */
        private final Set<XlsModuleOpenClass> modules;
        private final boolean usageKnown;
        /** The Java packages the class loaders of the modules see. */
        private final JavaPackages packages = new JavaPackages();
        /** Each compiled module, with the modules it depends on, directly or through others. */
        private final Map<XlsModuleOpenClass, List<XlsModuleOpenClass>> reached = new IdentityHashMap<>();
        /** Each compiled module, with the modules that get its imports: the module and those that depend on it. */
        private final Map<XlsModuleOpenClass, List<XlsModuleOpenClass>> getters = new IdentityHashMap<>();
        /** The imports each module writes, with what each gives. */
        private final Map<XlsModuleOpenClass, List<Written>> written = new IdentityHashMap<>();
        /** Whether a module finds a class by the order of its imported packages. */
        private final Map<XlsModuleOpenClass, Boolean> byOrder = new IdentityHashMap<>();

        Context(LintScope scope) {
            this.modules = Set.copyOf(scope.modules());
            this.usageKnown = scope.errors().isEmpty();
            for (var module : scope.compiled()) {
                var dependencies = ValidationUtils.modulesOf(module, ValidationUtils::isModule);
                reached.put(module, dependencies);
                dependencies.forEach(dependency -> getters.computeIfAbsent(dependency, key -> new ArrayList<>())
                        .add(module));
            }
        }

        /** The module and the compiled modules that depend on it, which get its imports too. */
        List<XlsModuleOpenClass> gettersOf(XlsModuleOpenClass module) {
            return Objects.requireNonNull(getters.get(module));
        }

        /** The modules of the project the module depends on, directly or through others. */
        List<XlsModuleOpenClass> dependenciesOf(XlsModuleOpenClass module) {
            return Objects.requireNonNull(reached.get(module))
                    .stream()
                    .filter(other -> other != module && modules.contains(other))
                    .toList();
        }

        /** The imports the Environment tables of a module write, with what each gives, as the binder read them. */
        List<Written> writtenBy(XlsModuleOpenClass module) {
            return written.computeIfAbsent(module, ImportUsageCheck::readWritten);
        }

        /**
         * Whether two imported packages of the module give different classes of a short type name that the module
         * looks for. The module has no class import of that name. Then the module finds the class of the package the
         * binder tries first. A module that keeps no record counts as one.
         */
        boolean findsByOrder(XlsModuleOpenClass module) {
            return byOrder.computeIfAbsent(module, ImportUsageCheck::readsByOrder);
        }
    }

    /** The imports of the Environment tables of one module, with what the module gets from its dependencies. */
    private static final class ModuleImports {

        private final XlsModuleOpenClass module;
        private final ImportUsage usage;
        private final JavaPackages packages;
        /** The module and the modules that get its imports. */
        private final List<XlsModuleOpenClass> getters;
        /** Whether a module that gets the imports finds a class by the order of its imports. */
        private final boolean byOrder;
        /**
         * Whether the import of a class or of a package can be removed at all. What the tables use must be known.
         * Also, no module that gets the imports may find a class by the order of its imports.
         */
        private final boolean safe;
        /** What the imports of the modules the module depends on give, with the module that writes each. */
        private final Map<ImportTarget, Written> inherited = new HashMap<>();
        /** What each import the module writes gives, with the first import that gives it. */
        private final Map<ImportTarget, String> declared = new HashMap<>();
        /** What the imports checked so far give. */
        private final Map<ImportTarget, String> seen = new HashMap<>();
        /** The imports that the module and the modules that get its imports use, once read. */
        private @Nullable Set<ImportTarget> used;

        ModuleImports(Context context, XlsModuleOpenClass module, ImportUsage usage) {
            this.module = module;
            this.usage = usage;
            this.packages = context.packages;
            this.getters = context.gettersOf(module);
            this.byOrder = getters.stream().anyMatch(context::findsByOrder);
            this.safe = context.usageKnown && !byOrder;
            for (var dependency : context.dependenciesOf(module)) {
                context.writtenBy(dependency).forEach(written -> inherited.putIfAbsent(written.target(), written));
            }
            context.writtenBy(module).forEach(written -> declared.putIfAbsent(written.target(), written.text()));
        }

        /** What the module tells about each import it writes. The cells are read in their order. */
        List<Finding> findings(List<IdentifierNode> cells) {
            var findings = new ArrayList<Finding>();
            cells.forEach(cell -> findings.add(new Finding(module, cell, toldOf(cell))));
            return findings;
        }

        /** The message about an import, or {@code null} when the project needs the import. */
        private @Nullable Told toldOf(IdentifierNode cell) {
            var text = cell.getIdentifier();
            var target = usage.getTargets().get(text);
            if (target == null) {
                // The class of the import exists but cannot be loaded, so what the project needs is not known
                return null;
            }
            var first = seen.putIfAbsent(target, text);
            if (!byOrder && target instanceof ImportTarget.Package(var name)
                    && !usage.getUsed().contains(target)
                    && !packages.exists(module.getClassLoader(), name)) {
                // A package that does not exist gives nothing. Its removal changes the order of the other imports.
                return Told.warning("Class or package '%s' is not found.".formatted(name));
            }
            if (first != null) {
                // The module keeps the same imports when it drops a cell that repeats the text of another one
                return text.equals(first) || safe
                        ? Told.warning("Import '%s' repeats import '%s'.".formatted(text, first))
                        : null;
            }
            var other = inherited.get(target);
            if (other != null) {
                return safe
                        ? Told.warning("Import '%s' is also in module '%s', which this module depends on."
                        .formatted(text, other.module().getModuleName()))
                        : null;
            }
            if (isDefault(target)) {
                return removable(target)
                        ? Told.warning("Import '%s' is not needed: it is available by default.".formatted(text))
                        : null;
            }
            return usageFinding(text, target);
        }

        /** The message about an import that no table uses, or about a class import that a package import covers. */
        private @Nullable Told usageFinding(String text, ImportTarget target) {
            if (!removable(target)) {
                return null;
            }
            var usedImports = usedThroughGetters();
            if (!usedImports.contains(target)) {
                return Told.information("No table of the project uses import '%s'.".formatted(text));
            }
            return target instanceof ImportTarget.Type(var type) ? coveringFinding(type, usedImports) : null;
        }

        /**
         * The message about a class import that a package import, written or inherited, covers. Only a package import
         * the project uses counts: otherwise the package import is the one to remove.
         */
        private @Nullable Told coveringFinding(Class<?> type, Set<ImportTarget> usedImports) {
            var pckg = new ImportTarget.Package(type.getPackageName());
            var written = declared.get(pckg);
            if (!usedImports.contains(pckg) || written == null && !inherited.containsKey(pckg)) {
                return null;
            }
            return Told.warning("Import '%s' also gives class '%s'.".formatted(written == null ? pckg.name() : written,
                    type.getSimpleName()));
        }

        /** The imports that the module and the modules that get its imports use. */
        private Set<ImportTarget> usedThroughGetters() {
            if (used == null) {
                used = new HashSet<>();
                getters.forEach(getter -> used.addAll(Objects.requireNonNull(getter.getImportUsage()).getUsed()));
            }
            return used;
        }

        /**
         * Whether each module that gets the import still finds the same class for each short type name without the
         * import.
         *
         * <p>The binder looks for a short name in the imported packages in an order that changes with any import of the
         * module. Thus no import is removable from a module that gets two packages with different classes of a short
         * name it looks for. Otherwise the static methods of a class never change the class a name gives.
         */
        private boolean removable(ImportTarget target) {
            return safe && switch (target) {
                case ImportTarget.Library ignored -> true;
                case ImportTarget.Type(var type) -> getters.stream().allMatch(getter -> keepsClass(getter, type));
                case ImportTarget.Package(var name) -> getters.stream().allMatch(getter -> keepsClasses(getter, name));
            };
        }

        /**
         * Whether the module finds the class by its short name with no import of the class. OpenL or an imported
         * package must give the class. No other import may give another class of that name. A package does not give a
         * class declared inside another class.
         */
        private static boolean keepsClass(XlsModuleOpenClass getter, Class<?> type) {
            var usage = Objects.requireNonNull(getter.getImportUsage());
            var name = type.getSimpleName();
            var packageClasses = usage.getPackageClasses().get(name);
            return !usage.getFailing().contains(name) && (packageClasses == null
                    || classesNamed(usage, name, packageClasses).allMatch(type::equals)
                    && (TypeResolver.defaultType(name) == type || packageClasses.containsValue(type)));
        }

        /**
         * Whether the module still finds the same classes by their short names when the package comes later among
         * its imports. For each name that the package has a class of, no other import may give another class of that
         * name.
         */
        private static boolean keepsClasses(XlsModuleOpenClass getter, String pckg) {
            var usage = Objects.requireNonNull(getter.getImportUsage());
            return usage.getPackageClasses()
                    .entrySet()
                    .stream()
                    .filter(entry -> entry.getValue().containsKey(pckg))
                    .filter(entry -> classImportsNamed(usage, entry.getKey()).findAny().isEmpty())
                    .allMatch(entry -> {
                        var type = entry.getValue().get(pckg);
                        return classesNamed(usage, entry.getKey(), entry.getValue()).allMatch(type::equals);
                    });
        }

        /** Whether OpenL gives what the import gives to every module, with no import. */
        private static boolean isDefault(ImportTarget target) {
            return switch (target) {
                case ImportTarget.Type(var type) -> TypeResolver.isDefault(type);
                case ImportTarget.Library(var library) -> LibrariesRegistry.isDefault(library);
                case ImportTarget.Package ignored -> false;
            };
        }
    }

    /**
     * Whether the module finds the class of a short type name it looks for by the order of its imports. A module that
     * keeps no record counts as one.
     */
    private static boolean readsByOrder(XlsModuleOpenClass module) {
        var usage = module.getImportUsage();
        return usage == null || usage.getPackageClasses()
                .entrySet()
                .stream()
                .anyMatch(entry -> findsNameByOrder(usage, entry.getKey(), entry.getValue()));
    }

    /**
     * Whether the module finds the class of a short type name by the order of its imports. Two class imports can give
     * different classes of the name. With no class import of it, two imported packages can give different classes of
     * the name. Also, an imported package can have a class of the name that cannot be loaded.
     */
    private static boolean findsNameByOrder(ImportUsage usage, String name, Map<String, Class<?>> packageClasses) {
        var imported = classImportsNamed(usage, name)
                .distinct()
                .count();
        return imported > 1 || imported == 0
                && (usage.getFailing().contains(name) || new HashSet<>(packageClasses.values()).size() > 1);
    }

    /** The classes of a short name that OpenL, the class imports and the imported packages of a module give. */
    private static Stream<Class<?>> classesNamed(ImportUsage usage, String name, Map<String, Class<?>> packageClasses) {
        Stream<Class<?>> imported = Stream.concat(classImportsNamed(usage, name), packageClasses.values().stream());
        return Stream.concat(Stream.ofNullable(TypeResolver.defaultType(name)), imported);
    }

    /** The classes of a short name that the class imports of the module give. */
    private static Stream<Class<?>> classImportsNamed(ImportUsage usage, String name) {
        return usage.getTargets()
                .values()
                .stream()
                .flatMap(target -> target instanceof ImportTarget.Type(var type) && name.equals(type.getSimpleName())
                        ? Stream.of(type)
                        : Stream.empty());
    }

    /**
     * An import a module writes, with what it gives.
     *
     * @param text the import as the Environment table has it
     */
    private record Written(XlsModuleOpenClass module, String text, ImportTarget target) {
    }

    /** The imports the Environment tables of a module write, with what each gives, as the binder read them. */
    private static List<Written> readWritten(XlsModuleOpenClass module) {
        var usage = module.getImportUsage();
        if (usage == null) {
            return List.of();
        }
        var written = new ArrayList<Written>();
        for (var cell : importNodesOf(module)) {
            var target = usage.getTargets().get(cell.getIdentifier());
            if (target != null) {
                written.add(new Written(module, cell.getIdentifier(), target));
            }
        }
        return written;
    }

    private static List<IdentifierNode> importNodesOf(XlsModuleOpenClass module) {
        var info = module.getXlsMetaInfo();
        return info == null ? List.of() : info.getXlsModuleNode().getImportNodes();
    }
}
