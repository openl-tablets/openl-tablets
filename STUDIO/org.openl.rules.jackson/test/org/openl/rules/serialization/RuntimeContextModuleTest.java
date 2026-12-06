package org.openl.rules.serialization;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.context.RulesRuntimeContextFactory;
import org.openl.rules.enumeration.CountriesEnum;
import org.openl.rules.enumeration.UsStatesEnum;
import org.openl.rules.table.properties.model.Dimension;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;

/**
 * @author Yury Molchan
 */
class RuntimeContextModuleTest {

    private static final PropertyModel MODEL = model();

    @Test
    void attributesOfAProjectAreReadByTheirTypes() throws Exception {
        var context = mapper(false).readValue("""
                {"lob": "auto", "country": "US", "channel": "WEB", "age": 30, "signed": "2026-12-04",
                 "policy": "AB-12"}
                """, DefaultRulesRuntimeContext.class);

        assertEquals("auto", context.getLob());
        assertEquals(CountriesEnum.US, context.getCountry());
        assertEquals("WEB", context.getValue("channel"));
        assertEquals(30, context.getValue("age"));
        assertEquals("2026-12-04", new SimpleDateFormat("yyyy-MM-dd").format((Date) context.getValue("signed")));
        assertEquals("AB-12", context.getValue("policy"));
    }

    @Test
    void attributesOfAProjectAreWrittenBack() throws Exception {
        var context = new DefaultRulesRuntimeContext();
        context.setLob("auto");
        context.setValue("channel", "WEB");
        context.setValue("age", 30);

        var json = mapper(false).readTree(mapper(false).writeValueAsString(context));

        assertEquals("auto", json.get("lob").asText());
        assertEquals("WEB", json.get("channel").asText());
        assertEquals(30, json.get("age").asInt());
    }

    @Test
    void keyNoProjectDeclaresIsDroppedOrRefusedAsTheMapperTells() throws Exception {
        var json = "{\"lob\": \"auto\", \"origin\": \"Base\", \"segment\": \"RETAIL\"}";

        var context = mapper(false).readValue(json, DefaultRulesRuntimeContext.class);

        assertEquals("auto", context.getLob());
        assertNull(context.getValue("segment"));
        assertNull(context.getValue("origin"));
        assertThrows(UnrecognizedPropertyException.class,
            () -> mapper(true).readValue(json, DefaultRulesRuntimeContext.class));
    }

    @Test
    void codeOfARedefinedBuiltInListIsReadAndWrittenBack() throws Exception {
        var mapper = new ObjectMapper().registerModule(new RuntimeContextModule(PropertyModelLoader
            .load(List.of(PropertyModel.builtIn()), Map.of("country.properties", "US=United States\nXK=Kosovo\n"))));

        var context = mapper.readValue("{\"country\": \"XK\", \"usState\": \"NY\"}",
            DefaultRulesRuntimeContext.class);
        var known = mapper.readValue("{\"country\": \"US\"}", DefaultRulesRuntimeContext.class);
        var json = mapper.readTree(mapper.writeValueAsString(context));

        assertEquals("XK", context.getValue("country"));
        assertNull(context.getCountry());
        assertEquals(UsStatesEnum.NY, context.getUsState());
        assertEquals(CountriesEnum.US, known.getCountry());
        assertEquals("XK", json.get("country").asText());
        assertEquals("NY", json.get("usState").asText());
        assertTrue(json.get("currency").isNull());
        var e = assertThrows(InvalidFormatException.class,
            () -> mapper.readValue("{\"country\": \"DE\"}", DefaultRulesRuntimeContext.class));
        assertEquals("Value 'DE' of the attribute 'country' of the runtime context is not valid. "
                + "Its list of values has no such code.", e.getOriginalMessage());
    }

