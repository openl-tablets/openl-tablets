package org.openl.studio.common.projection;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonStreamContext;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.PropertyWriter;
import com.fasterxml.jackson.databind.ser.impl.SimpleBeanPropertyFilter;
import lombok.RequiredArgsConstructor;

/**
 * Applies a hierarchical {@code ?fields=} selection to every projectable bean in a response.
 *
 * <p>For each property, the filter looks up the matching node by its path relative to the projection
 * root. A node with explicit children keeps only those children; a leaf node, or a field selected whole, keeps
 * the whole value at every depth beneath it.
 * Nested objects and arrays are projected the same way -- their own beans resolve to the
 * corresponding sub-nodes.
 *
 * <p>The projection root is the first projectable bean seen during serialization. The same logic
 * works for a single object, a collection element, or an element inside a pagination wrapper -- the
 * wrapper itself is not projectable and keeps all of its fields.
 *
 * <p>One instance per response; serialization is single-threaded, so no synchronization is needed.
 *
 * @author Vladyslav Pikus
 */
@RequiredArgsConstructor
public class FieldProjectionPropertyFilter extends SimpleBeanPropertyFilter {

    private final FieldNode root;
    private String[] anchor;

    @Override
    public void serializeAsField(Object pojo, JsonGenerator gen, SerializerProvider provider,
                                 PropertyWriter writer) throws Exception {
        if (includes(gen, writer)) {
            writer.serializeAsField(pojo, gen, provider);
        } else if (!gen.canOmitFields()) {
            writer.serializeAsOmittedField(pojo, gen, provider);
        }
    }

    private boolean includes(JsonGenerator gen, PropertyWriter writer) {
        // An unwrapped object writes its fields among those of the bean that holds it: each of them is selected by
        // its own name, so the property that holds them is no field to select.
        if (writer instanceof BeanPropertyWriter property && property.isUnwrapping()) {
            return true;
        }
        var node = resolveNode(gen);
        // No node here, explicit whole selection, or empty group -> the whole object is kept.
        return node == null || node.isWhole() || node.isEmpty() || node.contains(writer.getName());
    }

    /**
     * The selection node that governs the bean currently being serialized, or {@code null} when
     * nothing constrains it.
     */
    private FieldNode resolveNode(JsonGenerator gen) {
        var path = absolutePath(gen);
        if (anchor == null) {
            // First projectable bean = projection root; remember where it sits in the JSON tree.
            anchor = path.toArray(new String[0]);
        }
        // Beans that sit outside the anchor subtree are not bound by this selection (the user
        // requested fields relative to the projection root, not to incidental projectable beans
        // elsewhere in the graph). Returning null tells the caller to keep the whole value.
        if (!startsWithAnchor(path)) {
            return null;
        }
        var node = root;
        for (var i = anchor.length; i < path.size(); i++) {
            // A field selected whole keeps everything beneath it, whatever sub-selection it also has.
            if (node == null || node.isEmpty() || node.isWhole()) {
                return node;
            }
            node = node.child(path.get(i));
        }
        return node;
    }

    private boolean startsWithAnchor(List<String> path) {
        if (path.size() < anchor.length) {
            return false;
        }
        for (var i = 0; i < anchor.length; i++) {
            if (!anchor[i].equals(path.get(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Path from the JSON root to the parent of the current bean, listed root-to-leaf.
     *
     * <p>Collection elements do not contribute path segments, so all elements of a collection share
     * their container's path.
     */
    private static List<String> absolutePath(JsonGenerator gen) {
        return Stream.iterate(
                        gen.getOutputContext().getParent(),
                        ctx -> ctx != null && !ctx.inRoot(),
                        JsonStreamContext::getParent)
                .map(JsonStreamContext::getCurrentName)
                .filter(Objects::nonNull)
                .toList()
                .reversed();
    }
}
