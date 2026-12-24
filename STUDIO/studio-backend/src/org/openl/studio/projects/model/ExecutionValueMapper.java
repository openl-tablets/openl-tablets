package org.openl.studio.projects.model;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.victools.jsonschema.generator.SchemaGenerator;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.base.INamedThing;
import org.openl.rules.calc.Spreadsheet;
import org.openl.rules.calc.SpreadsheetResult;
import org.openl.rules.calc.SpreadsheetResultBeanPropertyNamingStrategy;
import org.openl.rules.calc.element.SpreadsheetCell;
import org.openl.rules.table.formatters.FormattersManager;
import org.openl.rules.testmethod.ParameterWithValueDeclaration;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.studio.common.utils.SpreadsheetResultBean;
import org.openl.studio.config.SafeSchemaGenerator;
import org.openl.studio.projects.model.SpreadsheetResultView.CellPosition;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.types.impl.DomainOpenClass;
import org.openl.util.OpenClassUtils;

/**
 * Writes the values of a run or a test the way OpenL Rule Services publishes them.
 *
 * <p>A spreadsheet result carries no properties of its own to read or write, so it travels as the bean class OpenL
 * generates for the spreadsheet. Written as it stands it comes out as the engine's internal row and column tables,
 * which no client can read back.
 *
 * <p>A value of any other type is written as it stands.
 */
@RequiredArgsConstructor
public class ExecutionValueMapper {

    private final ObjectMapper objectMapper;
    private final SchemaGenerator schemaGenerator;
    private final @Nullable SpreadsheetResultBeanPropertyNamingStrategy sprNamingStrategy;
    /** The schemas already described: a summary describes the same parameter type once per test unit. */
    private final Map<IOpenClass, ObjectNode> schemas = new IdentityHashMap<>();

    /**
     * Converts a value to the shape it is published in.
     *
     * <p>Use it when the declared type of the value is unknown, such as for the result of a run or for the value of
     * a test assertion. The spreadsheet a result belongs to is then read from the result itself.
     *
     * @param value value to publish
     * @return the published value, or {@code null} when there is no value
     */
    public @Nullable Object convert(@Nullable Object value) {
        return SpreadsheetResult.convertSpreadsheetResult(value, sprNamingStrategy);
    }

    /**
     * Writes a value already converted by {@link #convert(Object)}.
     *
     * <p>A value that is absent is left out rather than written as {@code null}.
     *
     * @param convertedValue published value
     * @return the written value, or {@code null} when there is no value
     */
    public @Nullable JsonNode writeConverted(@Nullable Object convertedValue) {
        return convertedValue == null ? null : objectMapper.valueToTree(convertedValue);
    }

    /**
     * Describes a value already converted by {@link #convert(Object)}.
     *
     * <p>The schema describes the class the value is written as, so that every property of the written value is
     * described by the schema.
     *
     * @param convertedValue published value
     * @return the schema of the value, or {@code null} when there is no value or the schema cannot be generated
     */
    public @Nullable ObjectNode schemaOf(@Nullable Object convertedValue) {
        return convertedValue == null ? null : SafeSchemaGenerator.generate(schemaGenerator, convertedValue.getClass());
    }

    /**
     * Lays a spreadsheet result out the way its spreadsheet is written.
     *
     * <p>Use it for a value whose declared type is unknown, next to {@link #convert(Object)}. Every cell is
     * written the same way the value itself is, so a client shows the same values in the grid and in the tree.
     *
     * <p>The cells left empty in the table are listed when the executed method calculated the result itself. A result
     * the method took from another table lists none.
     *
     * @param value  value to lay out
     * @param method executed method that returned the value
     * @return the layout of the value, or {@code null} when the value is not a spreadsheet result
     */
    public @Nullable SpreadsheetResultView spreadsheetOf(@Nullable Object value, IOpenMethod method) {
        if (!(value instanceof SpreadsheetResult spreadsheet) || spreadsheet.getRowNames() == null
                || spreadsheet.getColumnNames() == null || spreadsheet.getResults() == null) {
            return null;
        }
        var columns = Arrays.stream(spreadsheet.getColumnNames()).toList();
        var rows = Arrays.stream(spreadsheet.getRowNames()).toList();
        var cells = IntStream.range(0, rows.size())
                .mapToObj(row -> IntStream.range(0, columns.size())
                        .mapToObj(column -> writeConverted(convert(spreadsheet.getValue(row, column))))
                        .toList())
                .toList();
        return new SpreadsheetResultView(columns, rows, cells, emptyCellsOf(spreadsheet, method));
    }

