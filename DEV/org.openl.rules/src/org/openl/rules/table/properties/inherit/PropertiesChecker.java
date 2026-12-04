package org.openl.rules.table.properties.inherit;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import org.openl.binding.IBindingContext;
import org.openl.message.OpenLMessagesUtils;
import org.openl.rules.lang.xls.XlsNodeTypes;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.table.ILogicalTable;
import org.openl.rules.table.openl.GridCellSourceCodeModule;
import org.openl.rules.table.properties.def.DefaultPropertyDefinitions;
import org.openl.rules.table.properties.def.PropertyDefinitions;
import org.openl.rules.table.properties.def.TablePropertyDefinition;
import org.openl.rules.table.properties.model.Dimension;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.ValueType;
import org.openl.syntax.ISyntaxNode;
import org.openl.syntax.exception.SyntaxNodeException;
import org.openl.syntax.exception.SyntaxNodeExceptionUtils;
import org.openl.syntax.impl.IdentifierNode;

/**
 * Class to check properties according to some situations.
 *
 * @author DLiauchuk
 */
@Slf4j
public final class PropertiesChecker {

    private PropertiesChecker() {
    }

    /**
     * We need to check loaded properties that all values are appropriate for this table. If there is any problem an
     * error should be thrown. Now we check 3 situations:<br>
     * 1) properties can be defined on TABLE level;<br>
     * 2) properties can be defined for current type of table; 3) deprecated properties;
     *
     * A deprecated property is reported on the cell that names it.
     *
     * @param propertyNamesToCheck properties names that are physically defined in table.
     * @param propertiesSection    rows of the table that define the properties, the name in the first column.
     */
    // Kept as an open refactoring task: it needs a design change beyond this cleanup.
    @SuppressWarnings("java:S1135")
    // TODO: Refactor with strategy pattern
    public static void checkProperties(IBindingContext bindingContext,
                                       Set<String> propertyNamesToCheck,
                                       TableSyntaxNode tableSyntaxNode,
                                       ILogicalTable propertiesSection,
                                       InheritanceLevel level,
                                       PropertyDefinitions definitions) {
        checkForErrors(bindingContext, propertyNamesToCheck, tableSyntaxNode, level, definitions);
        checkForDeprecation(bindingContext, propertyNamesToCheck, tableSyntaxNode, propertiesSection, definitions);
    }

    /**
     * Checks if properties can be defined for given type of table and for given inheritance level.
     */
    private static void checkForErrors(IBindingContext bindingContext,
                                       Set<String> propertyNamesToCheck,
                                       TableSyntaxNode tableSyntaxNode,
                                       InheritanceLevel level,
                                       PropertyDefinitions definitions) {
        var tableType = tableSyntaxNode.getType();
        String typeName = getTypeName(tableSyntaxNode);

        for (String propertyNameToCheck : propertyNamesToCheck) {
            if (!isPropertySuitableForTableType(definitions, propertyNameToCheck, tableType)) {
                var message = "Property '%s' cannot be defined in '%s' table."
                        .formatted(propertyNameToCheck, typeName);
                SyntaxNodeException error = SyntaxNodeExceptionUtils.createError(message, tableSyntaxNode);
                bindingContext.addError(error);
            } else if (level != null && !isPropertySuitableForLevel(definitions, level, propertyNameToCheck)) {
                var message = "Property '%s' cannot be defined on level '%s'.".formatted(
                        propertyNameToCheck,
                        level.getDisplayName());
                SyntaxNodeException error = SyntaxNodeExceptionUtils.createError(message, tableSyntaxNode);
                bindingContext.addError(error);
            }
        }
    }

    /**
     * Checks if properties were deprecated. A property of a dimension the project disabled is an error.
     */
    private static void checkForDeprecation(IBindingContext bindingContext,
                                            Set<String> propertyNamesToCheck,
                                            TableSyntaxNode tableSyntaxNode,
                                            ILogicalTable propertiesSection,
                                            PropertyDefinitions definitions) {
        for (String propertyNameToCheck : propertyNamesToCheck) {
            TablePropertyDefinition propertyDefinition = definitions.byName(propertyNameToCheck);
            if (propertyDefinition != null && TablePropertyDefinition.DISABLED
                    .equals(propertyDefinition.getDeprecation())) {
                var message = "Property '%s' is disabled in the project. Please remove it."
                        .formatted(propertyNameToCheck);
                bindingContext.addError(SyntaxNodeExceptionUtils.createError(message,
                        propertyNameNode(propertiesSection, propertyNameToCheck, tableSyntaxNode)));
            } else if (propertyDefinition != null && propertyDefinition.getDeprecation() != null && !propertyDefinition
                    .getDeprecation()
                    .isEmpty()) {
                var message = "Property '%s' was deprecated. Please remove it.".formatted(propertyNameToCheck);
                bindingContext.addMessage(OpenLMessagesUtils.newWarnMessage(message,
                        propertyNameNode(propertiesSection, propertyNameToCheck, tableSyntaxNode)));
            }
        }
    }

