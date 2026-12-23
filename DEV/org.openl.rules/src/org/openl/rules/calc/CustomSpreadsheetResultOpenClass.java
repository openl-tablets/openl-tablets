package org.openl.rules.calc;

import static org.openl.rules.calc.ASpreadsheetField.createFieldName;

import java.lang.reflect.Array;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SequencedMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.tuple.Pair;
import org.jspecify.annotations.Nullable;

import org.openl.binding.exception.AmbiguousFieldException;
import org.openl.binding.exception.DuplicatedFieldException;
import org.openl.binding.impl.cast.IOpenCast;
import org.openl.binding.impl.cast.VOID;
import org.openl.binding.impl.module.ModuleOpenClass;
import org.openl.binding.impl.module.ModuleSpecificType;
import org.openl.rules.calc.SpreadsheetResultBeanByteCodeGenerator.FieldDescription;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.table.Point;
import org.openl.types.IAggregateInfo;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMethod;
import org.openl.types.NullOpenClass;
import org.openl.types.impl.ADynamicClass;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.impl.DynamicArrayAggregateInfo;
import org.openl.types.impl.MethodKey;
import org.openl.types.java.JavaOpenClass;
import org.openl.util.ArrayElements;
import org.openl.util.ArrayUtils;
import org.openl.util.ClassUtils;
import org.openl.util.StringUtils;
import org.openl.vm.IRuntimeEnv;

@Slf4j
public class CustomSpreadsheetResultOpenClass extends ADynamicClass implements ModuleSpecificType {
    private static final String[][] EMPTY_DESCRIPTIONS_ARRAY = {};
    private static final Comparator<String> FIELD_COMPARATOR = (o1, o2) -> {
        // We do not expect empty fields names, so the length of strings always be greater than zero.
        char c1 = Character.toUpperCase(o1.charAt(0));
        char c2 = Character.toUpperCase(o2.charAt(0));
        if (c1 != c2) {
            return c1 - c2;
        }

        int len1 = o1.length();
        int len2 = o2.length();
        int lim = Math.min(len1, len2);
        int k = 1;
        while (k < lim) {
            c1 = o1.charAt(k);
            c2 = o2.charAt(k);
            if (c1 != c2) {
                return c1 - c2;
            }
            k++;
        }
        return len1 - len2;
    };

    private String[] rowNames;
    private String[] columnNames;
    private String[] rowNamesForResultModel;
    private String[] columnNamesForResultModel;
    /** The places of the fields among the rows and the columns; worked out again on first use after a change. */
    private final AtomicReference<@Nullable Map<String, Point>> fieldsCoordinates = new AtomicReference<>();
    @Getter
    private final XlsModuleOpenClass module;
    private final AtomicReference<Class<?>> beanClass = new AtomicReference<>();
    @Getter
    private boolean simpleRefByRow;
    @Getter
    private boolean simpleRefByColumn;
    @Getter
    @Setter
    private boolean ignoreCompilation;

    /**
     * Whether the type holds only the cells of versions of the table that an active version replaces: such a
     * version never runs, so the cells of an active version take their place, and their cells are added to no other
     * type.
     */
    @Setter(AccessLevel.PACKAGE)
    private boolean replacedVersion;

    private final AtomicReference<GeneratedBean> generatedBean = new AtomicReference<>();
    protected volatile String beanClassName;
    private volatile boolean initializing;

    /**
     * The generated bean: the bytecode of its classes by their names, the bean class last, the spreadsheet fields
     * behind each of its fields and their XML names.
     */
    @Getter
    @RequiredArgsConstructor
    private static final class GeneratedBean {
        private final @Nullable SequencedMap<String, byte[]> byteCode;
        private final Map<String, List<IOpenField>> fieldsMap;
        private final Map<String, String> xmlNames;
    }

    @Getter(AccessLevel.PACKAGE)
    private String[][] descriptions;
    /** The number of descriptions in each row, or -1 when the rows may differ. */
    private int descriptionColumns = -1;
    /** The first place of each row name, kept from one extension of the type to the next. */
    private @Nullable NamePlaces rowPlaces;
    @Getter
    private final boolean spreadsheet;

    /**
     * The rows and the columns each table added while the order of the tables is kept, with the place of the table in
     * the module. None while the order is not kept.
     */
    private @Nullable List<TableCells> cellsOfTables;

    /** The place in the module of the table whose rows and columns are added next. */
    @Setter
    private int tablePlace;

    /** The rows and the columns one table added to the type. */
    private record TableCells(int place,
                              List<String> rowNames,
                              List<String> rowNamesForResultModel,
                              List<String> columnNames,
                              List<String> columnNamesForResultModel) {

        TableCells(int place,
                   String[] rowNames,
                   String[] rowNamesForResultModel,
                   String[] columnNames,
                   String[] columnNamesForResultModel) {
            this(place,
                    Arrays.asList(rowNames),
                    Arrays.asList(rowNamesForResultModel),
                    Arrays.asList(columnNames),
                    Arrays.asList(columnNamesForResultModel));
        }
    }

    // The type is built from the row and column model of the spreadsheet result.
    @SuppressWarnings("java:S107")
    public CustomSpreadsheetResultOpenClass(String name,
                                            String[] rowNames,
                                            String[] columnNames,
                                            String[] rowNamesForResultModel,
                                            String[] columnNamesForResultModel,
                                            String[][] descriptions,
                                            XlsModuleOpenClass module,
                                            boolean spreadsheet) {
        super(name, SpreadsheetResult.class);
        this.rowNames = Objects.requireNonNull(rowNames);
        this.columnNames = Objects.requireNonNull(columnNames);
        this.rowNamesForResultModel = Objects.requireNonNull(rowNamesForResultModel);
        this.columnNamesForResultModel = Objects.requireNonNull(columnNamesForResultModel);

        var columnsForResultModelCount = Arrays.stream(columnNamesForResultModel).filter(Objects::nonNull).count();
        var rowsForResultModelCount = Arrays.stream(rowNamesForResultModel).filter(Objects::nonNull).count();

        this.simpleRefByRow = columnsForResultModelCount == 1;
        this.simpleRefByColumn = rowsForResultModelCount == 1;

        this.fieldsCoordinates.set(SpreadsheetResult
                .buildFieldsCoordinates2(this.columnNames, this.rowNames, this.columnNamesForResultModel, this.rowNamesForResultModel));
        this.module = module;
        this.spreadsheet = spreadsheet;
        this.descriptions = descriptions;
    }

