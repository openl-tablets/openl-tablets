package org.openl.binding.impl;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import org.openl.binding.IBoundNode;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IOpenClass;
import org.openl.util.ArrayElements;
import org.openl.vm.IRuntimeEnv;

class OrderByIndexNode<T extends Comparable<T>> extends ABoundNode {

    private final ElementVariables variables;
    private final boolean isDecreasing;
    private final IBoundNode orderBy;
    private final IBoundNode targetNode;
    private final boolean sourceIsArray;
    private final Class<?> componentClass;
    @Getter
    private final IOpenClass type;

    OrderByIndexNode(ISyntaxNode syntaxNode,
                     IBoundNode targetNode,
                     IBoundNode orderBy,
                     ElementVariables variables,
                     boolean isDecreasing) {
        super(syntaxNode, variables.children(targetNode, orderBy));
        this.variables = variables;
        this.isDecreasing = isDecreasing;
        this.orderBy = orderBy;
        this.targetNode = targetNode;
        this.sourceIsArray = targetNode.getType().isArray();

        if (sourceIsArray) {
            this.componentClass = targetNode.getType().getComponentClass().getInstanceClass();
            this.type = targetNode.getType();
        } else {
            // Collection
            var componentType = variables.element().getType();
            this.componentClass = componentType.getInstanceClass();
            this.type = componentType.getAggregateInfo().getIndexedAggregateType(componentType);
        }
    }

    @Override
    protected Object evaluateRuntime(IRuntimeEnv env) {
        var target = targetNode.evaluate(env);
        if (target == null) {
            return null;
        }

        var keyed = new ArrayList<Keyed<T>>();
        variables.forEach(targetNode.getType().getAggregateInfo().getIterator(target),
                env,
                (element, value) -> keyed.add(new Keyed<>((T) orderBy.evaluate(env), sourceIsArray ? element : value)));

        // The sort is stable: elements with equal keys keep the order they come in.
        Keyed<T>[] sorted = keyed.toArray(Keyed[]::new);
        Arrays.sort(sorted, isDecreasing ? Keyed::compareDecreasing : Keyed::compareIncreasing);
        var result = Array.newInstance(componentClass, sorted.length);
        for (var i = 0; i < sorted.length; i++) {
            ArrayElements.set(result, i, sorted[i].element);
        }
        return result;
    }

    /** An element and the key it is ordered by. A missing key goes last in either order. */
    private record Keyed<K extends Comparable<K>>(@Nullable K key, Object element) {

        static <K extends Comparable<K>> int compareIncreasing(Keyed<K> a, Keyed<K> b) {
            return a.key == null || b.key == null ? compareMissing(a, b) : a.key.compareTo(b.key);
        }

        static <K extends Comparable<K>> int compareDecreasing(Keyed<K> a, Keyed<K> b) {
            return a.key == null || b.key == null ? compareMissing(a, b) : b.key.compareTo(a.key);
        }

        private static int compareMissing(Keyed<?> a, Keyed<?> b) {
            return Boolean.compare(a.key == null, b.key == null);
        }
    }
}
