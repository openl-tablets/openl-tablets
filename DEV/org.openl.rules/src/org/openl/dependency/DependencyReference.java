package org.openl.dependency;

import java.util.Collection;

import org.openl.syntax.impl.IdentifierNode;

/**
 * A {@code dependency} row of an Environment table and the modules the compilation found by it.
 *
 * <p>A name with wildcards can find several modules. A name without wildcards finds one module at most.
 *
 * @param node      the name as the table writes it, on its cell
 * @param modules   the modules the name finds; empty when it finds none, or when it is ambiguous
 * @param ambiguous whether a name without wildcards names several modules, so that none of them is taken
 *
 * @author Vladyslav Pikus
 */
public record DependencyReference(IdentifierNode node, Collection<ResolvedDependency> modules, boolean ambiguous) {
}