    public CustomSpreadsheetResultOpenClass(String name, XlsModuleOpenClass module, boolean spreadsheet) {
        this(name,
                StringUtils.EMPTY_STRING_ARRAY,
                StringUtils.EMPTY_STRING_ARRAY,
                StringUtils.EMPTY_STRING_ARRAY,
                StringUtils.EMPTY_STRING_ARRAY,
                EMPTY_DESCRIPTIONS_ARRAY,
                module,
                spreadsheet);
        this.simpleRefByRow = true;
        this.simpleRefByColumn = true;
    }

    @Override
    public @Nullable IOpenClass getClosestClass(ModuleSpecificType openClass) {
        if (openClass instanceof CustomSpreadsheetResultOpenClass csroc) {
            if (getModule().isDependencyModule(csroc.getModule(), new IdentityHashMap<>())) {
                return getModule().buildOrGetCombinedSpreadsheetResult(this, csroc);
            }
            return AnySpreadsheetResultOpenClass.INSTANCE;
        }
        return null;
    }

    @Override
    public void addField(IOpenField field) throws DuplicatedFieldException {
        if (!(field instanceof CustomSpreadsheetResultField)) {
            throw new IllegalStateException("Expected type '%s', but found type '%s'.".formatted(
                    CustomSpreadsheetResultField.class.getTypeName(),
                    field.getClass().getTypeName()));
        }
        super.addField(field);
    }

    @Override
    public IOpenField getField(String fieldName, boolean strictMatch) throws AmbiguousFieldException {
        var field = super.getField(fieldName, strictMatch);
        if (field == null && spreadsheet && !ignoreCompilation && module != null) {
            var bindingContext = module.getRulesModuleBindingContext();
            if (bindingContext != null && module.findType(getName()) == this) {
                bindingContext.preBindSpreadsheetsOf(this);
                field = super.getField(fieldName, strictMatch);
            }
        }
        return field;
    }

    @Override
    public boolean isAssignableFrom(IOpenClass ioc) {
        return ioc instanceof CustomSpreadsheetResultOpenClass custom
                && !(ioc instanceof CombinedSpreadsheetResultOpenClass)
                && getModule().isDependencyModule(custom.getModule(), new IdentityHashMap<>())
                && getName().equals(custom.getName());
    }

    @Override
    public IAggregateInfo getAggregateInfo() {
        return DynamicArrayAggregateInfo.aggregateInfo;
    }

    /**
     * The bytecode of the bean class generated for the type.
     *
     * @throws IllegalStateException when the project is not compiled with
     *                               {@link org.openl.engine.OpenLSystemProperties#GENERATED_BYTECODE_KEPT} or the
     *                               bean class is not generated yet
     */
    public byte[] getBeanClassByteCode() {
        return getBeanClassesByteCode().lastEntry().getValue();
    }

    /**
     * The bytecode of every class generated for the bean of the type.
     *
     * <p>A bean is one class. A bean with more properties than a Java class has room for also has interfaces, which
     * declare its properties, and does not load without them.
     *
     * @return the bytecode of each class by its name, the bean class last, after the interfaces it implements
     * @throws IllegalStateException when the project is not compiled with
     *                               {@link org.openl.engine.OpenLSystemProperties#GENERATED_BYTECODE_KEPT} or the
     *                               bean class is not generated yet
     */
    public SequencedMap<String, byte[]> getBeanClassesByteCode() {
        var bean = generatedBean.get();
        var byteCode = bean == null ? null : bean.getByteCode();
        if (byteCode == null) {
            throw new IllegalStateException(
                    "The bytecode of the bean class of '%s' is not kept.".formatted(getName()));
        }
        var copy = new LinkedHashMap<String, byte[]>();
        byteCode.forEach((name, bytes) -> copy.put(name, bytes.clone()));
        return copy;
    }

    @Override
    public Collection<IOpenClass> superClasses() {
        return Set.of(getModule().getSpreadsheetResultOpenClassWithResolvedFieldTypes());
    }

    @Override
    protected IOpenField searchFieldFromSuperClass(String fname, boolean strictMatch) throws AmbiguousFieldException {
        return null;
    }

    private String chooseBestDescription(String description1, String description2) {
        // Choose the longest description, if length is equal choose the alphabetically first.
        if (description1 == null) {
            return description2;
        }
        if (description2 == null) {
            return description1;
        }
        if (description1.length() > description2.length()) {
            return description1;
        }
        if (description1.length() < description2.length()) {
            return description2;
        }
        return description1.compareTo(description2) < 0 ? description1 : description2;
    }

    // Extending takes the same row and column model the type is built from.
    @SuppressWarnings("java:S107")
    private void extendSpreadsheetResult(String[] rowNames,
                                         String[] columnNames,
                                         String[] rowNamesForResultModel,
                                         String[] columnNamesForResultModel,
                                         String[][] descriptions,
                                         Collection<IOpenField> fields,
                                         boolean simpleRefByRow,
                                         boolean simpleRefByColumn) {
        if (beanClass.get() != null) {
            throw new IllegalStateException(
                    "Bean class for custom spreadsheet result is already generated. This spreadsheet result type cannot be extended.");
        }
        if (cellsOfTables != null) {
            cellsOfTables.add(new TableCells(tablePlace,
                    rowNames,
                    rowNamesForResultModel,
                    columnNames,
                    columnNamesForResultModel));
        }

        var nRowNames = new ArrayList<>(Arrays.asList(this.rowNames));
        var nRowNamesForResultModel = new ArrayList<>(Arrays.asList(this.rowNamesForResultModel));
        var rowNamePlaces = rowPlaces();
        // The places are kept again once the type is extended
        this.rowPlaces = null;

        var nColumnNames = new ArrayList<>(Arrays.asList(this.columnNames));
        var nColumnNamesForResultModel = new ArrayList<>(Arrays.asList(this.columnNamesForResultModel));
        var columnPlaces = firstPlaces(nColumnNames);

        var rowNamesForResultModelNeedUpdate = mergeNames(Arrays.asList(rowNames),
                Arrays.asList(rowNamesForResultModel),
                rowNamePlaces,
                nRowNames,
                nRowNamesForResultModel);
        var columnNamesForResultModelNeedUpdate = mergeNames(Arrays.asList(columnNames),
                Arrays.asList(columnNamesForResultModel),
                columnPlaces,
                nColumnNames,
                nColumnNamesForResultModel);
        addPlaces(rowNamePlaces, nRowNames, this.rowNames.length);

        this.descriptions = mergeDescriptions(nRowNames,
                rowNamePlaces,
                nColumnNames,
                rowNames,
                columnNames,
                descriptions);
        this.descriptionColumns = nColumnNames.size();

        if (rowNamesForResultModelNeedUpdate || columnNamesForResultModelNeedUpdate) {
            this.simpleRefByRow = simpleRefByRow && this.simpleRefByRow;
            this.simpleRefByColumn = simpleRefByColumn && this.simpleRefByColumn;
            setNames(nRowNames, nRowNamesForResultModel, nColumnNames, nColumnNamesForResultModel);
        }
        this.rowPlaces = new NamePlaces(this.rowNames, rowNamePlaces);

        for (IOpenField field : fields) {
            var thisField = fieldMap().get(field.getName());
            if (thisField == null) {
                addField(new CustomSpreadsheetResultField(this, field));
            } else {
                fieldMap().put(field.getName(),
                        new CastingCustomSpreadsheetResultField(this, field.getName(), thisField, field));
            }
        }
    }

