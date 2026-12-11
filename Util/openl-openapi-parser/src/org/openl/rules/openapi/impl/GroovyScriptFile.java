package org.openl.rules.openapi.impl;

import java.util.Objects;

import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * A Groovy script to add to a project, known by the name of the class it declares.
 */
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@Getter
public class GroovyScriptFile {

    @EqualsAndHashCode.Include
    private final String nameWithPackage;
    private final String path;
    private final String scriptText;

    public GroovyScriptFile(String nameWithPackage, String scriptText) {
        this.nameWithPackage = Objects.requireNonNull(nameWithPackage, "Groovy Interface name is null.");
        this.path = nameWithPackage.replace('.', '/') + ".groovy";
        this.scriptText = scriptText;
    }

    @Override
    public String toString() {
        return nameWithPackage;
    }
}
