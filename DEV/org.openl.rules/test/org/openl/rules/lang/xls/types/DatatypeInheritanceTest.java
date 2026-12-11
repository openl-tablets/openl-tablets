package org.openl.rules.lang.xls.types;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import org.openl.message.OpenLMessage;
import org.openl.message.Severity;
import org.openl.rules.BaseOpenlBuilderHelper;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.types.IOpenClass;
import org.openl.vm.SimpleVM;

/**
 * @author PUdalau
 */
class DatatypeInheritanceTest extends BaseOpenlBuilderHelper {
    private static final String SRC = "test/rules/DatatypeInheritanceTest.xls";

    public DatatypeInheritanceTest() {
        super(SRC);
    }

    @Test
    void testFieldsAccess() {
        var moduleOpenClass = (XlsModuleOpenClass) getCompiledOpenClass().getOpenClassWithErrors();
        var parentType = moduleOpenClass.findType("ParentType");
        var childType = moduleOpenClass.findType("ChildType");
        var secondLevelChildType = moduleOpenClass.findType("SecondLevelChildType");
        assertNotNull(parentType.getField("field2"));

        assertNotNull(childType.getField("field1"));
        assertEquals(parentType, childType.getField("field3").getDeclaringClass());
        assertEquals(childType, childType.getField("field5").getDeclaringClass());

        assertNotNull(secondLevelChildType.getField("field1"));
        assertEquals(parentType, secondLevelChildType.getField("field3").getDeclaringClass());
        assertEquals(childType, secondLevelChildType.getField("field5").getDeclaringClass());
        assertEquals(secondLevelChildType, secondLevelChildType.getField("field7").getDeclaringClass());
    }

    @Test
    void testWarning() {
        var message = findMessage(Severity.WARN, "Field 'field1' is already declared in parent class 'ParentType'.");
        assertTrue(message.getSourceLocation().endsWith("?sheet=Types&cell=C13"), message::getSourceLocation);
    }

    @Test
    void testError() {
        var message = findMessage(Severity.ERROR,
                "Field 'field1' is already declared in class 'ParentType' with another type.");
        assertTrue(message.getSourceLocation().endsWith("?sheet=Types&cell=C25"), message::getSourceLocation);
    }

    private OpenLMessage findMessage(Severity severity, String summary) {
        return getCompiledOpenClass().getAllMessages()
                .stream()
                .filter(message -> message.getSeverity() == severity && message.getSummary().equals(summary))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No message: " + summary));
    }

    @Test
    void testToStringMethod() {
        var moduleOpenClass = (XlsModuleOpenClass) getCompiledOpenClass().getOpenClassWithErrors();
        var childType = moduleOpenClass.findType("ChildType");
        var secondLevelChildType = moduleOpenClass.findType("SecondLevelChildType");

        var env = new SimpleVM().getRuntimeEnv();
        var childTypeToStringResult = (String) childType.getMethod("toString", IOpenClass.EMPTY)
                .invoke(childType.newInstance(env), new Object[]{}, env);
        assertTrue(childTypeToStringResult.contains("field5"));
        assertTrue(childTypeToStringResult.startsWith("ChildType"));
        var secondLevelChildTypeToStringResult = (String) secondLevelChildType
                .getMethod("toString", IOpenClass.EMPTY)
                .invoke(secondLevelChildType.newInstance(env), new Object[]{}, env);
        assertTrue(secondLevelChildTypeToStringResult.contains("field7"));
        assertTrue(secondLevelChildTypeToStringResult.startsWith("SecondLevelChildType"));
    }
}
