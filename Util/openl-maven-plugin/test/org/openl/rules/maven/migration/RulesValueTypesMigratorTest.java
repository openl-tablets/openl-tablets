package org.openl.rules.maven.migration;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import static org.openl.rules.maven.migration.RulesProjects.compile;
import static org.openl.rules.maven.migration.RulesProjects.context;
import static org.openl.rules.maven.migration.RulesProjects.engine;
import static org.openl.rules.maven.migration.RulesProjects.errors;
import static org.openl.rules.maven.migration.RulesProjects.read;
import static org.openl.rules.maven.migration.RulesProjects.row;
import static org.openl.rules.maven.migration.RulesProjects.writeProject;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RulesValueTypesMigratorTest {

    @Test
    void replacesValueTypesWithJavaTypes(@TempDir Path folder) throws Exception {
        var workbook = writeProject(folder, List.of(
                List.of(row("Method DoubleValue twice(DoubleValue x)"), row("DoubleValue y = x * 2; return y;")),
                List.of(row("Method Double plus(Double x)"),
                        row("IntValue i = (IntValue) 3; return new DoubleValue(5) + x + i + length(\"DoubleValue\");")),
                List.of(row("Spreadsheet SpreadsheetResult calc(Double x)"),
                        row("Step", "Value"),
                        row("Fee : DoubleValuePercent", "= x + 1"),
                        row("DoubleValue : DoubleValue", "= x * 2"),
                        row("IsDouble : Boolean", "= instanceOf($DoubleValue, DoubleValue.class)"),
                        row("Items : LongValue[]", "= new LongValue[]{1, 2}")),
                List.of(row("Datatype Policy"),
                        row("DoubleValue", "premium"),
                        row("org.openl.meta.BigDecimalValue[]", "amounts")),
                List.of(row("Data DoubleValue rates"), row("this"), row("Rate"), row("1.5")),
                List.of(row("Data String names"), row("this"), row("Name"), row("DoubleValue")),
                List.of(row("Constants"), row("DoubleValue", "Pi", "3.14")),
                List.of(row("SimpleRules StringValue name(IntValue age)"), row("Age", "Name"), row("1", "one")),
                List.of(row("Rules DoubleValue rate(Integer age)"),
                        row("C1", "RET1"),
                        row("age > min", "r"),
                        row("IntValue min", "DoubleValue r"),
                        row("Min", "Rate"),
                        row("1", "2.5")),
                List.of(row("Method BigDecimal total(Policy policy)"),
                        row("return policy.amounts[0] + policy.premium + Pi;"))));

        var changed = new RulesValueTypesMigrator().migrate(folder, context(folder));

        assertEquals(List.of(workbook.toRealPath()), changed);
        assertEquals(List.of(
                "Method Double twice(Double x)",
                "Double y = x * 2; return y;",
                "",
                "Method Double plus(Double x)",
                "Integer i = (Integer) 3; return new Double(5) + x + i + length(\"DoubleValue\");",
                "",
                "Spreadsheet SpreadsheetResult calc(Double x)",
                "Step|Value",
                "Fee : Double|= x + 1",
                "DoubleValue : Double|= x * 2",
                "IsDouble : Boolean|= instanceOf($DoubleValue, Double.class)",
                "Items : Long[]|= new Long[]{1, 2}",
                "",
                "Datatype Policy",
                "Double|premium",
                "BigDecimal[]|amounts",
                "",
                "Data Double rates",
                "this",
                "Rate",
                "1.5",
                "",
                "Data String names",
                "this",
                "Name",
                "DoubleValue",
                "",
                "Constants",
                "Double|Pi|3.14",
                "",
                "SimpleRules String name(Integer age)",
                "Age|Name",
                "1|one",
                "",
                "Rules Double rate(Integer age)",
                "C1|RET1",
                "age > min|r",
                "Integer min|Double r",
                "Min|Rate",
                "1|2.5",
                "",
                "Method BigDecimal total(Policy policy)",
                "return policy.amounts[0] + policy.premium + Pi;"), read(workbook));
        assertEquals(List.of(), errors(compile(folder)));

        var factory = engine(folder);
        var rules = factory.newInstance();
        var type = factory.getInterfaceClass();
        assertEquals(3.0, type.getMethod("twice", Double.class).invoke(rules, 1.5));
        assertEquals(20.0, type.getMethod("plus", Double.class).invoke(rules, 1.0));
        assertEquals(2.5, type.getMethod("rate", Integer.class).invoke(rules, 2));
        assertEquals("one", type.getMethod("name", Integer.class).invoke(rules, 1));
        assertArrayEquals(new Double[]{1.5}, (Double[]) type.getMethod("getRates").invoke(rules));
        var policyClass = Class.forName("org.openl.generated.beans.Policy", true, type.getClassLoader());
        var policy = policyClass.getConstructor().newInstance();
        policyClass.getMethod("setPremium", Double.class).invoke(policy, 2.0);
        var amounts = new BigDecimal[]{BigDecimal.ONE};
        policyClass.getMethod("setAmounts", BigDecimal[].class).invoke(policy, (Object) amounts);
        var total = (BigDecimal) type.getMethod("total", policyClass).invoke(rules, policy);
        assertEquals(0, new BigDecimal("6.14").compareTo(total), total.toString());
    }

    @Test
    void keepsTypesOfTheProject(@TempDir Path folder) throws Exception {
        var workbook = writeProject(folder, List.of(
                List.of(row("Datatype IntValue"), row("Integer", "value")),
                List.of(row("Method IntValue wrap(Integer x)"),
                        row("IntValue result = new IntValue(); result.value = x; return result;"))));

        var changed = new RulesValueTypesMigrator().migrate(folder, context(folder));

        assertEquals(List.of(), changed);
        assertEquals(List.of(
                "Datatype IntValue",
                "Integer|value",
                "",
                "Method IntValue wrap(Integer x)",
                "IntValue result = new IntValue(); result.value = x; return result;"), read(workbook));
    }
}
