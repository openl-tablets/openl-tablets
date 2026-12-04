package org.openl.dependency;

import java.util.Objects;

import lombok.Getter;

import org.openl.CompiledOpenClass;

/**
 * Simple bean that handles compiled dependency.
 */
@Getter
public class CompiledDependency {

    private final ResolvedDependency dependency;
    private final CompiledOpenClass compiledOpenClass;
    private final DependencyType dependencyType;

    public CompiledDependency(ResolvedDependency dependency,
                              CompiledOpenClass compiledOpenClass,
                              DependencyType dependencyType) {
        this.dependency = Objects.requireNonNull(dependency, "dependency cannot be null");
        this.compiledOpenClass = Objects.requireNonNull(compiledOpenClass, "compiledOpenClass cannot be null");
        this.dependencyType = Objects.requireNonNull(dependencyType, "dependencyType cannot be null");
    }

    public ClassLoader getClassLoader() {
        return getCompiledOpenClass().getClassLoader();
    }
}
