package org.openl.rules.lang.xls.binding;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.List;

import org.junit.jupiter.api.Test;

import org.openl.rules.lang.xls.syntax.TableSyntaxNode;
import org.openl.types.IOpenClass;
import org.openl.types.IParameterDeclaration;
import org.openl.types.impl.MethodSignature;
import org.openl.types.impl.OpenMethodHeader;
import org.openl.types.impl.ParameterDeclaration;
import org.openl.types.java.JavaOpenClass;

/**
 * Tests which column definitions {@link XlsDefinitions} takes for one and the same.
 *
 * @author Yury Molchan
 */
class XlsDefinitionsTest {

    private static final IOpenClass INTEGER = JavaOpenClass.getOpenClass(Integer.class);
    private static final IOpenClass DOUBLE = JavaOpenClass.getOpenClass(Double.class);

    @Test
    void a_definition_written_twice_is_kept_once() {
        var definitions = new XlsDefinitions();

        definitions.addDtColumnsDefinition(definition("Range", param(INTEGER, "min"), param(INTEGER, "max")));
        definitions.addDtColumnsDefinition(definition("Range", param(INTEGER, "min"), param(INTEGER, "max")));

        assertEquals(1, definitions.getDtColumnsDefinitions().size());
    }

    @Test
    void definitions_that_differ_in_a_parameter_after_the_first_one_are_both_kept() {
        var definitions = new XlsDefinitions();

        definitions.addDtColumnsDefinition(definition("Range", param(INTEGER, "min"), param(INTEGER, "max")));
        definitions.addDtColumnsDefinition(definition("Range", param(INTEGER, "min"), param(DOUBLE, "max")));
        definitions.addDtColumnsDefinition(definition("Range", param(INTEGER, "min"), param(INTEGER, "limit")));

        assertEquals(3, definitions.getDtColumnsDefinitions().size());
    }

    @Test
    void definitions_with_different_titles_are_both_kept() {
        var definitions = new XlsDefinitions();

        definitions.addDtColumnsDefinition(definition("Range", param(INTEGER, "min"), param(INTEGER, "max")));
        definitions.addDtColumnsDefinition(definition("Limits", param(INTEGER, "min"), param(INTEGER, "max")));

        assertEquals(2, definitions.getDtColumnsDefinitions().size());
    }

    private static IParameterDeclaration param(IOpenClass type, String name) {
        return new ParameterDeclaration(type, name);
    }

    private static DTColumnsDefinition definition(String title, IParameterDeclaration... parameters) {
        var header = new OpenMethodHeader("Conditions",
                JavaOpenClass.BOOLEAN,
                new MethodSignature(param(INTEGER, "value")),
                null);
        var titles = new LinkedHashMap<String, List<IParameterDeclaration>>();
        titles.put(title, List.of(parameters));
        var table = mock(TableSyntaxNode.class);
        when(table.getUri()).thenReturn("Rules.xlsx?sheet=Conditions");
        return new DTColumnsDefinition(DTColumnsDefinitionType.CONDITION,
                "Conditions",
                header,
                "min <= value && value < max",
                List.of(),
                titles,
                table);
    }
}
