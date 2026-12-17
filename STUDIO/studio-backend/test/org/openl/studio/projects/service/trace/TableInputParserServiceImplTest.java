package org.openl.studio.projects.service.trace;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.openl.domain.IDomain;
import org.openl.rules.lang.xls.types.DatatypeOpenClass;
import org.openl.rules.serialization.JacksonObjectMapperFactoryBean;
import org.openl.rules.types.OpenMethodDispatcher;
import org.openl.studio.common.exception.BadRequestException;
import org.openl.studio.projects.service.DispatchedVersionCheck;
import org.openl.types.IMethodSignature;
import org.openl.types.IOpenField;
import org.openl.types.IOpenMethod;
import org.openl.types.impl.DomainOpenClass;
import org.openl.types.java.JavaOpenClass;

class TableInputParserServiceImplTest {

    public static class Policy {
        public String policyID;
        public int amount;
    }

    private final TableInputParserServiceImpl parser = new TableInputParserServiceImpl();
    private final ObjectMapper mapper = new ObjectMapper();

    private static IOpenMethod method(String[] names, Class<?>[] types) {
        var signature = mock(IMethodSignature.class);
        when(signature.getNumberOfParameters()).thenReturn(names.length);
        for (var i = 0; i < names.length; i++) {
            when(signature.getParameterName(i)).thenReturn(names[i]);
            when(signature.getParameterType(i)).thenReturn(JavaOpenClass.getOpenClass(types[i]));
        }
        var method = mock(IOpenMethod.class);
        when(method.getSignature()).thenReturn(signature);
        return method;
    }

    @Test
    void singleParamNameWrappedFormFillsTheParameterByName() {
        // The bug: {"policy": {...}} must fill the policy parameter. Previously the whole wrapper was
        // deserialized as Policy (which has no "policy" field) -> an empty object.
        var method = method(new String[]{"policy"}, new Class<?>[]{Policy.class});

        var result = parser.parseInput("{\"policy\":{\"policyID\":\"F900\",\"amount\":5}}", method, mapper);

        var policy = (Policy) result.params()[0];
        assertNotNull(policy);
        assertEquals("F900", policy.policyID);
        assertEquals(5, policy.amount);
        assertNull(result.runtimeContext());
    }

    @Test
    void singleParamRawFormTakesTheWholeJson() {
        // The raw form sends the value's own fields directly (no {"policy": ...} wrapper); the whole
        // JSON is the parameter's value. Must keep working alongside the name-wrapped form above.
        var method = method(new String[]{"policy"}, new Class<?>[]{Policy.class});

        var result = parser.parseInput("{\"policyID\":\"F900\",\"amount\":5}", method, mapper);

        var policy = (Policy) result.params()[0];
        assertNotNull(policy);
        assertEquals("F900", policy.policyID);
        assertEquals(5, policy.amount);
    }