    /**
     * Starts keeping the order of the tables the type is built from. The rows and the columns added from now on keep
     * the place of their table, given by {@link #setTablePlace(int)}, whenever the table adds them.
     */
    public void keepTableOrder() {
        cellsOfTables = new ArrayList<>();
        cellsOfTables.add(new TableCells(-1, rowNames, rowNamesForResultModel, columnNames, columnNamesForResultModel));
    }

    /**
     * Puts the rows and the columns in the order of the tables that added them, as if each table added them in its
     * turn, and stops keeping the order. The fields stay as they are.
     *
     * <p>A type whose bean is generated already keeps its order, which the bean follows.
     */
    public void restoreTableOrder() {
        var cells = cellsOfTables;
        cellsOfTables = null;
        if (cells == null || generatedBean.get() != null || beanClass.get() != null) {
            return;
        }
        var nRowNames = new ArrayList<String>();
        var nRowNamesForResultModel = new ArrayList<String>();
        var mergedRowNames = new HashMap<String, Integer>();
        var nColumnNames = new ArrayList<String>();
        var nColumnNamesForResultModel = new ArrayList<String>();
        var mergedColumnNames = new HashMap<String, Integer>();
        cells.stream().sorted(Comparator.comparingInt(TableCells::place)).forEach(c -> {
            var mergedRows = nRowNames.size();
            mergeNames(c.rowNames(), c.rowNamesForResultModel(), mergedRowNames, nRowNames, nRowNamesForResultModel);
            addPlaces(mergedRowNames, nRowNames, mergedRows);
            var mergedColumns = nColumnNames.size();
            mergeNames(c.columnNames(), c.columnNamesForResultModel(), mergedColumnNames, nColumnNames,
                    nColumnNamesForResultModel);
            addPlaces(mergedColumnNames, nColumnNames, mergedColumns);
        });
        var sameOrder = nRowNames.equals(Arrays.asList(rowNames)) && nColumnNames.equals(Arrays.asList(columnNames));
        if (sameOrder) {
            // the tables added their rows and columns in their order, only their result model names may differ
            rowNamesForResultModel = nRowNamesForResultModel.toArray(StringUtils.EMPTY_STRING_ARRAY);
            columnNamesForResultModel = nColumnNamesForResultModel.toArray(StringUtils.EMPTY_STRING_ARRAY);
        } else {
            descriptions = reorderDescriptions(nRowNames, nColumnNames);
            descriptionColumns = -1;
            setNames(nRowNames, nRowNamesForResultModel, nColumnNames, nColumnNamesForResultModel);
        }
    }

    /** Sets the rows and the columns of the type, and the places of its fields among them. */
    private void setNames(List<String> nRowNames,
                          List<String> nRowNamesForResultModel,
                          List<String> nColumnNames,
                          List<String> nColumnNamesForResultModel) {
        rowNamesForResultModel = nRowNamesForResultModel.toArray(StringUtils.EMPTY_STRING_ARRAY);
        columnNamesForResultModel = nColumnNamesForResultModel.toArray(StringUtils.EMPTY_STRING_ARRAY);
        rowNames = nRowNames.toArray(StringUtils.EMPTY_STRING_ARRAY);
        columnNames = nColumnNames.toArray(StringUtils.EMPTY_STRING_ARRAY);
        // A type built of many tables changes once for each: its places are worked out when they are read
        fieldsCoordinates.set(null);
    }

    private Map<String, Point> fieldsCoordinates() {
        var coordinates = fieldsCoordinates.get();
        if (coordinates == null) {
            coordinates = Collections.unmodifiableMap(SpreadsheetResult
                    .buildFieldsCoordinates(columnNames, rowNames, simpleRefByColumn, simpleRefByRow));
            fieldsCoordinates.set(coordinates);
        }
        return coordinates;
    }

    /** The descriptions of the cells for the rows and the columns in the given order. */
    private String[][] reorderDescriptions(List<String> nRowNames, List<String> nColumnNames) {
        var rowIndexes = positionsIn(nRowNames, rowNames);
        var columnIndexes = positionsIn(nColumnNames, columnNames);
        var nDescriptions = new String[nRowNames.size()][nColumnNames.size()];
        for (var i = 0; i < nRowNames.size(); i++) {
            var i0 = rowIndexes[i];
            for (var j = 0; j < nColumnNames.size(); j++) {
                var j0 = columnIndexes[j];
                if (i0 >= 0 && j0 >= 0 && i0 < descriptions.length && j0 < descriptions[i0].length) {
                    nDescriptions[i][j] = descriptions[i0][j0];
                }
            }
        }
        return nDescriptions;
    }

    /**
     * Appends the names that are not merged yet, and replaces the result model names of the merged ones when given.
     *
     * @param mergedPlaces the first place of each name merged before; the names appended now are not among them
     * @return {@code true} when the merged result model names are changed
     */
    private static boolean mergeNames(List<String> names,
                                      List<String> namesForResultModel,
                                      Map<String, Integer> mergedPlaces,
                                      List<String> nNames,
                                      List<String> nNamesForResultModel) {
        var namesForResultModelNeedUpdate = false;
        for (var i = 0; i < names.size(); i++) {
            var name = names.get(i);
            var nameForResultModel = namesForResultModel.get(i);
            var k = mergedPlaces.get(name);
            if (k == null) {
                nNames.add(name);
                nNamesForResultModel.add(nameForResultModel);
                namesForResultModelNeedUpdate = true;
            } else if (nameForResultModel != null) {
                nNamesForResultModel.set(k, nameForResultModel);
                namesForResultModelNeedUpdate = true;
            }
        }
        return namesForResultModelNeedUpdate;
    }

    /** The names a place among the names was worked out for, and the first place of each of them. */
    // Never compared: its names are told apart from the current ones by identity.
    @SuppressWarnings("java:S6218")
    private record NamePlaces(String[] names, Map<String, Integer> places) {
    }

