package org.openl.rules.calc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.commons.lang3.tuple.Pair;
import org.jspecify.annotations.Nullable;

import org.openl.binding.impl.CastToWiderType;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.NullOpenClass;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ClassUtils;

/**
 * A cell that several {@code SpreadsheetResult} types have under one name, merged from the cell of each type.
 *
 * <p>Its type is the type of the cells when they all have one, the type combining them when they are results of
 * Spreadsheet tables of the module, or else the widest of them, with a cast from each.
 *
 * <p>Merging is one step for any number of cells merged so far: a merged cell only names the two cells it is made
 * of. What they give together, the types of the cells and the types declaring them, is gathered when it is asked
 * for, as the type of a cell may be not known yet when the cells are merged.
 */
public class CastingCustomSpreadsheetResultField extends CustomSpreadsheetResultField {

    private List<Pair<IOpenClass, IOpenCast>> casts;
    private IOpenClass type;
    private final IOpenField first;
    private final IOpenField second;
    private IOpenClass @Nullable [] declaringClasses;
    /**
     * The types of the cells when none of them can change any more, or {@code null} while one can. A cell merged
     * with this one takes them from here. Merged cells with the same types share one array.
     */
    private IOpenClass @Nullable [] settledTypes;

    public CastingCustomSpreadsheetResultField(IOpenClass declaringClass,
                                               String name,
                                               IOpenField field1,
                                               IOpenField field2) {
        super(declaringClass, name, null);
        this.first = Objects.requireNonNull(field1, "field1 cannot be null");
        this.second = Objects.requireNonNull(field2, "field2 cannot be null");
    }

    /**
     * The types of the cells this one is merged from, however deep they are merged.
     *
     * <p>They are remembered once the type of every cell is known for good. A cell in the middle of a recursive
     * compilation answers with a temporary type, so what is merged from it is gathered again.
     */
    private Set<IOpenClass> typesOfCells() {
        var types = new HashSet<IOpenClass>();
        IOpenClass[] largest = null;
        var settled = true;
        var left = new ArrayDeque<IOpenField>();
        left.push(this);
        while (!left.isEmpty()) {
            var cell = left.pop();
            if (cell instanceof CastingCustomSpreadsheetResultField merged) {
                if (merged.settledTypes == null) {
                    left.push(merged.second);
                    left.push(merged.first);
                } else {
                    Collections.addAll(types, merged.settledTypes);
                    largest = larger(largest, merged.settledTypes);
                }
            } else {
                types.add(cell.getType());
                settled &= cell instanceof CustomSpreadsheetResultField field && field.isTypeSettled();
            }
        }
        if (settled) {
            settledTypes = largest != null && largest.length == types.size() ? largest
                    : types.toArray(IOpenClass.EMPTY);
        }
        return types;
    }

    private static IOpenClass[] larger(IOpenClass @Nullable [] one, IOpenClass[] other) {
        return one == null || other.length > one.length ? other : one;
    }

    private XlsModuleOpenClass getModule() {
        if (getDeclaringClass() instanceof CustomSpreadsheetResultOpenClass customSpreadsheetResultOpenClass) {
            return customSpreadsheetResultOpenClass.getModule();
        } else if (getDeclaringClass() instanceof SpreadsheetResultOpenClass spreadsheetResultOpenClass) {
            return spreadsheetResultOpenClass.getModule();
        }
        return null;
    }

    @Override
    protected Object processResult(Object res) {
        if (this.type == null) {
            throw new IllegalStateException("Spreadsheet cell type is not resolved at compile time");
        }
        if (res == null) {
            return getType().nullObject();
        }
        if (this.casts != null) {
            for (Pair<IOpenClass, IOpenCast> cast : this.casts) {
                if (ClassUtils.isAssignable(res.getClass(), cast.getKey().getInstanceClass())) {
                    return cast.getValue().convert(res);
                }
            }
        }
        if (!ClassUtils.isAssignable(res.getClass(), getType().getInstanceClass())) {
            return super.processResult(res);
        }
        return res;
    }

    private void initLazyFields() {
        if (this.type == null) {
            XlsModuleOpenClass xlsModuleOpenClass = getModule();
            if (xlsModuleOpenClass == null || xlsModuleOpenClass.getRulesModuleBindingContext() == null) {
                throw new IllegalStateException("Spreadsheet cell type is not resolved at compile time");
            }
            var types = typesOfCells();
            if (types.size() == 1) {
                this.type = types.iterator().next();
                this.casts = null;
            } else if (isCustomSpreadsheetResultsOf(types, xlsModuleOpenClass)) {
                this.type = combineCustomSpreadsheetResults(types, xlsModuleOpenClass);
                this.casts = null;
            } else {
                initWiderTypeAndCasts(types, xlsModuleOpenClass);
            }
        }
    }

    /**
     * Checks whether all the types are custom spreadsheet results of the given module.
     */
    private static boolean isCustomSpreadsheetResultsOf(Set<IOpenClass> types, XlsModuleOpenClass xlsModuleOpenClass) {
        Set<XlsModuleOpenClass> modules = Collections.newSetFromMap(new IdentityHashMap<>());
        for (IOpenClass openClass : types) {
            if (!(openClass instanceof CustomSpreadsheetResultOpenClass customSpreadsheetResultOpenClass)) {
                return false;
            }
            modules.add(customSpreadsheetResultOpenClass.getModule());
        }
        return modules.size() == 1 && modules.iterator().next() == xlsModuleOpenClass;
    }