    @Test
    void textOfABuiltInAttributeIsCheckedAgainstTheListAndThePatternOfAProject() throws Exception {
        var model = PropertyModelLoader.load(List.of(PropertyModel.builtIn()),
            Map.of("lob.properties", "AUTO=Auto\nHOME=Homeowners\n", "nature.properties", "@pattern=[a-z]+\n"));
        var mapper = new ObjectMapper().registerModule(new RuntimeContextModule(model));

        var context = mapper.readValue("{\"lob\": \"AUTO\", \"nature\": \"new\"}",
            DefaultRulesRuntimeContext.class);

        assertEquals("AUTO", context.getLob());
        assertEquals("new", context.getNature());
        assertEquals("AUTO", mapper.readTree(mapper.writeValueAsString(context)).get("lob").asText());
        var lob = assertThrows(InvalidFormatException.class,
            () -> mapper.readValue("{\"lob\": \"BOAT\"}", DefaultRulesRuntimeContext.class));
        assertEquals("Value 'BOAT' of the attribute 'lob' of the runtime context is not valid. "
                + "Its list of values has no such code.", lob.getOriginalMessage());
        var nature = assertThrows(InvalidFormatException.class,
            () -> mapper.readValue("{\"nature\": \"NEW\"}", DefaultRulesRuntimeContext.class));
        assertEquals("Value 'NEW' of the attribute 'nature' of the runtime context is not valid. "
                + "It does not match the pattern '[a-z]+'.", nature.getOriginalMessage());
        assertEquals(List.of("lob", "nature"),
            RuntimeContextModule.declaredAttributes(model).stream().map(Dimension::name).sorted().toList());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"channel": "FAX"}     | Value 'FAX' of the attribute 'channel' of the runtime context is not valid. Its list of values has no such code.
            {"channel": 5}         | Value '5' of the attribute 'channel' of the runtime context is not valid. A text is expected.
            {"age": "old"}         | Value 'old' of the attribute 'age' of the runtime context is not valid. A whole number is expected.
            {"age": 1.5}           | Value '1.5' of the attribute 'age' of the runtime context is not valid. A whole number is expected.
            {"signed": true}       | Value 'true' of the attribute 'signed' of the runtime context is not valid. A date is expected.
            {"signed": "soon"}     | Value 'soon' of the attribute 'signed' of the runtime context is not valid. A date is expected.
            {"policy": "12"}       | Value '12' of the attribute 'policy' of the runtime context is not valid. Two letters, a dash and two digits.
            """)
    void valueThatDoesNotFitItsDimensionIsRefused(String json, String message) {
        var e = assertThrows(InvalidFormatException.class,
            () -> mapper(false).readValue(json, DefaultRulesRuntimeContext.class));

        assertEquals(message, e.getOriginalMessage());
        assertEquals(message, JsonErrorMessages.describe(e));
    }

    @Test
    void messageOfAPatternIsGivenInTheLanguageOfTheRequest() {
        RulesRuntimeContextFactory.setLocale(Locale.CANADA_FRENCH);
        try {
            var e = assertThrows(InvalidFormatException.class,
                () -> mapper(false).readValue("{\"policy\": \"12\"}", DefaultRulesRuntimeContext.class));

            assertEquals("Value '12' of the attribute 'policy' of the runtime context is not valid. "
                    + "Deux lettres, un tiret et deux chiffres.", e.getOriginalMessage());
        } finally {
            RulesRuntimeContextFactory.removeLocale();
        }
    }

    private static ObjectMapper mapper(boolean failOnUnknownProperties) {
        return new ObjectMapper().registerModule(new RuntimeContextModule(MODEL))
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, failOnUnknownProperties);
    }

    private static PropertyModel model() {
        var files = new LinkedHashMap<String, String>();
        files.put("channel.properties", "WEB=Web\nAGENT=Agent\n");
        files.put("age.properties", "@type=Integer\n@from=minAge\n");
        files.put("signed.properties", "@type=Date\n@to=signedBefore\n");
        files.put("policy.properties",
            "@type=String\n@is=policy\n@pattern=[A-Z]{2}-\\\\d{2}\n~pattern.message=Two letters, a dash and two digits.\n");
        files.put("policy_fr.properties", "~pattern.message=Deux lettres, un tiret et deux chiffres.\n");
        return PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files);
    }
}