    /** The first place of each row name, worked out again only when the rows have changed since. */
    private Map<String, Integer> rowPlaces() {
        var places = rowPlaces;
        return places != null && places.names() == rowNames ? places.places() : firstPlaces(Arrays.asList(rowNames));
    }

    /** The first place of each of the names. */
    private static Map<String, Integer> firstPlaces(List<String> names) {
        var places = HashMap.<String, Integer>newHashMap(names.size());
        addPlaces(places, names, 0);
        return places;
    }

    /** Adds the first places of the names from the given place on. */
    private static void addPlaces(Map<String, Integer> places, List<String> names, int from) {
        for (var k = from; k < names.size(); k++) {
            places.putIfAbsent(names.get(k), k);
        }
    }

    /**
     * Builds the descriptions of the merged rows and columns, choosing the best one when both spreadsheets describe
     * the same cell.
     */
    private String[][] mergeDescriptions(List<String> nRowNames,
                                         Map<String, Integer> nRowPlaces,
                                         List<String> nColumnNames,
                                         String[] rowNames,
                                         String[] columnNames,
                                         String[][] descriptions) {
        var columns = nColumnNames.size();
        // The rows of the merged spreadsheet are copied as they change: the others are kept as they are
        var newDescriptions = Arrays.copyOf(this.descriptions, nRowNames.size());
        // The rows kept are widened only when the columns change
        var kept = descriptionColumns == columns ? Math.min(this.descriptions.length, newDescriptions.length) : 0;
        for (var i = kept; i < newDescriptions.length; i++) {
            if (i >= this.descriptions.length) {
                newDescriptions[i] = new String[columns];
            } else if (newDescriptions[i].length != columns) {
                newDescriptions[i] = Arrays.copyOf(newDescriptions[i], columns);
            }
        }
        var columnIndexes = positionsIn(nColumnNames, columnNames);
        if (nRowPlaces.size() == nRowNames.size()) {
            // Each name is in one row only
            firstPlaces(Arrays.asList(rowNames)).forEach((name, i0) -> mergeDescriptionsOfRow(newDescriptions,
                    nRowPlaces.get(name),
                    descriptions,
                    i0,
                    columnIndexes));
        } else {
            var rowIndexes = positionsIn(nRowNames, rowNames);
            for (var i = 0; i < newDescriptions.length; i++) {
                var i0 = rowIndexes[i];
                if (i0 >= 0) {
                    mergeDescriptionsOfRow(newDescriptions, i, descriptions, i0, columnIndexes);
                }
            }
        }
        return newDescriptions;
    }

    /** Merges the descriptions of a row of a merged spreadsheet into a copy of the row of the type. */
    private void mergeDescriptionsOfRow(String[][] newDescriptions,
                                        int i,
                                        String[][] descriptions,
                                        int i0,
                                        int[] columnIndexes) {
        var row = i < this.descriptions.length && newDescriptions[i] == this.descriptions[i]
                ? newDescriptions[i].clone()
                : newDescriptions[i];
        for (var j = 0; j < row.length; j++) {
            var j0 = columnIndexes[j];
            if (j0 >= 0) {
                row[j] = chooseBestDescription(row[j], descriptions[i0][j0]);
            }
        }
        newDescriptions[i] = row;
    }

    /** The place of each name among the given names, the first one when a name repeats, or -1 when it is not there. */
    private static int[] positionsIn(List<String> names, String[] among) {
        var first = HashMap.<String, Integer>newHashMap(among.length);
        for (var k = 0; k < among.length; k++) {
            first.putIfAbsent(among[k], k);
        }
        return names.stream().mapToInt(name -> first.getOrDefault(name, -1)).toArray();
    }

    public String[] getRowNames() {
        return rowNames.clone();
    }

    @Override
    public void updateWithType(IOpenClass openClass) {
        if (generatedBean.get() != null) {
            throw new IllegalStateException(
                    """
                    Java bean class for custom spreadsheet result is loaded to classloader. \
                    Custom spreadsheet result cannot be extended.""");
        }
        if (openClass == this) {
            // a table calling itself returns the type it builds, which adds nothing to it
            return;
        }
        if (openClass instanceof SpreadsheetResultOpenClass class1) {
            this.updateWithType(class1.toCustomSpreadsheetResultOpenClass());
            return;
        }
        var customSpreadsheetResultOpenClass = (CustomSpreadsheetResultOpenClass) openClass;
        var otherReplaced = customSpreadsheetResultOpenClass.replacedVersion;
        if (otherReplaced && !replacedVersion) {
            // a version an active one replaces never runs: its cells change the type of no call
            return;
        }
        if (replacedVersion && !otherReplaced) {
            // the cells of an active version take the place of those of the versions it replaces
            forgetCells();
        }
        replacedVersion = otherReplaced;
        if (customSpreadsheetResultOpenClass.getModule() != getModule()) {
            customSpreadsheetResultOpenClass = customSpreadsheetResultOpenClass.convertToModuleType(getModule(), false);
        }
        this.extendSpreadsheetResult(customSpreadsheetResultOpenClass.rowNames,
                customSpreadsheetResultOpenClass.columnNames,
                customSpreadsheetResultOpenClass.rowNamesForResultModel,
                customSpreadsheetResultOpenClass.columnNamesForResultModel,
                customSpreadsheetResultOpenClass.descriptions,
                customSpreadsheetResultOpenClass.getFields(),
                customSpreadsheetResultOpenClass.simpleRefByRow,
                customSpreadsheetResultOpenClass.simpleRefByColumn);

        notifyUpdated();
    }

    /** Tells the types combining this one that it has changed, so that they take its fields as they are now. */
    private void notifyUpdated() {
        eventsOnUpdateWithType.forEach(e -> e.accept(this));
    }

    /** Removes the rows, the columns and the fields of the type, so that it holds the cells of no table. */
    private void forgetCells() {
        rowNames = StringUtils.EMPTY_STRING_ARRAY;
        columnNames = StringUtils.EMPTY_STRING_ARRAY;
        rowNamesForResultModel = StringUtils.EMPTY_STRING_ARRAY;
        columnNamesForResultModel = StringUtils.EMPTY_STRING_ARRAY;
        descriptions = EMPTY_DESCRIPTIONS_ARRAY;
        descriptionColumns = -1;
        fieldsCoordinates.set(Map.of());
        simpleRefByRow = true;
        simpleRefByColumn = true;
        fieldMap().clear();
        forgetLowerCaseFieldMaps();
        if (cellsOfTables != null) {
            cellsOfTables.clear();
        }
    }

    /** The listeners of the types combining this one; a table bound alone in Studio adds and removes them at once. */
    private final Collection<Consumer<CustomSpreadsheetResultOpenClass>> eventsOnUpdateWithType =
            new CopyOnWriteArrayList<>();

