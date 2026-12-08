package org.openl.rules.table.properties.expressions.match;

import java.util.Locale;

import lombok.Getter;

import org.openl.exception.OpenLRuntimeException;
import org.openl.util.StringUtils;

/**
 * The expression that matches a dimensional property with an attribute of the runtime context.
 *
 * <p>
 * It is written as {@code <operationName>(<contextAttribute>)}, for example {@code le(currentDate)}. The operation
 * name is one of {@code LT}, {@code LE}, {@code GT}, {@code GE}, {@code EQ} and {@code CONTAINS}, in any case.
 */
@Getter
public class MatchingExpression {

    private final String matchExpressionStr;
    private final String operationName;
    private final String contextAttribute;
    private final String operation;

    public MatchingExpression(String matchExpressionStr) {
        if (StringUtils.isEmpty(matchExpressionStr)) {
            throw new OpenLRuntimeException("Matching expression string is null.");
        }
        var openBracketIndex = matchExpressionStr.indexOf('(');
        var closeBracketIndex = matchExpressionStr.lastIndexOf(')');
        if (openBracketIndex < 0 || closeBracketIndex < 0) {
            throw new OpenLRuntimeException("Matching expression string is not valid.");
        }
        this.matchExpressionStr = matchExpressionStr;
        this.operationName = matchExpressionStr.substring(0, openBracketIndex).toUpperCase(Locale.ROOT);
        this.contextAttribute = matchExpressionStr.substring(openBracketIndex + 1, closeBracketIndex);
        if (operationName.isEmpty() || contextAttribute.isEmpty()) {
            throw new OpenLRuntimeException(
                    "Wrong matching expression format. Expected: <operationName>(<contextAttribute>) or MAX|MIN(LE|GE(<contextAttribute>))");
        }
        this.operation = switch (operationName) {
            case "LT" -> "<";
            case "LE" -> "<=";
            case "GT", "GE" -> ">=";
            case "EQ", "CONTAINS" -> "==";
            default -> throw new OpenLRuntimeException(
                    "Unknown match expression operation '%s'.".formatted(operationName));
        };
    }

    /**
     * Returns the code that compares the parameter with the context attribute, or {@code null} for an empty
     * parameter.
     */
    public String getCodeExpression(String param) {
        return StringUtils.isNotEmpty(param) ? param + ' ' + operation + ' ' + contextAttribute : null;
    }

}
