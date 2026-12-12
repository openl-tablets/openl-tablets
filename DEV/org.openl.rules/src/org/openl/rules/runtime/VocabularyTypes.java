package org.openl.rules.runtime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.lang.xls.types.DatatypeOpenClass;
import org.openl.types.IOpenClass;
import org.openl.types.impl.DomainOpenClass;

/**
 * Tells which types of a module can hold a value of a vocabulary, so the values of the other types are not looked
 * into when the arguments of a rule are checked.
 *
 * <p>A datatype can hold one when a vocabulary is the type of one of its fields, of a field of a datatype it
 * extends or is extended by, or of a datatype reached through such fields. Arrays count as their elements. The
 * datatypes that extend a type are those the module knows, its dependencies included, and those of the module that
 * declares the type.
 *
 * <p>The answer for a type is found once and kept: the types of a compiled module do not change.
 *
 * @author Yury Molchan
 */
@RequiredArgsConstructor
public final class VocabularyTypes {

    private final XlsModuleOpenClass module;
    private final Map<IOpenClass, Boolean> holders = new ConcurrentHashMap<>();
    /** The datatypes of the module by each type they extend, directly or not. */
    private final AtomicReference<@Nullable Map<IOpenClass, List<DatatypeOpenClass>>> extending = new AtomicReference<>();

    /** The type of the elements of an array of any depth, or the type itself. */
    static IOpenClass elementOf(IOpenClass type) {
        var elementType = type;
        while (elementType.isArray()) {
            elementType = elementType.getComponentClass();
        }
        return elementType;
    }

    /** Whether a value of the type, or an element of such an array, can hold a value of a vocabulary. */
    public boolean mayHold(IOpenClass type) {
        var elementType = elementOf(type);
        if (elementType instanceof DomainOpenClass) {
            return true;
        }
        if (!(elementType instanceof DatatypeOpenClass datatype)) {
            return false;
        }
        return holders.computeIfAbsent(datatype, key -> reachesVocabulary(datatype));
    }

    private boolean reachesVocabulary(DatatypeOpenClass root) {
        var seen = new HashSet<IOpenClass>();
        var left = new ArrayDeque<DatatypeOpenClass>();
        seen.add(root);
        left.add(root);
        while (!left.isEmpty()) {
            var datatype = left.poll();
            for (var extended : extending(datatype)) {
                if (seen.add(extended)) {
                    left.add(extended);
                }
            }
            for (var field : datatype.getFields()) {
                var fieldType = elementOf(field.getType());
                if (fieldType instanceof DomainOpenClass) {
                    return true;
                }
                if (fieldType instanceof DatatypeOpenClass nested && seen.add(nested)) {
                    left.add(nested);
                }
            }
        }
        return false;
    }

    /** The datatypes that extend the given one, known to this module or to the module that declares it. */
    private List<DatatypeOpenClass> extending(DatatypeOpenClass datatype) {
        var own = ownExtending(datatype);
        var declaring = datatype.getModule();
        var declared = declaring == null || declaring == module ? null : declaring.getVocabularyTypes();
        if (declared == null) {
            return own;
        }
        var all = new ArrayList<>(own);
        all.addAll(declared.ownExtending(datatype));
        return all;
    }

    private List<DatatypeOpenClass> ownExtending(DatatypeOpenClass datatype) {
        var known = extending.get();
        if (known == null) {
            known = new HashMap<>();
            for (var type : module.getTypes()) {
                if (type instanceof DatatypeOpenClass extended) {
                    collectExtended(extended, extended, known);
                }
            }
            extending.set(known);
        }
        return known.getOrDefault(datatype, List.of());
    }

    /** Registers the datatype under each datatype it extends. The Java types above them are never asked about. */
    private static void collectExtended(DatatypeOpenClass extended,
                                        IOpenClass type,
                                        Map<IOpenClass, List<DatatypeOpenClass>> known) {
        for (var parent : type.superClasses()) {
            if (parent instanceof DatatypeOpenClass) {
                known.computeIfAbsent(parent, key -> new ArrayList<>()).add(extended);
                collectExtended(extended, parent, known);
            }
        }
    }
}