    public void addEventOnUpdateWithType(Consumer<CustomSpreadsheetResultOpenClass> c) {
        eventsOnUpdateWithType.add(c);
    }

    /** Stops telling the given listener about the changes of this type. */
    public void removeEventOnUpdateWithType(Consumer<CustomSpreadsheetResultOpenClass> c) {
        eventsOnUpdateWithType.remove(c);
    }

    @Override
    public Collection<IOpenField> getFields() {
        return Collections.unmodifiableCollection(fieldMap().values());
    }

    private IOpenField fixModuleFieldType(IOpenField openField) {
        var type = openField.getType();
        var dim = 0;
        while (type.isArray()) {
            type = type.getComponentClass();
            dim++;
        }
        var t = getModule().toModuleType(type);
        if (t != type) {
            if (dim > 0) {
                t = t.getArrayType(dim);
            }
            return new CustomSpreadsheetResultField(this, openField.getName(), t);
        }
        return openField;
    }

    /**
     * Converts this type to a type of another module and registers it there.
     *
     * <p>The type is registered before its fields are converted, so that the types of its fields may refer to it. A
     * type combined with it meanwhile takes all its fields once they are converted.
     *
     * @param module the module to convert the type to
     * @return the converted and registered type
     */
    @Override
    public CustomSpreadsheetResultOpenClass convertToModuleTypeAndRegister(ModuleOpenClass module) {
        return convertToModuleType(module, true);
    }

    protected CustomSpreadsheetResultOpenClass convertToModuleType(ModuleOpenClass module, boolean register) {
        if (getModule() != module) {
            if (register && module.findType(getName()) != null) {
                throw new IllegalStateException("Type has already exists in the module.");
            }
            var type = new CustomSpreadsheetResultOpenClass(getName(),
                    rowNames,
                    columnNames,
                    rowNamesForResultModel,
                    columnNamesForResultModel,
                    descriptions,
                    (XlsModuleOpenClass) module,
                    spreadsheet);
            type.simpleRefByRow = this.simpleRefByRow;
            type.simpleRefByColumn = this.simpleRefByColumn;
            if (register) {
                module.addType(type);
            }
            for (IOpenField field : getFields()) {
                if (field instanceof CustomSpreadsheetResultField) {
                    type.addField(type.fixModuleFieldType(field));
                } else {
                    type.addField(field);
                }
            }
            type.notifyUpdated();
            type.setMetaInfo(getMetaInfo());
            return type;
        }
        return this;
    }

    @Override
    public Object newInstance(IRuntimeEnv env) {
        var spr = new SpreadsheetResult(new Object[rowNames.length][columnNames.length],
                rowNames,
                columnNames,
                rowNamesForResultModel,
                columnNamesForResultModel,
                fieldsCoordinates());
        spr.setCustomSpreadsheetResultOpenClass(this);
        return spr;
    }

    public Object createBean(SpreadsheetResult spreadsheetResult,
                             SpreadsheetResultBeanPropertyNamingStrategy spreadsheetResultBeanPropertyNamingStrategy) {
        Class<?> clazz = getBeanClass();
        return createBean(clazz, spreadsheetResult, spreadsheetResultBeanPropertyNamingStrategy);
    }

