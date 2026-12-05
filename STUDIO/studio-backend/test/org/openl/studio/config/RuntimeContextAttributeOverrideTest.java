package org.openl.studio.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.LinkedHashMap;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import org.openl.rules.context.DefaultRulesRuntimeContext;
import org.openl.rules.serialization.RuntimeContextModule;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;

/**
 * The schema of the runtime context lists the attributes the project declares, so the form of a run, a trace and
 * a benchmark offers them.
 */
class RuntimeContextAttributeOverrideTest {

    private static JsonNode contextOf(PropertyModel model) {
        var mapper = new ObjectMapper();
        RuntimeContextModule.register(mapper, model);
        return new ObjectSchemaGeneratorConfiguration().inputSchemaGenerator(mapper)
                .generateSchema(DefaultRulesRuntimeContext.class)
                .get("properties");
    }

    @Test
    void addsTheAttributesOfTheProject() {
        var files = new LinkedHashMap<String, String>();
        files.put("channel.properties", "~displayName=Sales channel\nWEB=Web\nAGENT=Agent\n");
        files.put("policy.properties", "@type=String\n@is=policy\n@pattern=P-\\\\d+\n");
        files.put("tier.properties", "@type=Integer\n@is=tier\n");
        files.put("renewal.properties", "@type=Date\n@is=renewal\n");
        files.put("team.properties", "@label=team\n");
        var context = contextOf(PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files));

        var channel = context.get("channel");
        assertEquals("string", channel.get("type").asText());
        assertEquals("Sales channel", channel.get("title").asText());
        assertEquals("[\"WEB\",\"AGENT\"]", channel.get("enum").toString());
        assertEquals("{\"WEB\":\"Web\",\"AGENT\":\"Agent\"}", channel.get("x-labels").toString());
        assertEquals("P-\\d+", context.get("policy").get("pattern").asText());
        assertFalse(context.get("policy").has("enum"));
        assertEquals("integer", context.get("tier").get("type").asText());
        assertEquals("date-time", context.get("renewal").get("format").asText());
        // A label is no attribute of the context, and the built-in attributes stay as their class describes them.
        assertFalse(context.has("team"));
        assertEquals(contextOf(PropertyModel.builtIn()).get("usState"), context.get("usState"));
    }

    @Test
    void aRedefinedBuiltInListGivesItsCodes() {
        var files = new LinkedHashMap<String, String>();
        files.put("country.properties", "US=United States\nXK=Kosovo\n");
        var context = contextOf(PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files));

        assertEquals("[\"US\",\"XK\"]", context.get("country").get("enum").toString());
        assertEquals("Kosovo", context.get("country").get("x-labels").get("XK").asText());
    }

    @Test
    void aBuiltInListNamesItsCodes() {
        var context = contextOf(PropertyModel.builtIn());

        assertEquals("Hors Québec", context.get("caRegion").get("x-labels").get("HQ").asText());
        assertEquals("United States", context.get("country").get("x-labels").get("US").asText());
        // A free text and a date have no list to name.
        assertFalse(context.get("lob").has("x-labels"));
        assertFalse(context.get("currentDate").has("x-labels"));
        assertFalse(context.has("channel"));
    }
}
