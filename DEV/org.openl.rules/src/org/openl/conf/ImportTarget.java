package org.openl.conf;

/**
 * What an import of an Environment table gives to a module. It gives the types of a package, one class, or the static
 * methods and fields of a class.
 *
 * <p>An import is first read as the name of a class. An import that ends with {@code .*} and names a class gives the
 * static methods and fields of that class. Any other import that names a class gives that class. An import that names
 * no class gives the types of a package, with or without the {@code .*} at the end.
 */
public sealed interface ImportTarget {

    /** The end of an import that gives all types of a package, or all static methods and fields of a class. */
    String ALL_SUFFIX = ".*";

    /** The types of a package, found by their short names. */
    record Package(String name) implements ImportTarget {
    }

    /** One class, found by its short name. */
    record Type(Class<?> type) implements ImportTarget {
    }

    /** The static methods and fields of a class, called without the name of the class. */
    record Library(Class<?> library) implements ImportTarget {
    }

    /** The name of the package or of the class of an import, without the {@code .*} at the end. */
    static String nameOf(String written) {
        return written.endsWith(ALL_SUFFIX) ? written.substring(0, written.length() - ALL_SUFFIX.length()) : written;
    }

    /**
     * Reads an import as the class loader of a module sees it.
     *
     * @param written the import as the Environment table has it
     * @param loader  the class loader of the module
     * @throws LinkageError     when the class loader finds the class of the import but cannot load it
     * @throws RuntimeException when the class loader finds the class of the import but cannot read it, such as a Groovy
     *                          class that does not compile
     */
    static ImportTarget of(String written, ClassLoader loader) {
        var name = nameOf(written);
        try {
            var type = loader.loadClass(name);
            return written.endsWith(ALL_SUFFIX) ? new Library(type) : new Type(type);
        } catch (ClassNotFoundException e) {
            return new Package(name);
        }
    }
}
