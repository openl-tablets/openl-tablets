package org.openl.rules.validation;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import org.openl.message.OpenLMessage;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.rules.table.properties.PropertiesHelper;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.types.IMemberMetaInfo;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.util.ArrayElements;
import org.openl.validation.IOpenLValidator;
import org.openl.validation.ValidationResult;

public class DimensionalPropertyValidator implements IOpenLValidator {
    enum OverlapState {
        OVERLAP,
        INCLUDE_TO_A,
        INCLUDE_TO_B,
        NOT_OVERLAP,
        UNKNOWN
    }

    @Override
    public ValidationResult validate(IOpenClass openClass) {
        var messages = new LinkedHashSet<OpenLMessage>();
        String[] vResult = new String[3]; // 0 - INCLUDE_TO_A, 1 - INCLUDE_TO_B, 2 - OVERLAP
        var elements = new IdentityHashMap<Object, Set<Object>>();
        for (IOpenMethod method : openClass.getMethods()) {
            if (method instanceof OpenMethodDispatcher openMethodDispatcher) {
                var methods = openMethodDispatcher.getCandidates();
                var dimensions = methods.stream().map(Dimensions::of).toList();
                for (var i = 0; i < methods.size() - 1; i++) {
                    for (var j = i + 1; j < methods.size(); j++) {
                        validatePair(messages, vResult, elements, methods.get(i), dimensions.get(i), methods.get(j),
                                dimensions.get(j));
                    }
                }
            }
        }
        return ValidationUtils.withMessages(messages);
    }

    /**
     * Warns about both methods when their dimensional properties overlap.
     */
    private void validatePair(Collection<OpenLMessage> messages,
                              String[] vResult,
                              Map<Object, Set<Object>> elements,
                              IOpenMethod methodA,
                              Dimensions dimensionsA,
                              IOpenMethod methodB,
                              Dimensions dimensionsB) {
        var overlapState = OverlapState.UNKNOWN;
        for (var q = 0; q < 3; q++) {
            vResult[q] = null;
        }
        var propertiesA = dimensionsA.values();
        var propertiesB = dimensionsB.values();

        for (var entry : dimensionsA.entries()) {
            if (OverlapState.NOT_OVERLAP == overlapState) {
                break;
            }
            var propKey = entry.getKey();
            var prop = entry.getValue();
            var p = propertiesB.get(propKey);
            overlapState = loopInternal(overlapState, vResult, elements, propKey, prop, p);
        }
        for (var entry : dimensionsB.entries()) {
            if (OverlapState.NOT_OVERLAP == overlapState) {
                break;
            }
            var propKey = entry.getKey();
            if (!propertiesA.containsKey(propKey)) {
                overlapState = loopInternal(overlapState, vResult, elements, propKey, null, entry.getValue());
            }
        }

        if (overlapState == OverlapState.OVERLAP) {
            var sb = new StringBuilder();
            writeOverlapMessage(sb, vResult, dimensionsA, dimensionsB);
            addValidationWarn(messages, sb.toString(), methodA);
            addValidationWarn(messages, sb.toString(), methodB);
        }
    }

    /**
     * Writes the values of the overlapping property, or the values of both properties one of the methods includes.
     */
    private void writeOverlapMessage(StringBuilder sb,
                                     String[] vResult,
                                     Dimensions dimensionsA,
                                     Dimensions dimensionsB) {
        if (vResult[2] != null) {
            var pKey = vResult[2];
            sb.append('(');
            writeMessageForProperty(sb, pKey, dimensionsA);
            sb.append(')');
            sb.append(" and ");
            sb.append('(');
            writeMessageForProperty(sb, pKey, dimensionsB);
            sb.append(')');
        } else {
            var pKey1 = vResult[0];
            var pKey2 = vResult[1];
            sb.append('(');
            writeMessageForProperty(sb, pKey1, dimensionsA);
            sb.append(", ");
            writeMessageForProperty(sb, pKey2, dimensionsA);
            sb.append(')');
            sb.append(" and ");
            sb.append('(');
            writeMessageForProperty(sb, pKey1, dimensionsB);
            sb.append(", ");
            writeMessageForProperty(sb, pKey2, dimensionsB);
            sb.append(')');
        }
    }

    OverlapState loopInternal(OverlapState overlapState, String[] vResult, String propKey, Object prop, Object p) {
        return loopInternal(overlapState, vResult, new IdentityHashMap<>(), propKey, prop, p);
    }

    /**
     * Compares the values of one property of two methods. The elements of an array value are taken from the given
     * map, so the elements of a value compared with many others are collected once.
     */
    private OverlapState loopInternal(OverlapState overlapState,
                                      String[] vResult,
                                      Map<Object, Set<Object>> elements,
                                      String propKey,
                                      Object prop,
                                      Object p) {
        if (prop == null && p == null) { // Go to next
            return overlapState;
        }
        if (!OverlapState.OVERLAP.equals(overlapState)) {
            if (prop == null) {
                return includeToA(overlapState, vResult, propKey);
            }
            if (p == null) {
                return includeToB(overlapState, vResult, propKey);
            }
        } else {
            if (prop == null || p == null) { // Go to next
                return overlapState;
            }
        }
        if (prop.getClass().isArray()) {
            return compareArrays(overlapState, vResult, propKey, elementsOf(elements, prop, p));
        }
        if (!prop.equals(p)) {
            overlapState = OverlapState.NOT_OVERLAP; // Skip
            // other
            // properties
        }
        return overlapState;
    }

