package org.openl.rules.openapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverterContextImpl;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.Test;

import org.openl.rules.context.IRulesRuntimeContext;
import org.openl.rules.lang.xls.binding.XlsModuleOpenClass;
import org.openl.rules.serialization.ProjectJacksonObjectMapperFactoryBean;
import org.openl.rules.table.properties.model.PropertyModel;
import org.openl.rules.table.properties.model.PropertyModelLoader;

/**
 * The schema of the runtime context lists the attributes of the business properties of the project of a service.
 *
 * @author Yury Molchan
 */
class RuntimeContextSchemaTest {

    @Test
    void attributesOfAProjectArePropertiesOfTheirTypes() throws Exception {
        var files = new LinkedHashMap<String, String>();
        files.put("channel.properties", "WEB=Web\nAGENT=Agent\n");
        files.put("age.properties", "@type=Integer\n@from=minAge\n");
        files.put("signed.properties", "@type=Date\n@to=signedBefore\n");
        files.put("policy.properties", "@type=String\n@is=policy\n@pattern=[A-Z]{2}\n");
        files.put("country.properties", "US=United States\nXK=Kosovo\n");
        files.put("lob.properties", "@status=disabled\n");
        files.put("nature.properties", "NEW=New\nRENEWAL=Renewal\n");
        var context = context(PropertyModelLoader.load(List.of(PropertyModel.builtIn()), files));

        assertEquals(List.of("WEB", "AGENT"), property(context, "channel").getEnum());
        assertEquals("string", property(context, "channel").getType());
        assertEquals("int32", property(context, "age").getFormat());
        assertEquals("date-time", property(context, "signed").getFormat());
        assertEquals("[A-Z]{2}", property(context, "policy").getPattern());
        assertNull(property(context, "policy").getEnum());
        assertEquals(List.of("US", "XK"), property(context, "country").getEnum());
        assertEquals(List.of("NEW", "RENEWAL"), property(context, "nature").getEnum());
        assertEquals(56, property(context, "usState").getEnum().size());
        assertFalse(context.getProperties().containsKey("origin"));
    }

    @Test
    void schemaOfAProjectWithNoBusinessPropertiesIsTheSchemaOfTheBean() throws Exception {
        var context = context(PropertyModel.builtIn());
        var bean = new ModelConverterContextImpl(OpenAPIConfiguration.getConverters(new ObjectMapper()));
        bean.resolve(new AnnotatedType(IRulesRuntimeContext.class));

        assertEquals(bean.getDefinedModels().get("DefaultRulesRuntimeContext"), context);
    }

    private static Schema<?> context(PropertyModel model) throws Exception {
        var module = mock(XlsModuleOpenClass.class);
        when(module.getPropertyModel()).thenReturn(model);
        var factory = new ProjectJacksonObjectMapperFactoryBean();
        factory.setXlsModuleOpenClass(module);
        var context = new ModelConverterContextImpl(
            OpenAPIConfiguration.getConverters(factory.createJacksonObjectMapper()));
        context.resolve(new AnnotatedType(IRulesRuntimeContext.class));
        return context.getDefinedModels().get("DefaultRulesRuntimeContext");
    }

    private static Schema<?> property(Schema<?> schema, String name) {
        return (Schema<?>) schema.getProperties().get(name);
    }
}
