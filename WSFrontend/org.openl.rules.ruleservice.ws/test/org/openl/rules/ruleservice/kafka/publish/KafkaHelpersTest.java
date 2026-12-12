package org.openl.rules.ruleservice.kafka.publish;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.util.Date;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.rules.ruleservice.core.OpenLService;
import org.openl.rules.ruleservice.core.RuleServiceInstantiationException;

class KafkaHelpersTest {

    public interface Rules {
        String ping();

        BigDecimal premium(String driver, int age);

        BigDecimal premium(String driver, Date effectiveDate);

        BigDecimal premium(String driver, java.sql.Date effectiveDate);

        String[] names(String[] drivers);
    }

    private OpenLService service;

    @BeforeEach
    void setUp() throws RuleServiceInstantiationException {
        service = mock(OpenLService.class);
        doReturn(Rules.class).when(service).getServiceClass();
    }

    @Test
    void splitsTheParameterTypes() {
        assertArrayEquals(new String[]{"String", "int"}, KafkaHelpers.getMethodParameters(" String , int "));
        assertArrayEquals(new String[]{"String"}, KafkaHelpers.getMethodParameters("String"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void findsAMethodWithoutParametersByABlankList(String parameters) throws RuleServiceInstantiationException {
        assertArrayEquals(new String[0], KafkaHelpers.getMethodParameters(parameters));

        var method = KafkaHelpers.findMethodInService(service, "ping", parameters);

        assertEquals("ping", method.getName());
    }

    @Test
    void findsAMethodByAUniqueName() throws RuleServiceInstantiationException {
        var method = KafkaHelpers.findMethodInService(service, "ping", null);

        assertEquals("ping", method.getName());
    }

    @Test
    void findsAUniqueMethodByItsParameters() throws RuleServiceInstantiationException {
        var method = KafkaHelpers.findMethodInService(service, "names", "String[]");

        assertEquals("names", method.getName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"String, int", "java.lang.String, int", "*, int", " String ,int "})
    void findsAnOverloadedMethodByItsParameterTypes(String parameters) throws RuleServiceInstantiationException {
        var method = KafkaHelpers.findMethodInService(service, "premium", parameters);

        assertEquals(int.class, method.getParameterTypes()[1]);
    }

    @Test
    void refusesParameterTypesThatMatchSeveralMethods() {
        var e = assertThrows(AmbiguousMethodException.class,
                () -> KafkaHelpers.findMethodInService(service, "premium", "String,*"));

        assertEquals(
                "Multiple methods with the same name 'premium' and parameters '[String,*]' is found in the service class.",
                e.getMessage());
    }

    @Test
    void tellsClassesOfTheSameSimpleNameApartByTheFullName() throws RuleServiceInstantiationException {
        var method = KafkaHelpers.findMethodInService(service, "premium", "String, java.sql.Date");

        assertEquals(java.sql.Date.class, method.getParameterTypes()[1]);
        assertThrows(AmbiguousMethodException.class,
                () -> KafkaHelpers.findMethodInService(service, "premium", "String, Date"));
    }

    @Test
    void refusesAnOverloadedMethodWithoutParameters() {
        var e = assertThrows(AmbiguousMethodException.class,
                () -> KafkaHelpers.findMethodInService(service, "premium", null));

        assertEquals("Multiple methods with the same name 'premium' is found in the service class.", e.getMessage());
    }

    @Test
    void reportsAnUnknownMethod() {
        var e = assertThrows(MethodNotFoundException.class,
                () -> KafkaHelpers.findMethodInService(service, "unknown", null));
        assertEquals("Method with name 'unknown' is not found in the service class.", e.getMessage());

        e = assertThrows(MethodNotFoundException.class,
                () -> KafkaHelpers.findMethodInService(service, "premium", "String, long"));
        assertEquals("Method with name 'premium' and parameters '[String,long]' is not found in the service class.",
                e.getMessage());

        e = assertThrows(MethodNotFoundException.class, () -> KafkaHelpers.findMethodInService(service, null, null));
        assertEquals("Method name is not found.", e.getMessage());
    }

    @Test
    void comparesTheNumberOfParameters() {
        assertThrows(MethodNotFoundException.class,
                () -> KafkaHelpers.findMethodInService(service, "premium", "String"));
        assertThrows(MethodNotFoundException.class,
                () -> KafkaHelpers.findMethodInService(service, "ping", "String"));
    }
}
