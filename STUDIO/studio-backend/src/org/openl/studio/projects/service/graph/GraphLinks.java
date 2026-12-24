package org.openl.studio.projects.service.graph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The links between the nodes of a dependency graph, read in both directions.
 *
 * <p>A node is known by its id. A dependency on an id that is no node of the graph is not a link.
 *
 * @author Vladyslav Pikus
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class GraphLinks {

    private final Map<String, Set<String>> dependencies;
    private final Map<String, Set<String>> dependents;

    /**
     * Links the nodes of a graph.
     *
     * @param nodes          the nodes by id
     * @param dependenciesOf reads the ids a node depends on
     */
    public static <T> GraphLinks of(Map<String, T> nodes,
                                    Function<? super T, ? extends Collection<String>> dependenciesOf) {
        var forward = new LinkedHashMap<String, Set<String>>();
        var backward = new LinkedHashMap<String, Set<String>>();
        nodes.keySet().forEach(id -> backward.put(id, new LinkedHashSet<>()));
        nodes.forEach((id, node) -> {
            var known = dependenciesOf.apply(node)
                    .stream()
                    .filter(nodes::containsKey)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            forward.put(id, known);
            known.forEach(target -> backward.get(target).add(id));
        });
        return new GraphLinks(forward, backward);
    }

    /** The nodes a node depends on, those of the given ones only, in the order of their ids. */
    public Set<String> dependenciesOf(String id, Set<String> included) {
        return retain(dependencies.getOrDefault(id, Set.of()), included);
    }

    /** The nodes that depend on a node, those of the given ones only, in the order of their ids. */
    public Set<String> dependentsOf(String id, Set<String> included) {
        return retain(dependents.getOrDefault(id, Set.of()), included);
    }

    private static Set<String> retain(Set<String> ids, Set<String> included) {
        return ids.stream()
                .filter(included::contains)
                .sorted()
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * Finds the root and the nodes reachable from it.
     *
     * <p>In both directions these are the nodes the root depends on and the nodes that depend on the root, never the
     * other dependents of a node the root depends on.
     *
     * @param root      id of the node to start from
     * @param direction which links to follow
     * @param maxDepth  how many links away from the root to go, or {@code null} for no limit
     * @return the ids found, the root first; empty when the root is no node of the graph
     */
    public Set<String> reachable(String root, GraphDirection direction, @Nullable Integer maxDepth) {
        var reached = new LinkedHashSet<String>();
        if (direction.includesDependencies()) {
            reached.addAll(reachable(dependencies, root, maxDepth));
        }
        if (direction.includesDependents()) {
            reached.addAll(reachable(dependents, root, maxDepth));
        }
        return reached;
    }

    private static Set<String> reachable(Map<String, Set<String>> links, String root, @Nullable Integer maxDepth) {
        var visited = new LinkedHashSet<String>();
        if (!links.containsKey(root)) {
            return visited;
        }
        visited.add(root);
        var frontier = new ArrayDeque<String>();
        frontier.add(root);
        for (var depth = 0; !frontier.isEmpty() && (maxDepth == null || depth < maxDepth); depth++) {
            expandFrontier(links, frontier, visited);
        }
        return visited;
    }

    /**
     * Finds the nodes that depend on each other in a circle. A node that depends on itself is a circle too.
     *
     * @param included the nodes asked about
     * @return a group of ids for each circle that has a node asked about, the nodes outside the asked ones included
     */
    public List<Set<String>> cyclesThrough(Set<String> included) {
        var cycles = new ArrayList<Set<String>>();
        var grouped = new HashSet<String>();
        for (var id : dependencies.keySet()) {
            if (included.contains(id) && !grouped.contains(id)) {
                var cycle = new TreeSet<>(reachable(dependencies, id, null));
                cycle.retainAll(reachable(dependents, id, null));
                if (cycle.size() > 1 || dependencies.get(id).contains(id)) {
                    cycles.add(cycle);
                    grouped.addAll(cycle);
                }
            }
        }
        return List.copyOf(cycles);
    }

    private static void expandFrontier(Map<String, Set<String>> links, Deque<String> frontier, Set<String> visited) {
        for (var size = frontier.size(); size > 0; size--) {
            links.get(frontier.remove())
                    .stream()
                    .filter(visited::add)
                    .forEach(frontier::add);
        }
    }
}
