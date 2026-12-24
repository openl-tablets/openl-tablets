package org.openl.rules.validation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.rules.method.ExecutableRulesMethod;
import org.openl.rules.method.ITablePropertiesMethod;
import org.openl.rules.table.properties.ITableProperties;
import org.openl.types.IOpenClass;
import org.openl.types.IOpenMethod;
import org.openl.validation.ValidationResult;

/**
 * Checks that no two active tables of a module give the same value to a property, such as {@code id}.
 *
 * <p>Rule, Test and Run tables are checked together.
 */
@RequiredArgsConstructor
public class UniquePropertyValueValidator extends TablesValidator {

    private final String propertyName;

    @Override
    public ValidationResult validateTables(TableSyntaxNode[] tableSyntaxNodes, IOpenClass openClass) {
        var values = new HashMap<Object, Set<IOpenMethod>>();
        for (IOpenMethod method : OpenMethodDispatcherHelper.extractMethods(openClass)) {
            var properties = activePropertiesOf(method);
            var value = properties == null ? null : properties.getPropertyValue(propertyName);
            if (value != null) {
                values.computeIfAbsent(value, k -> new HashSet<>()).add(method);
            }
        }

        var messages = new ArrayList<OpenLMessage>();
        var errorSeverity = ValidationUtils.severityOf(propertyName, Severity.WARN);
        values.forEach((value, methods) -> {
            if (methods.size() > 1) {
                for (IOpenMethod method : methods) {
                    messages.add(ValidationUtils.messageOf(
                            "Found non-unique value '%s' for table property '%s'.".formatted(value, propertyName),
                            errorSeverity,
                            ValidationUtils.propertyCellOf(tableOf(method), propertyName)));
                }
            }
        });
        return ValidationUtils.withMessages(messages);
    }

    /**
     * The properties of the table of a rule or of a test, or {@code null} for a table that is not checked: an
     * inactive one, the method that calls a rule by its id, or a method no table defines.
     */
    private static @Nullable ITableProperties activePropertiesOf(IOpenMethod method) {
        if (!(method instanceof ITablePropertiesMethod table)
                || method instanceof ExecutableRulesMethod rule && rule.isAlias()) {
            return null;
        }
        var properties = table.getMethodProperties();
        // a table that does not mention the property is active
        return properties == null || Boolean.FALSE.equals(properties.getActive()) ? null : properties;
    }

    private static @Nullable TableSyntaxNode tableOf(IOpenMethod method) {
        return method.getInfo().getSyntaxNode() instanceof TableSyntaxNode table ? table : null;
    }
}