    /**
     * Checks the texts of the properties of a {@code String} dimension against its list of values and its pattern.
     * A text the dimension refuses is an error on the cell that names the property.
     *
     * <p>The error names the property and the text, then tells why: the list has no such code, or the text does not
     * match the pattern. A pattern is told by the message the project wrote, or by itself when it wrote none.
     *
     * <p>A dimension of the type {@code Enum} is not checked here: its type refuses a code out of the list.
     *
     * @param values            the values of the properties the table sets, by the names of the properties
     * @param propertiesSection rows of the table that define the properties, the name in the first column
     * @param model             the business properties of the project
     */
    public static void checkTexts(IBindingContext bindingContext,
                                  Map<String, Object> values,
                                  TableSyntaxNode tableSyntaxNode,
                                  ILogicalTable propertiesSection,
                                  PropertyModel model) {
        values.forEach((name, value) -> {
            var dimension = model.dimensionOf(name);
            if (dimension != null && dimension.type() == ValueType.STRING) {
                texts(value).forEach(text -> {
                    var hint = hint(dimension, text);
                    if (hint != null) {
                        bindingContext.addError(SyntaxNodeExceptionUtils.createError(
                            "Value '%s' of the property '%s' is not valid. %s".formatted(text, name, hint),
                            propertyNameNode(propertiesSection, name, tableSyntaxNode)));
                    }
                });
            }
        });
    }

    /** The texts a property holds: one text, or each text of a list. */
    private static Stream<String> texts(Object value) {
        return (value instanceof Object[] list ? Arrays.stream(list) : Stream.of(value))
            .filter(String.class::isInstance)
            .map(String.class::cast);
    }

    /** Tells why the dimension refuses a text, or {@code null} when it takes the text. */
    private static @Nullable String hint(Dimension dimension, String text) {
        var values = dimension.values();
        if (!values.isEmpty() && values.stream().noneMatch(value -> value.code().equals(text))) {
            return "Its list of values has no such code.";
        }
        if (dimension.pattern() == null || dimension.pattern().matcher(text).matches()) {
            return null;
        }
        return dimension.patternMessage() != null ? dimension.patternMessage()
                : "It does not match the pattern '%s'.".formatted(dimension.pattern());
    }

    /**
     * Finds the cell that names the property. The table itself stands in for a property the section does not list.
     */
    private static ISyntaxNode propertyNameNode(ILogicalTable propertiesSection,
                                                String propertyName,
                                                TableSyntaxNode tableSyntaxNode) {
        for (var row = 0; row < propertiesSection.getHeight(); row++) {
            if (propertyName.equals(propertiesSection.getCell(0, row).getStringValue())) {
                var nameCell = propertiesSection.getRow(row).getSource();
                return new IdentifierNode(null, null, propertyName, new GridCellSourceCodeModule(nameCell));
            }
        }
        return tableSyntaxNode;
    }

    /**
     * Checks if property with given name is suitable for given level. Checks according to the property definitions in
     * {@link DefaultPropertyDefinitions}.
     *
     * @param currentLevel current level of current property.
     * @param propertyName name of the property to check.
     * @return true if property with income name can be defined in income level.
     */
    public static boolean isPropertySuitableForLevel(InheritanceLevel currentLevel, String propertyName) {
        return isPropertySuitableForLevel(PropertyDefinitions.builtIn(), currentLevel, propertyName);
    }

    /** Checks if the property of a project can be defined on the level. */
    public static boolean isPropertySuitableForLevel(PropertyDefinitions definitions,
                                                     InheritanceLevel currentLevel,
                                                     String propertyName) {
        var result = false;
        TablePropertyDefinition propertyDefinition = definitions.byName(propertyName);
        if (propertyDefinition != null) {
            var inheritanceLevels = propertyDefinition.getInheritanceLevel();
            if (inheritanceLevels != null && inheritanceLevels.length > 0) {
                if (Arrays.asList(inheritanceLevels).contains(currentLevel)) {
                    result = true;
                }
            } else {
                log.debug("Inheritance levels were not defined for property with name [{}].", propertyName);
            }
        } else {
            log.debug("There is no such property in Definitions with name [{}].", propertyName);
        }
        return result;
    }

    /**
     * Checks if properties can be defined for given type of table.
     *
     * @return TRUE if given property can be set for given type of table.
     */
    public static boolean isPropertySuitableForTableType(String propertyName, String tableType) {
        return isPropertySuitableForTableType(PropertyDefinitions.builtIn(), propertyName, tableType);
    }

    /** Checks if the property of a project can be set for the type of table. */
    public static boolean isPropertySuitableForTableType(PropertyDefinitions definitions,
                                                         String propertyName,
                                                         String tableType) {
        var definition = definitions.byName(propertyName);
        XlsNodeTypes[] definitionTableTypes = definition == null || definition.getTableType() == null
                ? new XlsNodeTypes[0]
                : definition.getTableType();
        if (definitionTableTypes.length > 0) {
            for (XlsNodeTypes nodeType : definitionTableTypes) {
                if (nodeType.toString().equals(tableType)) {
                    // If type from property definition and current table type are equals. It means property is suitable
                    // for this kind of table.
                    return true;
                }
            }
        } else {
            // If definitionTableTypes is empty, it means that property is suitable for all kinds of tables.
            return true;
        }
        return false;
    }

    private static String getTypeName(TableSyntaxNode tableSyntaxNode) {
        return switch (tableSyntaxNode.getNodeType()) {
            case XLS_DT -> "Decision";
            case XLS_SPREADSHEET -> "Spreadsheet";
            case XLS_TBASIC -> "TBasic";
            case XLS_COLUMN_MATCH -> "Column Match";
            case XLS_METHOD -> "Method";
            case XLS_TEST_METHOD -> "Test";
            case XLS_RUN_METHOD -> "Run";
            case XLS_DATA -> "Data";
            case XLS_DATATYPE -> "Datatype";
            case XLS_OPENL -> "OpenL";
            case XLS_ENVIRONMENT -> "Environment";
            case XLS_CONSTANTS -> "Constants";
            case XLS_TABLEPART -> "TablePart";
            case XLS_OTHER -> "Other";
            case XLS_PROPERTIES -> "Properties";
            default -> tableSyntaxNode.getNodeType().name();
        };
    }
}
