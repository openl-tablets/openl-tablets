package org.openl.rules.dt;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import org.openl.domain.IIntIterator;
import org.openl.exception.OpenLRuntimeException;
import org.openl.types.IOpenClass;
import org.openl.types.Invokable;
import org.openl.util.ArrayElements;
import org.openl.util.ClassUtils;
import org.openl.vm.IRuntimeEnv;

/**
 * Created by ymolchan on 05.02.2016.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ActionInvoker implements Invokable {
    private static final int[] NO_RULES = {};
    /** The number of rules taken from the iterator so far. */
    private int fired;
    /** The first rule taken from the iterator: most calls take one rule only. */
    private int firstRule;
    /** The rules taken from the iterator after the first one, in their order; the first {@code fired - 1} are used. */
    private int[] nextRules = NO_RULES;
    private final IIntIterator rulesIntIterator;
    private final IBaseAction[] actions;
    private final boolean returnEmptyResult;
    /** The rule whose return action gave the result, or -1 while none did. */
    private int returnedRule = -1;

    private static Object addReturnValues(Collection<Object> returnValue, Object returnValues, boolean[] f) {
        var returnValuesLength = Array.getLength(returnValues);
        for (var i = 0; i < returnValuesLength; i++) {
            if (f[i] && ArrayElements.get(returnValues, i) != null) {
                returnValue.add(ArrayElements.get(returnValues, i));
            }
        }
        return returnValue;
    }

    private Object addReturnValues(Map<Object, Object> returnValue,
                                   Object returnValues,
                                   Object keyValues,
                                   boolean[] f) {
        var returnValuesLength = Array.getLength(returnValues);
        for (var i = 0; i < returnValuesLength; i++) {
            if (f[i]) {
                var key = ArrayElements.get(keyValues, i);
                var value = ArrayElements.get(returnValues, i);
                if (isValidResult(key) && isValidResult(value)) {
                    returnValue.put(key, value);
                }
            }
        }
        return returnValue;
    }

    private Object processReturnValue(Object returnValues, Object keyValues, boolean[] f, IOpenClass type) {
        if (type.isArray()) {
            return toArray(returnValues, f, type);
        }
        return toCollectionOrMap(returnValues, keyValues, f, type);
    }

    private Object toArray(Object returnValues, boolean[] f, IOpenClass type) {
        var c = 0;
        for (boolean b : f) {
            if (b) {
                c++;
            }
        }
        var returnValuesLength = Array.getLength(returnValues);
        Object ret;
        if (c == 0) {
            var retLength = 0;
            for (var i = 0; i < returnValuesLength; i++) {
                if (isValidResult(ArrayElements.get(returnValues, i))) {
                    retLength++;
                }
            }
            ret = Array.newInstance(type.getComponentClass().getInstanceClass(), retLength);
        } else {
            ret = Array.newInstance(type.getComponentClass().getInstanceClass(), c);
        }
        var j = 0;
        for (var i = 0; i < returnValuesLength; i++) {
            if ((f[i] || c == 0) && (isValidResult(ArrayElements.get(returnValues, i)))) {
                ArrayElements.set(ret, j, ArrayElements.get(returnValues, i));
                j++;
            }
        }
        return ret;
    }

    @SuppressWarnings("unchecked")
    private Object toCollectionOrMap(Object returnValues, Object keyValues, boolean[] f, IOpenClass type) {
        if (Map.class == type.getInstanceClass()) {
            return addReturnValues(new HashMap<>(), returnValues, keyValues, f);
        }
        if (SortedMap.class == type.getInstanceClass()) {
            return addReturnValues(new TreeMap<>(), returnValues, keyValues, f);
        }
        if (ClassUtils.isAssignable(type.getInstanceClass(), Map.class)) {
            try {
                return addReturnValues(
                        (Map<Object, Object>) type.getInstanceClass().getDeclaredConstructor().newInstance(),
                        returnValues,
                        keyValues,
                        f);
            } catch (Exception e) {
                throw new OpenLRuntimeException(e);
            }
        }
        if (Collection.class == type.getInstanceClass() || List.class == type.getInstanceClass()) {
            return addReturnValues(new ArrayList<>(), returnValues, f);
        }
        if (Set.class == type.getInstanceClass()) {
            return addReturnValues(new HashSet<>(), returnValues, f);
        }
        if (SortedSet.class == type.getInstanceClass()) {
            return addReturnValues(new TreeSet<>(), returnValues, f);
        }
        if (ClassUtils.isAssignable(type.getInstanceClass(), Collection.class)) {
            try {
                return addReturnValues(
                        (Collection<Object>) type.getInstanceClass().getDeclaredConstructor().newInstance(),
                        returnValues,
                        f);
            } catch (Exception e) {
                throw new OpenLRuntimeException(e);
            }
        }
        throw new OpenLRuntimeException();
    }

    private boolean isValidResult(Object actionResult) {
        return actionResult != null || returnEmptyResult;
    }

    @Override
    public Object invoke(Object target, Object[] params, IRuntimeEnv env) {
        Object retVal = null;
        Object keyValues = null;
        Object returnValues = null;
        boolean[] f = null;
        var isCollectReturn = false;
        IOpenClass type = null;

        for (IBaseAction action : actions) {
            if (action.isCollectReturnAction()) {
                var rules = getRules();
                if (returnValues == null) {
                    type = action.getType();
                    returnValues = newReturnValues(type, rules.length);
                    f = newFlagsIfAbsent(f, rules.length);
                }
                executeActionAndWriteValues(target, params, env, returnValues, f, action, rules);
                retVal = returnValues;
                isCollectReturn = true;
            } else if (action.isCollectReturnKeyAction()) {
                var rules = getRules();
                if (keyValues == null) {
                    keyValues = new Object[rules.length];
                    f = newFlagsIfAbsent(f, rules.length);
                }
                executeActionAndWriteValues(target, params, env, keyValues, f, action, rules);
            } else if (retVal == null || !action.isReturnAction()) {
                // a return column after the one that gave the result is not calculated: its value is never used
                var actionResult = executeAction(action, target, params, env);
                if (retVal == null) {
                    retVal = actionResult;
                }
            }
        }
        if (isCollectReturn) {
            return processReturnValue(retVal, keyValues, f, type);
        }
        return retVal;
    }

    private static Object newReturnValues(IOpenClass type, int length) {
        var componentType = type.isArray() ? type.getComponentClass() : null;
        var componentClass = componentType == null ? null : componentType.getInstanceClass();
        return componentClass == null ? new Object[length] : Array.newInstance(componentClass, length);
    }

    private static boolean[] newFlagsIfAbsent(boolean[] f, int length) {
        return f != null ? f : new boolean[length];
    }

    /**
     * Executes the action for the fired rules. A return action stops at the first rule that returns a valid result.
     *
     * @return the valid result of a return action, or {@code null} when there is none
     */
    private Object executeAction(IBaseAction action, Object target, Object[] params, IRuntimeEnv env) {
        Object actionResult = null;
        for (var i = 0; i < fired || rulesIntIterator.hasNext(); i++) {
            var rule = i < fired ? firedRule(i) : fire(rulesIntIterator.nextInt());
            if (action.isReturnAction()) {
                actionResult = action.executeAction(rule, target, params, env);
                if (isValidResult(actionResult)) {
                    if (returnedRule < 0) {
                        returnedRule = rule;
                    }
                    break;
                }
            } else {
                action.executeAction(rule, target, params, env);
            }
        }
        return actionResult;
    }

    /** Keeps a rule taken from the iterator, so that the next actions run for it too. */
    private int fire(int rule) {
        if (fired == 0) {
            firstRule = rule;
        } else {
            if (fired - 1 == nextRules.length) {
                nextRules = Arrays.copyOf(nextRules, Math.max(4, fired * 2));
            }
            nextRules[fired - 1] = rule;
        }
        fired++;
        return rule;
    }

    private int firedRule(int i) {
        return i == 0 ? firstRule : nextRules[i - 1];
    }

    private void executeActionAndWriteValues(Object target,
                                             Object[] params,
                                             IRuntimeEnv env,
                                             Object values,
                                             boolean[] f,
                                             IBaseAction action,
                                             int[] rules) {
        for (var i = 0; i < rules.length; i++) {
            var actionResult = action.executeAction(rules[i], target, params, env);
            if (isValidResult(actionResult) && (ArrayElements.get(values, i) == null || !f[i])) {
                ArrayElements.set(values, i, actionResult);
                f[i] = true;
            }
        }
    }

    /**
     * The rules that gave the result of the table.
     *
     * <p>A table that returns the value of one rule answers that rule only: the first one whose condition holds
     * and whose return value is valid. Any other table, such as one that collects the values of all its rules,
     * answers every rule whose conditions hold.
     */
    public int[] getResultRules() {
        return returnedRule < 0 ? getRules() : new int[]{returnedRule};
    }

    public int[] getRules() {
        while (rulesIntIterator.hasNext()) {
            fire(rulesIntIterator.nextInt());
        }
        var rules = new int[fired];
        if (fired > 0) {
            rules[0] = firstRule;
            System.arraycopy(nextRules, 0, rules, 1, fired - 1);
        }
        return rules;
    }
}
