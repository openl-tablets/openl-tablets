package org.openl.rules.serialization.spr;

import java.util.function.IntUnaryOperator;

import com.fasterxml.jackson.databind.PropertyNamingStrategy;
import com.fasterxml.jackson.databind.cfg.MapperConfig;
import com.fasterxml.jackson.databind.introspect.AnnotatedMember;
import com.fasterxml.jackson.databind.introspect.AnnotatedMethod;

import org.openl.rules.calc.SpreadsheetCell;
import org.openl.rules.calc.SpreadsheetResultBeanPropertyNamingStrategy;
import org.openl.util.JavaKeywordUtils;
import org.openl.util.StringUtils;

abstract class SpreadsheetResultBeanPropertyNamingStrategyBase extends PropertyNamingStrategy implements SpreadsheetResultBeanPropertyNamingStrategy {

    protected String toUpperCamelCase(String input) {
        return withFirstChar(input, Character::toUpperCase);
    }

    protected String toLowerCamelCase(String input) {
        return withFirstChar(input, Character::toLowerCase);
    }

    private static String withFirstChar(String input, IntUnaryOperator changeCase) {
        input = JavaKeywordUtils.toJavaIdentifier(input);
        if (input == null || input.isEmpty()) {
            return input;
        }
        var c = input.charAt(0);
        var changed = (char) changeCase.applyAsInt(c);
        return c == changed ? input : changed + input.substring(1);
    }

    @Override
    public String nameForGetterMethod(MapperConfig<?> config, AnnotatedMethod method, String defaultName) {
        return getName(method, defaultName);
    }

    @Override
    public String nameForSetterMethod(MapperConfig<?> config, AnnotatedMethod method, String defaultName) {
        return getName(method, defaultName);
    }

    private String getName(AnnotatedMember member, String defaultName) {
        if (member.hasAnnotation(SpreadsheetCell.class)) {
            var spreadsheetCell = member.getAnnotation(SpreadsheetCell.class);
            String name;
            if (StringUtils.isEmpty(spreadsheetCell.column())) {
                name = transform(spreadsheetCell.row());
            } else if (StringUtils.isEmpty(spreadsheetCell.row())) {
                name = transform(spreadsheetCell.column());
            } else {
                name = transform(spreadsheetCell.column(), spreadsheetCell.row());
            }
            return name + spreadsheetCell.suffix();
        }
        return defaultName;
    }
}
