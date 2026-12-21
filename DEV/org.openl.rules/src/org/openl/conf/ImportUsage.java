package org.openl.conf;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the compilation of a module finds through its imports. The binder fills it while the module binds.
 *
 * <p>It keeps what each import of the module gives. It also keeps the imports that give a type, a method or a field
 * the module finds. The module looks for some short type names among its imports. For each of these names, it keeps
 * the class of that name in each imported package, whichever class the module takes.
 */
public final class ImportUsage {

    private final Map<String, ImportTarget> targets = new LinkedHashMap<>();
    private final Set<ImportTarget> used = ConcurrentHashMap.newKeySet();
    private final Map<String, Map<String, Class<?>>> packageClasses = new ConcurrentHashMap<>();
    private final Set<String> failing = ConcurrentHashMap.newKeySet();

    /** Keeps what an import of the module gives, as the binder reads it. */
    public void read(String written, ImportTarget target) {
        targets.put(written, target);
    }

    /** Tells that an import gives a type, a method or a field the module finds. */
    public void use(ImportTarget target) {
        used.add(target);
    }

    /**
     * Tells that the module looks for a type of this short name among its imports.
     *
     * @param classes the class of that name in each imported package that has one, by the name of the package
     * @param failed  whether an imported package has a class of that name that cannot be loaded
     */
    public void lookUp(String typeName, Map<String, Class<?>> classes, boolean failed) {
        packageClasses.put(typeName, Map.copyOf(classes));
        if (failed) {
            failing.add(typeName);
        }
    }

    /**
     * What each import of the module gives: the imports its Environment tables write and those it gets from the
     * modules it depends on. An import of a class that cannot be read is not among them.
     */
    public Map<String, ImportTarget> getTargets() {
        return Collections.unmodifiableMap(targets);
    }

    /** The imports that give a type, a method or a field the module finds. */
    public Set<ImportTarget> getUsed() {
        return Collections.unmodifiableSet(used);
    }

    /**
     * The short names of the types the module looks for among its imports. For each, the class of that name in each
     * imported package that has one, by the name of the package.
     */
    public Map<String, Map<String, Class<?>>> getPackageClasses() {
        return Collections.unmodifiableMap(packageClasses);
    }

    /**
     * The short type names that the module looks for, for which an imported package has a class that cannot be
     * loaded. The module finds such a name only when it tries another import first.
     */
    public Set<String> getFailing() {
        return Collections.unmodifiableSet(failing);
    }
}
