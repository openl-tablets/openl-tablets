package org.openl.studio.projects.service.graph;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

class GraphLinksTest {

    /** a → b → c → d, with b and c in a circle, e → c, and an unknown node named by a. */
    private final GraphLinks links = links();

    private static GraphLinks links() {
        var dependencies = new LinkedHashMap<String, List<String>>();
        dependencies.put("a", List.of("unknown", "b"));
        dependencies.put("b", List.of("c"));
        dependencies.put("c", List.of("d", "b"));
        dependencies.put("d", List.of());
        dependencies.put("e", List.of("c"));
        return GraphLinks.of(dependencies, Function.identity());
    }

    @Test
    void linksOnlyTheNodesAskedFor() {
        assertEquals(Set.of("b"), links.dependenciesOf("a", Set.of("a", "b", "unknown")));
        assertEquals(List.of("b", "d"), List.copyOf(links.dependenciesOf("c", Set.of("b", "d"))));
        assertEquals(Set.of("e"), links.dependentsOf("c", Set.of("e")));
        assertTrue(links.dependenciesOf("unknown", Set.of("a")).isEmpty());
    }

    @Test
    void reachesNodesInTheDirectionAndDepthAskedFor() {
        assertEquals(Set.of("a", "b", "c", "d"), links.reachable("a", GraphDirection.DEPENDENCIES, null));
        assertEquals(Set.of("a", "b"), links.reachable("a", GraphDirection.DEPENDENCIES, 1));
        assertEquals(Set.of("d", "c", "b", "e", "a"), links.reachable("d", GraphDirection.DEPENDENTS, null));
        assertEquals(Set.of("c", "d", "b", "e"), links.reachable("c", GraphDirection.BOTH, 1));
        assertTrue(links.reachable("unknown", GraphDirection.BOTH, null).isEmpty());
    }

    @Test
    void findsTheCirclesOfTheNodesAskedFor() {
        assertEquals(List.of(Set.of("b", "c")), links.cyclesThrough(Set.of("a", "b", "c", "d", "e")));
        assertEquals(List.of(Set.of("b", "c")), links.cyclesThrough(Set.of("b")), "a circle is told whole");
        assertTrue(links.cyclesThrough(Set.of("a", "d")).isEmpty());
    }

    @Test
    void findsANodeThatDependsOnItself() {
        var own = GraphLinks.of(Map.of("a", List.of("a", "b"), "b", List.<String>of()), Function.identity());

        assertEquals(List.of(Set.of("a")), own.cyclesThrough(Set.of("a", "b")));
    }
}