    private static IOpenClass combineCustomSpreadsheetResults(Set<IOpenClass> types,
                                                              XlsModuleOpenClass xlsModuleOpenClass) {
        Set<CustomSpreadsheetResultOpenClass> customSpreadsheetResultOpenClasses = types.stream()
                .map(CustomSpreadsheetResultOpenClass.class::cast)
                .collect(Collectors.toSet());
        if (customSpreadsheetResultOpenClasses.size() > 1) {
            return xlsModuleOpenClass.buildOrGetCombinedSpreadsheetResult(
                    customSpreadsheetResultOpenClasses.toArray(new CustomSpreadsheetResultOpenClass[0]));
        }
        return customSpreadsheetResultOpenClasses.iterator().next();
    }

    /**
     * Resolves the type as the widest of the given types, with a cast to it from each type that is not null.
     */
    private void initWiderTypeAndCasts(Set<IOpenClass> types, XlsModuleOpenClass xlsModuleOpenClass) {
        Iterator<IOpenClass> itr = types.iterator();
        IOpenClass t = itr.next();
        while (itr.hasNext()) {
            IOpenClass t1 = itr.next();
            CastToWiderType castToWiderType = CastToWiderType
                    .create(xlsModuleOpenClass.getRulesModuleBindingContext(), t, t1);
            t = castToWiderType.getWiderType();
        }
        this.casts = new ArrayList<>();
        this.type = t;
        for (IOpenClass fieldType : types) {
            if (!NullOpenClass.isAnyNull(fieldType)) {
                IOpenCast cast = xlsModuleOpenClass.getRulesModuleBindingContext()
                        .getCast(fieldType, this.type);
                IOpenClass x = fieldType;
                if (fieldType.getInstanceClass() != null && fieldType.getInstanceClass().isPrimitive()) {
                    x = JavaOpenClass
                            .getOpenClass(ClassUtils.primitiveToWrapper(fieldType.getInstanceClass()));
                }
                this.casts.add(Pair.of(x, cast));
            }
        }
        if (this.casts.isEmpty()) {
            this.casts = null;
        }
    }

    @Override
    public IOpenClass getType() {
        // Lazy compilation for recursive compilation
        initLazyFields();
        return type;
    }

    /**
     * The types declaring the cells this one is merged from: those of the first cell, then those of the second one,
     * unless the type the second cell belongs to is among them already.
     */
    @Override
    public IOpenClass[] getDeclaringClasses() {
        if (declaringClasses == null) {
            declaringClasses = gatherDeclaringClasses(this).toArray(IOpenClass.EMPTY);
        }
        return declaringClasses.clone();
    }

    /**
     * Gathers the declaring types of a merged cell from those of the cells merged in it, the deepest ones first, so
     * that a cell merged of thousands of cells one by one needs no call as deep as that.
     */
    private static List<IOpenClass> gatherDeclaringClasses(CastingCustomSpreadsheetResultField cell) {
        var gathered = new IdentityHashMap<CastingCustomSpreadsheetResultField, List<IOpenClass>>();
        var left = new ArrayDeque<CastingCustomSpreadsheetResultField>();
        left.push(cell);
        while (!gathered.containsKey(cell)) {
            var merged = left.peek();
            var notGathered = notGathered(merged.first, gathered);
            if (notGathered == null) {
                notGathered = notGathered(merged.second, gathered);
            }
            if (notGathered == null) {
                var ofSecond = declaringClassesOf(merged.second, gathered);
                // The list of the first cell is not needed any more, so it becomes the list of the merged one
                var classes = merged.first instanceof CastingCustomSpreadsheetResultField part && gathered.containsKey(
                        part) ? gathered.remove(part) : new ArrayList<>(declaringClassesOf(merged.first, gathered));
                if (!classes.contains(merged.second.getDeclaringClass())) {
                    classes.addAll(ofSecond);
                }
                gathered.remove(merged.second);
                gathered.put(left.pop(), classes);
            } else {
                left.push(notGathered);
            }
        }
        return gathered.get(cell);
    }

    /** The merged cell itself when its declaring types are neither kept nor gathered yet, or else {@code null}. */
    private static @Nullable CastingCustomSpreadsheetResultField notGathered(IOpenField cell,
                                                                           Map<CastingCustomSpreadsheetResultField, List<IOpenClass>> gathered) {
        return cell instanceof CastingCustomSpreadsheetResultField merged && merged.declaringClasses == null
                && !gathered.containsKey(merged) ? merged : null;
    }

    private static List<IOpenClass> declaringClassesOf(IOpenField cell,
                                                       Map<CastingCustomSpreadsheetResultField, List<IOpenClass>> gathered) {
        return switch (cell) {
            case CastingCustomSpreadsheetResultField merged when merged.declaringClasses != null -> Arrays
                    .asList(merged.declaringClasses);
            case CastingCustomSpreadsheetResultField merged -> gathered.get(merged);
            case IOriginalDeclaredClassesOpenField declared -> Arrays.asList(declared.getDeclaringClasses());
            default -> List.of(cell.getDeclaringClass());
        };
    }

}