    public static Object createBean(Class<?> clazz, SpreadsheetResult spreadsheetResult, SpreadsheetResultBeanPropertyNamingStrategy namingStrategy) {
        try {
            return VALUE_OF.get(clazz)
                    .invoke(null, spreadsheetResult, new BeanValueConvertor(spreadsheetResult, namingStrategy));
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The {@code valueOf} method of each bean class, looked up once. */
    private static final ClassValue<Method> VALUE_OF = new ClassValue<>() {
        @Override
        protected Method computeValue(Class<?> type) {
            try {
                return type.getMethod("valueOf", SpreadsheetResult.class, BiFunction.class);
            } catch (NoSuchMethodException e) {
                throw new IllegalStateException(e);
            }
        }
    };

    /** The cells a bean class has properties for: the type of the property by the name of its cell. */
    private static final ClassValue<Map<String, Class<?>>> BEAN_CELLS = new ClassValue<>() {
        @Override
        protected Map<String, Class<?>> computeValue(Class<?> type) {
            var cells = new HashMap<String, Class<?>>();
            for (var method : type.getMethods()) {
                var cell = method.getAnnotation(SpreadsheetCell.class);
                if (cell != null && method.getParameterCount() == 0) {
                    cells.put(cell.cell(), method.getReturnType());
                }
            }
            return cells;
        }
    };

    /**
     * Gathers the values of a bean: the converted values of the cells of a spreadsheet result that the bean class has
     * properties for, by the names of the cells. The {@code valueOf} method of a generated bean class calls it.
     *
     * <p>A cell without a value has no entry. The work grows with the cells of the result, not with the properties
     * of the bean: the bean of any spreadsheet result has a property for every cell of every spreadsheet of a module,
     * and a result has the cells of one of them.
     *
     * @param converter converts a value of a cell to the type of its property
     */
    public static HashMap<String, Object> beanValues(SpreadsheetResult result,
                                                     Class<?> beanClass,
                                                     BiFunction<Object, Class<?>, Object> converter) {
        var cells = BEAN_CELLS.get(beanClass);
        var coordinates = result.fieldsCoordinates();
        var values = HashMap.<String, Object>newHashMap(Math.min(cells.size(), coordinates.size()));
        coordinates.forEach((name, point) -> {
            var type = cells.get(name);
            var value = type == null ? null : converter.apply(result.getModelValue(point), type);
            if (value != null) {
                values.put(name, value);
            }
        });
        return values;
    }

    /**
     * Converts the values of a spreadsheet result to the types of the bean properties.
     */
    @RequiredArgsConstructor
    private static final class BeanValueConvertor implements BiFunction<Object, Class<?>, Object> {

        private final SpreadsheetResult spreadsheetResult;
        private final SpreadsheetResultBeanPropertyNamingStrategy namingStrategy;

        @Override
        public Object apply(Object v, Class<?> toClass) {
            if (v == null) {
                // Only a primitive has a value for nothing; the type of any other class is not looked up
                return toClass.isPrimitive() ? JavaOpenClass.getOpenClass(toClass).nullObject() : null;
            }
            var fromClass = v.getClass();
            if (toClass.equals(Object.class) && v instanceof SpreadsheetResult sr) {
                var customClass = sr.getCustomSpreadsheetResultOpenClass();
                if (customClass != null) {
                    return customClass.createBean(sr, namingStrategy);
                }
            }

            if (isSpreadsheetResultArrayToObject(fromClass, toClass)) {
                // Optimized case for SpreadsheetResult[][][]...
                return ArrayUtils.convert(v, x -> apply(x, Object.class));
            }
            if (v instanceof SpreadsheetResult result
                    && toClass.isAnnotationPresent(SpreadsheetResultBeanClass.class)) {
                return createBean(toClass, result, namingStrategy);
            }
            if (v instanceof Collection<?> collection) {
                return convertCollection(collection);
            }
            if (v instanceof Map<?, ?> map) {
                return convertMap(map);
            }
            if (ClassUtils.isAssignable(fromClass, toClass)) {
                // Optimization for the trivial case without type conversion
                return v;
            }

            if (toClass.isArray()) {
                return convertToArray(v, toClass.getComponentType());
            }

            var cast = findImplicitCast(fromClass, toClass);
            if (cast != null) {
                // Embedded conversion
                return cast.convert(v);
            }

            // Fallback to old implementation.
            return SpreadsheetResult.convertSpreadsheetResult(v, toClass, null, namingStrategy);
        }

        /**
         * Checks whether an array of spreadsheet results is converted to {@code Object} or to an array of it.
         */
        private static boolean isSpreadsheetResultArrayToObject(Class<?> fromClass, Class<?> toClass) {
            var toComponentType = toClass;
            while (toComponentType.isArray()) {
                toComponentType = toComponentType.getComponentType();
            }
            if (toComponentType.equals(Object.class) && fromClass.isArray()) {
                var fromComponentType = fromClass;
                while (fromComponentType.isArray()) {
                    fromComponentType = fromComponentType.getComponentType();
                }
                return SpreadsheetResult.class.isAssignableFrom(fromComponentType);
            }
            return false;
        }

        private Object convertCollection(Collection<?> collection) {
            try {
                Collection<Object> newCollection = collection.getClass().getDeclaredConstructor().newInstance();
                for (var o : collection) {
                    newCollection.add(apply(o, Object.class));
                }
                return newCollection;
            } catch (InstantiationException | IllegalAccessException | NoSuchMethodException
                    | InvocationTargetException e) {
                return collection;
            }
        }

        private Object convertMap(Map<?, ?> map) {
            try {
                Map<Object, Object> newCollection = map.getClass().getDeclaredConstructor().newInstance();
                for (var o : map.entrySet()) {
                    newCollection.put(apply(o.getKey(), Object.class), apply(o.getValue(), Object.class));
                }
                return newCollection;
            } catch (InstantiationException | IllegalAccessException | NoSuchMethodException
                    | InvocationTargetException e) {
                return map;
            }
        }

        private Object convertToArray(Object v, Class<?> componentType) {
            if (v.getClass().isArray()) {
                var len = Array.getLength(v);
                var array = Array.newInstance(componentType, len);
                for (var i = 0; i < len; i++) {
                    ArrayElements.set(array, i, apply(ArrayElements.get(v, i), componentType));
                }
                return array;
            }
            var array = Array.newInstance(componentType, 1);
            ArrayElements.set(array, 0, apply(v, componentType));
            return array;
        }

        /**
         * Finds an implicit cast in the module of the converted spreadsheet result.
         */
        private IOpenCast findImplicitCast(Class<?> fromClass, Class<?> toClass) {
            var openClass = spreadsheetResult.getCustomSpreadsheetResultOpenClass();
            if (openClass != null) {
                var resultModule = openClass.getModule();
                if (resultModule != null) {
                    var cast = resultModule.getObjectToDataOpenCastConvertor().getConvertor(fromClass, toClass);
                    if (cast != null && cast.isImplicit()) {
                        return cast;
                    }
                }
            }
            return null;
        }
    }

    public boolean isBeanClassInitialized() {
        return beanClass.get() != null;
    }

    public Class<?> getBeanClass() {
        var type = beanClass.get();
        if (type == null) {
            synchronized (this) {
                type = beanClass.get();
                if (type == null) {
                    try {
                        generateBeanClass();
                        type = getModule().getClassGenerationClassLoader().loadClass(getBeanClassName());
                        beanClass.set(type);
                    } catch (Exception | LinkageError e) {
                        throw new IllegalStateException(
                                "Failed to create bean class for '%s' spreadsheet result.".formatted(getName()),
                                e);
                    }
                }
            }
        }
        return type;
    }

    protected void generateBeanClass() {
        if (generatedBean.get() == null) {
            synchronized (this) {
                if (generatedBean.get() == null && !initializing) {
                    try {
                        initializing = true;
                        var names = new BeanNames();
                        @SuppressWarnings("unchecked")
                        List<IOpenField>[][] used = new List[rowNames.length][columnNames.length];
                        var fieldsMap = new HashMap<String, List<IOpenField>>();
                        List<Pair<Point, IOpenField>> fields = getListOfFields();
                        var cache = new IdentityHashMap<ModuleOpenClass, IdentityHashMap<ModuleOpenClass, Boolean>>();
                        var beanFields = new ArrayList<FieldDescription>();
                        addFieldsToJavaClassBuilder(beanFields, fields, used, names, true, fieldsMap, cache);
                        addFieldsToJavaClassBuilder(beanFields, fields, used, names, false, fieldsMap, cache);

                        final var className = getBeanClassName();
                        var bc = generateBytecode(className, beanFields);
                        bc.forEach(getModule().getClassGenerationClassLoader()::addGeneratedClass);

                        generatedBean.set(new GeneratedBean(getModule().isGeneratedBytecodeKept() ? bc : null,
                                Collections.unmodifiableMap(fieldsMap),
                                Collections.unmodifiableMap(names.xmlNames)));
                    } finally {
                        initializing = false;
                    }
                }
            }
        }
    }

    /**
     * Generates the bytecode of the bean class, and of the interfaces that declare its properties when they do not
     * fit one class.
     *
     * @return the bytecode of each class by its name, the bean class last
     */
    protected SequencedMap<String, byte[]> generateBytecode(String beanClassName, List<FieldDescription> beanFields) {
        return SpreadsheetResultBeanByteCodeGenerator.byteCode(beanClassName, beanFields, UnaryOperator.identity());
    }

    private List<Pair<Point, IOpenField>> getListOfFields() {
        return getFields().stream()
                .map(e -> Pair.of(fieldsCoordinates().get(e.getName()), e))
                .sorted(COMP)
                .toList();
    }

    public Map<String, List<IOpenField>> getBeanFieldsMap() {
        return generatedBean().getFieldsMap();
    }

    public Map<String, String> getXmlNamesMap() {
        return generatedBean().getXmlNames();
    }

    private GeneratedBean generatedBean() {
        var bean = generatedBean.get();
        if (bean == null) {
            generateBeanClass();
            bean = generatedBean.get();
        }
        if (bean == null) {
            throw new IllegalStateException(
                    "The bean class of '%s' spreadsheet result is not generated yet.".formatted(getName()));
        }
        return bean;
    }

    private static final Comparator<Pair<Point, IOpenField>> COMP = Comparator.comparing(Pair::getLeft,
            Comparator.nullsLast(Comparator.comparingInt(Point::getRow).thenComparingInt(Point::getColumn)));

    public boolean isExternalCustomSpreadsheetResultOpenClass(
            CustomSpreadsheetResultOpenClass customSpreadsheetResultOpenClass,
            IdentityHashMap<ModuleOpenClass, IdentityHashMap<ModuleOpenClass, Boolean>> cache) {
        return !getModule().isDependencyModule(customSpreadsheetResultOpenClass.getModule(), cache);
    }

    public boolean isExternalSpreadsheetResultOpenClass(SpreadsheetResultOpenClass spreadsheetResultOpenClass,
                                                        IdentityHashMap<ModuleOpenClass, IdentityHashMap<ModuleOpenClass, Boolean>> cache) {
        return !getModule().isDependencyModule(spreadsheetResultOpenClass.getModule(), cache);
    }

    private void addFieldsToJavaClassBuilder(List<FieldDescription> beanFields,
                                             List<Pair<Point, IOpenField>> fields,
                                             List<IOpenField>[][] used,
                                             BeanNames usedNames,
                                             boolean addFieldNameWithCollisions,
                                             Map<String, List<IOpenField>> beanFieldsMap,
                                             IdentityHashMap<ModuleOpenClass, IdentityHashMap<ModuleOpenClass, Boolean>> cache) {
        for (Pair<Point, IOpenField> pair : fields.stream().filter(e -> e.getLeft() != null).toList()) {
            var point = pair.getLeft();
            var row = point.getRow();
            var column = point.getColumn();
            var rowName = rowNamesForResultModel[row];
            var columnName = columnNamesForResultModel[column];
            if (rowName != null && columnName != null) {
                if (used[row][column] == null) {
                    addBeanField(beanFields,
                            pair,
                            used,
                            usedNames,
                            addFieldNameWithCollisions,
                            beanFieldsMap,
                            cache);
                } else {
                    addUsedField(used[row][column], pair.getRight());
                }
            }
        }
    }

    /**
     * Adds a bean property for the field of a cell. A field of a void type is skipped.
     *
     * <p>When the property name or the XML name is used already, the property is skipped, or it is added under unique
     * names if collisions are allowed.
     */
    private void addBeanField(List<FieldDescription> beanFields,
                              Pair<Point, IOpenField> pair,
                              List<IOpenField>[][] used,
                              BeanNames usedNames,
                              boolean addFieldNameWithCollisions,
                              Map<String, List<IOpenField>> beanFieldsMap,
                              IdentityHashMap<ModuleOpenClass, IdentityHashMap<ModuleOpenClass, Boolean>> cache) {
        var point = pair.getLeft();
        var namedField = toNamedField(pair);
        var field = namedField.field();
        var fieldName = namedField.fieldName();
        var xmlName = namedField.xmlName();
        String typeName;
        var t = field.getType();
        var dim = 0;
        while (t.isArray()) {
            dim++;
            t = t.getComponentClass();
        }
        if (t instanceof CustomSpreadsheetResultOpenClass || t instanceof SpreadsheetResultOpenClass
                || t instanceof AnySpreadsheetResultOpenClass) {
            typeName = getSpreadsheetResultBeanClassName(t, cache) + "[]".repeat(dim);
        } else if (JavaOpenClass.VOID.equals(t) || JavaOpenClass.CLS_VOID.equals(t) || NullOpenClass.the
                .equals(t) || JavaOpenClass.getOpenClass(VOID.class).equals(t)) {
            return; // IGNORE VOID FIELDS
        } else {
            typeName = getJavaTypeName(field.getType().getInstanceClass());
        }

        fieldName = ClassUtils.decapitalize(fieldName);
        if (!usedNames.hasName(fieldName) && !usedNames.hasXmlName(xmlName) || addFieldNameWithCollisions) {
            if (usedNames.hasName(fieldName) || usedNames.hasXmlName(xmlName)) {
                fieldName = uniqueName(fieldName, usedNames::hasName);
                xmlName = uniqueName(xmlName, usedNames::hasXmlName);
            }

            var fieldDescription = createFieldDescription(typeName, point, field);
            beanFields.add(fieldDescription);
            beanFieldsMap.put(fieldName, fillUsed(used, point, field));
            usedNames.add(fieldName, xmlName);
        }
    }

    /**
     * The property names of a bean with their XML names. Tells whether an XML name is used without a look at every
     * property.
     */
    private static final class BeanNames {
        private final Map<String, String> xmlNames = new TreeMap<>(FIELD_COMPARATOR);
        private final Set<String> usedXmlNames = new HashSet<>();

        boolean hasName(String name) {
            return xmlNames.containsKey(name);
        }

        boolean hasXmlName(String xmlName) {
            return usedXmlNames.contains(xmlName);
        }

        void add(String name, String xmlName) {
            xmlNames.put(name, xmlName);
            usedXmlNames.add(xmlName);
        }
    }

    /**
     * The field of a cell with the property name and the XML name of the bean property for it.
     */
    private record NamedField(IOpenField field, String fieldName, String xmlName) {
    }

    /**
     * Names the bean property of a cell by its row, by its column, or by both, and finds the field referenced by
     * these names. The field of the cell is used when no such field exists.
     */
    private NamedField toNamedField(Pair<Point, IOpenField> pair) {
        var point = pair.getLeft();
        var rowName = rowNamesForResultModel[point.getRow()];
        var columnName = columnNamesForResultModel[point.getColumn()];
        String fieldName;
        String xmlName;
        IOpenField field;
        if (simpleRefByRow || StringUtils.isBlank(columnName)) {
            fieldName = rowName;
            xmlName = rowName;
            field = getField(createFieldName(null, rowName));
        } else if (simpleRefByColumn || StringUtils.isBlank(rowName)) {
            fieldName = columnName;
            xmlName = columnName;
            field = getField(createFieldName(columnName, null));
        } else {
            fieldName = columnName + StringUtils.capitalize(rowName);
            xmlName = columnName + "_" + rowName;
            field = getField(createFieldName(columnName, rowName));
        }
        if (field == null) {
            field = pair.getRight();
        }
        if (StringUtils.isBlank(fieldName)) {
            fieldName = "_";
            xmlName = "_";
        }
        return new NamedField(field, fieldName, xmlName);
    }

    /**
     * Returns the bean class name of a spreadsheet result type and generates that bean class. The class loader of an
     * external module is added to the class loader of this module.
     */
    private String getSpreadsheetResultBeanClassName(
            IOpenClass t,
            IdentityHashMap<ModuleOpenClass, IdentityHashMap<ModuleOpenClass, Boolean>> cache) {
        String fieldClsName;
        XlsModuleOpenClass additionalClassGenerationClassloaderModule = null;
        switch (t) {
            case CustomSpreadsheetResultOpenClass csroc -> {
                var externalCustomSpreadsheetResultOpenClass = isExternalCustomSpreadsheetResultOpenClass(
                        csroc,
                        cache);
                if (externalCustomSpreadsheetResultOpenClass) {
                    additionalClassGenerationClassloaderModule = csroc.getModule();
                }
                fieldClsName = csroc.getBeanClassName();
                csroc.generateBeanClass();
            }
            case SpreadsheetResultOpenClass spreadsheetResultOpenClass -> {
                final var externalSpreadsheetResultOpenClass = isExternalSpreadsheetResultOpenClass(
                        spreadsheetResultOpenClass,
                        cache);
                XlsModuleOpenClass m = externalSpreadsheetResultOpenClass ? spreadsheetResultOpenClass
                        .getModule() : getModule();
                if (externalSpreadsheetResultOpenClass) {
                    additionalClassGenerationClassloaderModule = spreadsheetResultOpenClass.getModule();
                }
                fieldClsName = m.getGlobalTableProperties()
                        .getSpreadsheetResultPackage() + ".AnySpreadsheetResult";
                m.getSpreadsheetResultOpenClassWithResolvedFieldTypes()
                        .toCustomSpreadsheetResultOpenClass()
                        .generateBeanClass();
            }
            case null, default -> fieldClsName = Map.class.getCanonicalName();
        }
        if (additionalClassGenerationClassloaderModule != null) {
            getModule().getClassGenerationClassLoader()
                    .addClassLoader(
                            additionalClassGenerationClassloaderModule.getClassGenerationClassLoader());
        }
        return fieldClsName;
    }

    private static String getJavaTypeName(Class<?> instanceClass) {
        if (instanceClass.isPrimitive()) {
            return ClassUtils.primitiveToWrapper(instanceClass).getName();
        }
        return instanceClass.getCanonicalName();
    }

    /**
     * Returns the name, or the name followed by the smallest number starting from 1 that makes it unused.
     */
    static String uniqueName(String name, Predicate<String> isUsed) {
        var newName = name;
        var i = 1;
        while (isUsed.test(newName)) {
            newName = name + i;
            i++;
        }
        return newName;
    }

    private FieldDescription createFieldDescription(String typeName, Point point, IOpenField field) {
        var row = point.getRow();
        var column = point.getColumn();
        return new FieldDescription(typeName,
                simpleRefByRow || !simpleRefByColumn ? rowNames[row] : null,
                simpleRefByRow ? null : columnNames[column],
                descriptions[row][column],
                DomainOpenClass.vocabularyValues(field.getType()));
    }

    private static void addUsedField(List<IOpenField> usedFields, IOpenField field) {
        for (IOpenField openField : usedFields) { // Do not add the same twice
            if (openField.getName().equals(field.getName())) {
                return;
            }
        }
        usedFields.add(field);
    }

    private List<IOpenField> fillUsed(List<IOpenField>[][] used, Point point, IOpenField field) {
        var fields = new ArrayList<IOpenField>();
        fields.add(field);
        if (simpleRefByRow) {
            Arrays.fill(used[point.getRow()], fields);
        } else if (simpleRefByColumn) {
            for (var w = 0; w < used.length; w++) {
                used[w][point.getColumn()] = fields;
            }
        } else {
            used[point.getRow()][point.getColumn()] = fields;
        }
        return fields;
    }

    protected String spreadsheetResultNameToBeanName(String name) {
        if (name.startsWith(Spreadsheet.SPREADSHEETRESULT_TYPE_PREFIX)) {
            if (name.length() > Spreadsheet.SPREADSHEETRESULT_TYPE_PREFIX.length()) {
                name = name.substring(Spreadsheet.SPREADSHEETRESULT_TYPE_PREFIX.length());
            }
            String firstLetterUppercaseName = StringUtils.capitalize(name);
            if (getModule().findType(Spreadsheet.SPREADSHEETRESULT_TYPE_PREFIX + firstLetterUppercaseName) == null) {
                name = firstLetterUppercaseName;
            }
        }
        return name;
    }

    protected String getBeanClassName() {
        if (beanClassName == null) {
            synchronized (this) {
                if (beanClassName == null) {
                    var name = spreadsheetResultNameToBeanName(getName());
                    beanClassName = getModule().getGlobalTableProperties().getSpreadsheetResultPackage() + "." + name;
                }
            }
        }
        return beanClassName;
    }

    public SpreadsheetResult createSpreadsheetResult(Object bean,
                                                     Map<Class<?>, CustomSpreadsheetResultOpenClass> mapClassToSpr) {
        var spreadsheetResult = (SpreadsheetResult) newInstance(null);
        for (Map.Entry<String, List<IOpenField>> cell : getBeanFieldsMap().entrySet()) {
            var fieldName = cell.getKey();
            Object v;
            try {
                v = ClassUtils.get(bean, fieldName);
            } catch (Exception e) {
                log.debug("Ignored error: ", e);
                continue;
            }
            Object cv = SpreadsheetResult.convertBeansToSpreadsheetResults(v, mapClassToSpr);
            var openField = cell.getValue().getFirst();
            openField.set(spreadsheetResult, cv, null);
        }
        return spreadsheetResult;
    }

    @Override
    protected Map<MethodKey, IOpenMethod> initConstructorMap() {
        Map<MethodKey, IOpenMethod> constructorMap = super.initConstructorMap();
        var spreadsheetResultConstructorMap = new HashMap<MethodKey, IOpenMethod>();
        for (Map.Entry<MethodKey, IOpenMethod> entry : constructorMap.entrySet()) {
            var constructor = new CustomSpreadsheetResultConstructor(entry.getValue(), this);
            spreadsheetResultConstructorMap.put(new MethodKey(constructor), constructor);
        }
        return spreadsheetResultConstructorMap;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        if (!super.equals(o)) {
            return false;
        }

        var that = (CustomSpreadsheetResultOpenClass) o;

        return Objects.equals(module, that.module) && Objects.equals(getName(), that.getName());
    }

    @Override
    public int hashCode() {
        var result = super.hashCode();
        return 31 * result + (module != null ? module.hashCode() : 0);
    }
}