    private static List<CellPosition> emptyCellsOf(SpreadsheetResult result, IOpenMethod method) {
        // With a runtime context the versions of a table are executed through their dispatcher.
        var versions = method instanceof OpenMethodDispatcher dispatcher ? dispatcher.getCandidates() : List.of(method);
        return versions.stream()
                .filter(Spreadsheet.class::isInstance)
                .map(Spreadsheet.class::cast)
                .filter(spreadsheet -> spreadsheet.isResultOwner(result))
                .findFirst()
                .map(spreadsheet -> emptyCellsOf(spreadsheet.getCells()))
                .orElseGet(List::of);
    }

    private static List<CellPosition> emptyCellsOf(SpreadsheetCell[][] cells) {
        return IntStream.range(0, cells.length)
                .boxed()
                .flatMap(row -> IntStream.range(0, cells[row].length)
                        .filter(column -> isBlank(cells[row][column]))
                        .mapToObj(column -> new CellPosition(row, column)))
                .toList();
    }

    /** A cell left empty in a column of a primitive type holds the default of that type, so it is not blank. */
    private static boolean isBlank(SpreadsheetCell cell) {
        return cell.isEmpty() && !cell.isDefaultPrimitiveCell();
    }

    /**
     * Writes an execution parameter together with the schema describing it.
     *
     * <p>A parameter declares its type, so the spreadsheet a value belongs to is read from the declaration and both
     * the value and the schema follow the bean class of that spreadsheet.
     *
     * @param param       parameter to write
     * @param description display name of the parameter
     * @return the written parameter
     */
    public ParameterValue writeParameter(ParameterWithValueDeclaration param, @Nullable String description) {
        return writeParameter(param, description, true);
    }

    /**
     * Writes an execution parameter, with or without the schema describing it.
     *
     * <p>A value that is only shown, never edited, is written without the schema.
     *
     * @param param         parameter to write
     * @param description   display name of the parameter
     * @param includeSchema whether to describe the parameter type
     * @return the written parameter
     */
    public ParameterValue writeParameter(ParameterWithValueDeclaration param,
                                         @Nullable String description,
                                         boolean includeSchema) {
        var spreadsheetResult = SpreadsheetResultBean.of(param.getType());
        var value = spreadsheetResult == null
                ? param.getValue()
                : SpreadsheetResult.convertSpreadsheetResult(param.getValue(), spreadsheetResult.beanClass(),
                        param.getType(), sprNamingStrategy);
        return ParameterValue.builder()
                .name(param.getName())
                .value(objectMapper.valueToTree(value))
                .schema(includeSchema ? schemaOfType(param.getType()) : null)
                .description(description)
                .build();
    }

    /**
     * Writes an execution parameter for a list of values.
     *
     * <p>A value the object mapper writes plain, such as a number, a date or text, is written as it stands. A value
     * that opens into lines - a bean, a spreadsheet result, an array, a collection, a map - is written as a lazy
     * reference without the value, the way the trace publishes the values of a frame. The reference names the type
     * of the value and the key the value is referred to by in a data table, so that the cases of a test table are
     * told apart before any of them is opened. {@link ExecutionValueLevels} reads such a value a level at a time.
     *
     * <p>The reference carries no id. A client addresses the value by the parameter name within its case.
     *
     * @param param       parameter to write
     * @param description display name of the parameter
     * @return the written parameter, or its lazy reference
     */
    public ParameterValue writeParameterLazily(ParameterWithValueDeclaration param, @Nullable String description) {
        if (!ExecutionValueLevels.opensIntoLines(objectMapper, param.getValue())) {
            return ParameterValue.builder()
                    .name(param.getName())
                    .value(ExecutionValueLevels.plain(objectMapper, param.getValue()))
                    .description(description)
                    .lazy(false)
                    .build();
        }
        return ParameterValue.builder()
                .name(param.getName())
                .description(description)
                .lazy(true)
                .type(param.getType().getDisplayName(INamedThing.SHORT))
                .key(keyOf(param))
                .build();
    }