    /**
     * Compares the elements of two array values: no common element means no overlap, and the values of one array
     * all being in the other means inclusion.
     */
    private OverlapState compareArrays(OverlapState overlapState,
                                       String[] vResult,
                                       String propKey,
                                       ArrayValues values) {
        var length1 = values.length1();
        var length2 = values.length2();
        var f1 = false;
        var f2 = false;
        var d = values.common();

        if (OverlapState.OVERLAP != overlapState) {
            if (length1 < length2) {
                f2 = d == length1;
            } else {
                f1 = d == length2;
                if (length1 == length2) {
                    f2 = f1;
                }
            }
        }

        var f3 = d == 0;

        if (f3) {
            overlapState = OverlapState.NOT_OVERLAP;
            return overlapState;
        }
        if (OverlapState.OVERLAP != overlapState) {
            return includeByArrays(overlapState, vResult, propKey, f1, f2);
        }
        return overlapState;
    }

    /**
     * Updates the state by which of the arrays includes the other one. Equal arrays keep the state, and arrays that do
     * not include each other overlap.
     */
    private static OverlapState includeByArrays(OverlapState overlapState,
                                                String[] vResult,
                                                String propKey,
                                                boolean f1,
                                                boolean f2) {
        if (f1 && f2) {
            return overlapState;
        }
        if (f1) {
            return includeToA(overlapState, vResult, propKey);
        }
        if (f2) {
            return includeToB(overlapState, vResult, propKey);
        }
        vResult[2] = propKey;
        return OverlapState.OVERLAP;
    }

    private static OverlapState includeToA(OverlapState overlapState, String[] vResult, String propKey) {
        OverlapState state;
        if (OverlapState.INCLUDE_TO_B == overlapState) {
            state = OverlapState.OVERLAP;
        } else {
            state = OverlapState.INCLUDE_TO_A;
        }
        vResult[0] = propKey;
        return state;
    }

    private static OverlapState includeToB(OverlapState overlapState, String[] vResult, String propKey) {
        OverlapState state;
        if (OverlapState.INCLUDE_TO_A == overlapState) {
            state = OverlapState.OVERLAP;
        } else {
            state = OverlapState.INCLUDE_TO_B;
        }
        vResult[1] = propKey;
        return state;
    }

    private static ArrayValues elementsOf(Map<Object, Set<Object>> elements, Object prop, Object p) {
        var propSet = elements.computeIfAbsent(prop, DimensionalPropertyValidator::arrayToSet);
        var pSet = elements.computeIfAbsent(p, DimensionalPropertyValidator::arrayToSet);
        var smaller = propSet.size() <= pSet.size() ? propSet : pSet;
        var larger = smaller == propSet ? pSet : propSet;
        var common = 0;
        for (var element : smaller) {
            if (larger.contains(element)) {
                common++;
            }
        }
        return new ArrayValues(Array.getLength(prop), Array.getLength(p), common);
    }

    private static Set<Object> arrayToSet(Object array) {
        var length = Array.getLength(array);
        var set = HashSet.newHashSet(length);
        for (var k = 0; k < length; k++) {
            set.add(ArrayElements.get(array, k));
        }
        return set;
    }

    /**
     * The dimensional properties of a method, with their entries listed to be gone through fast.
     */
    private record Dimensions(ITableProperties properties,
                              Map<String, Object> values,
                              List<Map.Entry<String, Object>> entries) {
        static Dimensions of(IOpenMethod method) {
            var properties = PropertiesHelper.getTableProperties(method);
            var values = properties.getAllDimensionalProperties();
            return new Dimensions(properties, values, new ArrayList<>(values.entrySet()));
        }
    }

    /**
     * The lengths of two array values and the number of distinct elements they have in common.
     */
    private record ArrayValues(int length1, int length2, int common) {
    }

    /** Writes the values of a property; a date is written in the format of the property, as the table gives it. */
    private void writeMessageForProperty(StringBuilder sb, String pKey, Dimensions dimensions) {
        var value = dimensions.values().get(pKey);
        sb.append(pKey);
        sb.append("={");
        if (value instanceof Date date) {
            var text = dimensions.properties().getPropertyValueAsString(pKey);
            sb.append(text == null ? date : text);
        } else if (value != null) {
            if (value.getClass().isArray()) {
                var length = Array.getLength(value);
                for (var k = 0; k < length; k++) {
                    if (k != 0) {
                        sb.append(", ");
                    }
                    writeObject(sb, ArrayElements.get(value, k));
                }
            } else {
                writeObject(sb, value);
            }
        }
        sb.append('}');
    }

    /** Writes a value of a property; a value the table failed to parse is written as {@code null}. */
    private void writeObject(StringBuilder sb, @Nullable Object value) {
        sb.append(value instanceof Enum<?> constant ? constant.name() : String.valueOf(value));
    }

    private void addValidationWarn(Collection<OpenLMessage> messages, String message, IOpenMethod method) {
        var memberMetaInfo = (IMemberMetaInfo) method;
        if (memberMetaInfo.getSyntaxNode() instanceof TableSyntaxNode) {
            messages
                    .add(OpenLMessagesUtils.newWarnMessage("Ambiguous definition of properties values. Details: " + message,
                            memberMetaInfo.getSyntaxNode()));
        }
    }

}