    @Test
    void multipleParamsAreMatchedByName() {
        var method = method(new String[]{"current", "previous"}, new Class<?>[]{Policy.class, Policy.class});

        var result = parser.parseInput(
                "{\"current\":{\"policyID\":\"A\"},\"previous\":{\"policyID\":\"B\"}}", method, mapper);

        assertEquals("A", ((Policy) result.params()[0]).policyID);
        assertEquals("B", ((Policy) result.params()[1]).policyID);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"specie\":\"Cat\",\"gendr\":\"Female\"}",
            "{\"Species\":\"Cat\",\"Gender\":\"Female\"}",
            "{\"params\":{\"Species\":\"Cat\",\"Gender\":\"Female\"}}"})
    void namesThatMatchNoParameterAreRefused(String inputJson) {
        var method = method(new String[]{"species", "gender"}, new Class<?>[]{String.class, String.class});

        var error = assertThrows(BadRequestException.class, () -> parser.parseInput(inputJson, method, mapper));

        assertEquals("openl.error.400.table.input.unknown.message", error.getErrorCode());
        assertEquals("species, gender", error.getArgs()[1]);
    }

    @Test
    void anExtraNameBesideTheParametersIsRefused() {
        var method = method(new String[]{"species", "gender"}, new Class<?>[]{String.class, String.class});

        var error = assertThrows(BadRequestException.class, () -> parser.parseInput(
                "{\"species\":\"Cat\",\"gender\":\"Female\",\"colour\":\"black\"}", method, mapper));

        assertArrayEquals(new Object[]{"colour", "species, gender"}, error.getArgs());
    }

    @Test
    void aLeftoverFieldReadAsTheRuntimeContextIsNoUnknownName() throws Exception {
        var openlMapper = new JacksonObjectMapperFactoryBean().createJacksonObjectMapper();
        var method = method(new String[]{"species", "gender"}, new Class<?>[]{String.class, String.class});

        var result = parser.parseInput(
                "{\"species\":\"Cat\",\"gender\":\"Female\",\"context\":{\"lob\":\"Auto\"}}",
                method, openlMapper);

        assertEquals("Auto", result.runtimeContext().getLob());
        assertArrayEquals(new Object[]{"Cat", "Female"}, result.params());
    }

    @Test
    void aLeftoverObjectWithKeysTheContextLacksIsAnUnknownName() throws Exception {
        var openlMapper = new JacksonObjectMapperFactoryBean().createJacksonObjectMapper();
        var method = method(new String[]{"species", "gender"}, new Class<?>[]{String.class, String.class});

        var error = assertThrows(BadRequestException.class, () -> parser.parseInput(
                "{\"species\":\"Cat\",\"gender\":\"Female\",\"Colour\":{\"shade\":\"black\"}}",
                method, openlMapper));

        assertArrayEquals(new Object[]{"Colour", "species, gender"}, error.getArgs());
    }

    @Test
    void aMisspeltNameBesideTheRuntimeContextIsTheOnlyUnknownName() throws Exception {
        var openlMapper = new JacksonObjectMapperFactoryBean().createJacksonObjectMapper();
        var method = method(new String[]{"species", "gender"}, new Class<?>[]{String.class, String.class});

        for (var input : List.of("{\"species\":\"Cat\",\"Gender\":\"Female\",\"context\":{\"lob\":\"Auto\"}}",
                "{\"species\":\"Cat\",\"context\":{\"lob\":\"Auto\"},\"Gender\":\"Female\"}")) {
            var error = assertThrows(BadRequestException.class, () -> parser.parseInput(input, method, openlMapper));

            assertArrayEquals(new Object[]{"Gender", "species, gender"}, error.getArgs());
        }
    }

    @Test
    void structuredFormatFillsParamsByName() {
        var method = method(new String[]{"policy"}, new Class<?>[]{Policy.class});

        var result = parser.parseInput("{\"params\":{\"policy\":{\"policyID\":\"F900\"}}}", method, mapper);

        assertEquals("F900", ((Policy) result.params()[0]).policyID);
    }

    /** The locale is typed as text, and either way of writing it is read, then written back as {@code en_US}. */
    @ParameterizedTest
    @ValueSource(strings = {"en_US", "en-US"})
    void structuredFormatReadsTheLocaleOfTheRuntimeContextFromText(String locale) throws Exception {
        var method = method(new String[]{"policy"}, new Class<?>[]{Policy.class});
        var openlMapper = new JacksonObjectMapperFactoryBean().createJacksonObjectMapper();
        var input = """
                {"params": {}, "runtimeContext": {"locale": "%s"}}
                """.formatted(locale);

        var context = parser.parseInput(input, method, openlMapper).runtimeContext();

        assertNotNull(context);
        assertEquals(Locale.US, context.getLocale());
        assertEquals("en_US", openlMapper.valueToTree(context).get("locale").asText());
    }

    @Test
    void structuredFormatFillsParamsByPosition() {
        var method = method(new String[]{"amount", "category"}, new Class<?>[]{int.class, String.class});

        var result = parser.parseInput("{\"params\":[7,\"LOW\"]}", method, mapper);

        assertEquals(7, result.params()[0]);
        assertEquals("LOW", result.params()[1]);
    }

    @Test
    void rawArrayFillsParamsByPosition() {
        var method = method(new String[]{"amount"}, new Class<?>[]{int.class});

        var result = parser.parseInput("[7]", method, mapper);

        assertEquals(7, result.params()[0]);
    }

    @Test
    void positionalInputAllowsMissingTrailingValues() {
        var method = method(new String[]{"amount", "category"}, new Class<?>[]{int.class, String.class});

        var result = parser.parseInput("[7]", method, mapper);

        assertEquals(7, result.params()[0]);
        assertNull(result.params()[1]);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"params\":[\"invalid\",\"LOW\",true]}", "[\"invalid\",\"LOW\",[true]]"})
    void positionalInputRejectsSurplusValues(String inputJson) {
        var method = method(new String[]{"amount", "category"}, new Class<?>[]{int.class, String.class});

        var error = assertThrows(BadRequestException.class, () -> parser.parseInput(inputJson, method, mapper));

        assertEquals("openl.error.400.table.input.invalid.message", error.getErrorCode());
        assertArrayEquals(new Object[]{"Expected at most 2 positional parameter values, but got 3."}, error.getArgs());
    }

    @Test
    void rawArrayRemainsPlainValueForSingleArrayParameter() {
        var method = method(new String[]{"amounts"}, new Class<?>[]{int[].class});

        var result = parser.parseInput("[7,8]", method, mapper);

        assertArrayEquals(new int[]{7, 8}, (int[]) result.params()[0]);
    }

    @Test
    void plainValueFillsTheOnlyParameter() {
        var method = method(new String[]{"amount"}, new Class<?>[]{int.class});

        var result = parser.parseInput("7", method, mapper);

        assertEquals(7, result.params()[0]);
        assertNull(result.runtimeContext());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.000000000000000005", "100.0"})
    void bigDecimalParameterKeepsEveryDigitOfAJsonNumber(String number) {
        var method = method(new String[]{"v"}, new Class<?>[]{BigDecimal.class});

        var result = parser.parseInput("{\"v\":" + number + "}", method, mapper);

        assertEquals(new BigDecimal(number), result.params()[0]);
    }

    @Test
    void bigDecimalElementsOfAnArrayKeepEveryDigit() {
        var method = method(new String[]{"v"}, new Class<?>[]{BigDecimal[].class});

        var result = parser.parseInput("{\"params\":[[2.000000000000000005,100.0]]}", method, mapper);

        assertArrayEquals(new BigDecimal[]{new BigDecimal("2.000000000000000005"), new BigDecimal("100.0")},
                (BigDecimal[]) result.params()[0]);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1e2", "2.50", "123456789.0", "-0.0", "2.000000000000000005"})
    void stringParameterTakesAJsonNumberAsItIsWritten(String number) {
        var method = method(new String[]{"v"}, new Class<?>[]{String.class});

        var result = parser.parseInput("{\"params\":{\"v\":" + number + "}}", method, mapper);

        assertEquals(number, result.params()[0]);
    }

    @Test
    void doubleParameterKeepsTheSignOfAZero() {
        var method = method(new String[]{"v"}, new Class<?>[]{double.class});

        var result = parser.parseInput("-0.0", method, mapper);

        assertEquals(-0.0, result.params()[0]);
    }

    @Test
    void jsonNumberOfAnUntypedParameterStaysADouble() {
        var method = method(new String[]{"v"}, new Class<?>[]{Object.class});

        var result = parser.parseInput("{\"v\":2.5}", method, mapper);

        assertEquals(2.5, result.params()[0]);
    }

    @Test
    void inputThatDoesNotFitTheSignatureIsRejectedAsABadRequest() {
        var method = method(new String[]{"amount"}, new Class<?>[]{int.class});

        var error = assertThrows(BadRequestException.class, () -> parser.parseInput("\"abc\"", method, mapper));

        assertEquals("openl.error.400.table.input.invalid.message", error.getErrorCode());
    }

    @Test
    void blankInputReturnsEmptyParams() {
        var method = method(new String[]{"policy"}, new Class<?>[]{Policy.class});

        var result = parser.parseInput("  ", method, mapper);

        assertEquals(1, result.params().length);
        assertNull(result.params()[0]);
        assertNull(result.runtimeContext());
    }

    @Test
    void requestedDispatchedVersionRejectsAnInvalidVocabularyValue() {
        var dispatcher = dispatcher();
        var aliasVersion = aliasVersion();

        var parsed = parser.parseInput("{\"value\":\"gamma\"}", dispatcher, mapper);
        var selection = selectionOf(aliasVersion);

        var error = assertThrows(BadRequestException.class, () -> parser.validateInput(parsed, selection));

        assertEquals("openl.error.400.table.input.domain.message", error.getErrorCode());
        assertEquals("gamma", error.getArgs()[0]);
        assertEquals("AllowedValue", error.getArgs()[1]);
        assertNotNull(error.getArgs()[2]);
    }

    @Test
    void inputIsNotCheckedWhenNoVersionIsSelected() {
        var dispatcher = dispatcher();
        var parsed = parser.parseInput("{\"value\":\"gamma\"}", dispatcher, mapper);

        assertDoesNotThrow(() -> parser.validateInput(parsed, selectionOf(null)));
    }

    @Test
    void aCheckThatCannotReadTheInputLetsTheTableRun() {
        var datatype = mock(DatatypeOpenClass.class);
        doReturn(Policy.class).when(datatype).getInstanceClass();
        var field = mock(IOpenField.class);
        when(datatype.getFields()).thenReturn(List.of(field));
        when(field.get(any(), any())).thenThrow(new IllegalStateException("Cannot read datatype field"));
        var signature = mock(IMethodSignature.class);
        when(signature.getNumberOfParameters()).thenReturn(1);
        when(signature.getParameterType(0)).thenReturn(datatype);
        var selected = mock(IOpenMethod.class);
        when(selected.getSignature()).thenReturn(signature);

        assertDoesNotThrow(() -> parser.validateInput(
                new TableInputParserService.ParseResult(new Object[]{new Policy()}, null), selectionOf(selected)));
    }

    private static OpenMethodDispatcher dispatcher() {
        var dispatcher = mock(OpenMethodDispatcher.class);
        var signature = method(new String[]{"value"}, new Class<?>[]{String.class}).getSignature();
        when(dispatcher.getSignature()).thenReturn(signature);
        return dispatcher;
    }

    private static IOpenMethod aliasVersion() {
        var domain = mock(IDomain.class);
        when(domain.selectObject("gamma")).thenReturn(false);
        when(domain.iterator()).thenReturn(List.of("alpha").iterator());
        var signature = mock(IMethodSignature.class);
        when(signature.getNumberOfParameters()).thenReturn(1);
        when(signature.getParameterType(0)).thenReturn(
                new DomainOpenClass("AllowedValue", JavaOpenClass.STRING, domain, null, null));
        var method = mock(IOpenMethod.class);
        when(method.getSignature()).thenReturn(signature);
        return method;
    }

    private static DispatchedVersionCheck.Selection selectionOf(IOpenMethod version) {
        return new DispatchedVersionCheck.Selection(version, version, null);
    }
}