    /**
     * The key a value is referred to by, formatted for display.
     *
     * <p>A value a test case takes from a data table is referred to by the column the case names it by: the one
     * the reference points at, the table's primary key, or its first column. A value nothing refers to that way,
     * or whose key is itself a structure, has none.
     */
    public static @Nullable String keyOf(ParameterWithValueDeclaration param) {
        var keyField = param.getKeyField();
        if (keyField == null || param.getValue() == null || !keyField.getType().isSimple()) {
            return null;
        }
        try {
            var key = keyField.get(param.getValue(), null);
            return key == null ? null : FormattersManager.format(key);
        } catch (RuntimeException e) {
            // A key field the value cannot answer: the value reads by its type alone.
            return null;
        }
    }

    /**
     * Describes a declared parameter before it is executed.
     *
     * <p>The description carries the name of the parameter, the display name of its type, the schema of the
     * values it accepts and the value it starts with. The starting value holds the defaults the datatype declares,
     * or nothing when the type declares none.
     *
     * <p>A spreadsheet result parameter is described by the bean class OpenL Rule Services publishes for it. That
     * is the shape the run and trace APIs read back.
     *
     * @param name         name of the parameter
     * @param type         declared type of the parameter
     * @param defaultValue value the parameter starts with, or {@code null} when it starts unset
     * @return the described parameter
     */
    public ParameterValue describeParameter(String name, IOpenClass type, @Nullable Object defaultValue) {
        return writeParameter(new ParameterWithValueDeclaration(name, defaultValue, type),
                type.getDisplayName(INamedThing.SHORT), true);
    }

    /**
     * Describes the values a declared type accepts.
     *
     * <p>The schema describes the Java class the values are written as. A vocabulary datatype is written as its
     * base type, so the values it allows are added as the {@code enum} of the schema; an array of a vocabulary
     * restricts its elements, so the values go to the schema of the elements.
     */
    private @Nullable ObjectNode schemaOfType(IOpenClass type) {
        return schemas.computeIfAbsent(type, this::describe);
    }

    private @Nullable ObjectNode describe(IOpenClass type) {
        var spreadsheetResult = SpreadsheetResultBean.of(type);
        var schema = SafeSchemaGenerator.generate(schemaGenerator,
                spreadsheetResult != null ? spreadsheetResult.beanClass() : type.getInstanceClass());
        if (schema != null && type instanceof DomainOpenClass vocabulary) {
            var elements = schema;
            while (elements.get("items") instanceof ObjectNode items) {
                elements = items;
            }
            var values = elements.putArray("enum");
            var valueClass = OpenClassUtils.getRootComponentClass(vocabulary).getInstanceClass();
            for (var value : vocabulary.getDomain()) {
                values.add(valueOfType(value, valueClass));
            }
        }
        return schema;
    }

    /**
     * A value of a vocabulary as the type the schema names: a vocabulary of numbers can hold its values as the texts
     * of its cells, which the schema would otherwise list as strings beside {@code "type": "integer"}.
     */
    private JsonNode valueOfType(Object value, Class<?> type) {
        if (value instanceof String text && !type.isInstance(text)) {
            try {
                return objectMapper.valueToTree(objectMapper.convertValue(text, type));
            } catch (IllegalArgumentException e) {
                // A text the type cannot read stays a text
            }
        }
        return objectMapper.valueToTree(value);
    }
}
