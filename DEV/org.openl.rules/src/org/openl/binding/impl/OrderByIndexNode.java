package org.openl.binding.impl;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;

import lombok.Getter;

import org.openl.binding.IBoundNode;
import org.openl.syntax.ISyntaxNode;
import org.openl.types.IOpenClass;
import org.openl.util.CollectionUtils;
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

        // Elements with equal keys keep the order they come in.
        var map = new TreeMap<T, List<Object>>(
                Comparator.<T>nullsLast(isDecreasing ? Comparator.reverseOrder() : Comparator.naturalOrder()));

        variables.forEach(targetNode.getType().getAggregateInfo().getIterator(target),
                env,
                (element, value) -> map.computeIfAbsent((T) orderBy.evaluate(env), key -> new ArrayList<>())
                        .add(sourceIsArray ? element : value));

        var objects = map.values().stream().flatMap(List::stream).toList();
        return CollectionUtils.toArray(objects, componentClass);
    }
}
