package org.openl.rules.repository;

import java.util.function.UnaryOperator;

import org.openl.rules.repository.api.Repository;

/**
 * Creates the repositories of one repository type.
 *
 * <p>A factory is declared on the class path as a service and is created once. It is then asked from
 * any thread and for any number of repositories, so an implementation keeps no state of its own.
 */
public interface RepositoryFactory {

    /**
     * Tells whether the factory creates the repositories of the type with the given id.
     */
    default boolean accept(String factoryID) {
        return factoryID.equals(getRefID());
    }

    String getRefID();

    Repository create(UnaryOperator<String> settings);
}
