package org.openl.rules.openapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.junit.jupiter.api.Test;

/**
 * Finds what a {@code $ref} of an OpenAPI document points to.
 */
class OpenAPIRefResolverTest {

    private static final String PET = "#/components/schemas/Pet";

    private final Schema<?> pet = new ObjectSchema().addProperty("name", new StringSchema());
    private final OpenAPI openAPI = new OpenAPI().components(new Components().addSchemas("Pet", pet)
            .addSchemas("Alias", new Schema<>().$ref(PET))
            .addSchemas("Loop", new Schema<>().$ref("#/components/schemas/Back"))
            .addSchemas("Back", new Schema<>().$ref("#/components/schemas/Loop"))
            .addResponses("NotFound", new ApiResponse().description("Not found")));
    private final OpenAPIRefResolver resolver = new OpenAPIRefResolver(openAPI);

    @Test
    void findsWhatAReferencePointsTo() {
        assertSame(pet, resolver.resolve(PET));
        assertEquals("Not found",
                ((ApiResponse) resolver.resolve("#/components/responses/NotFound")).getDescription());
    }

    @Test
    void followsAReferenceToAReference() {
        Schema<?> schema = new Schema<>().$ref("#/components/schemas/Alias");

        assertSame(pet, resolver.resolve(schema, Schema::get$ref));
    }

    @Test
    void keepsAnObjectThatIsNoReference() {
        assertSame(pet, resolver.resolve(pet, Schema::get$ref));
        assertNull(resolver.<Schema<?>>resolve(null, Schema::get$ref));
    }

    @Test
    void tellsAReferenceToNothing() {
        var notFound = new AtomicInteger();
        Schema<?> schema = new Schema<>().$ref("#/components/schemas/Missing");

        assertNull(resolver.resolve(schema, Schema::get$ref, notFound::incrementAndGet));
        assertEquals(1, notFound.get());
        assertNull(resolver.resolve("#/components/missing/Pet"));
        assertNull(resolver.resolve("#/"));
    }

    @Test
    void tellsReferencesThatPointToEachOther() {
        var notFound = new AtomicInteger();
        Schema<?> schema = new Schema<>().$ref("#/components/schemas/Loop");

        assertNull(resolver.resolve(schema, Schema::get$ref, notFound::incrementAndGet));
        assertEquals(1, notFound.get());
    }

    @Test
    void collectsThePropertiesOfTheComposedSchemas() {
        var age = new IntegerSchema();
        var owner = new StringSchema();
        var composed = new ComposedSchema();
        composed.addAllOfItem(new Schema<>().$ref("#/components/schemas/Alias"));
        composed.addAllOfItem(new ObjectSchema().addProperty("age", age));
        composed.addProperty("owner", owner);
        openAPI.getComponents().addSchemas("Dog", composed);

        var properties = resolver.resolveAllProperties(new Schema<>().$ref("#/components/schemas/Dog"),
                new IdentityHashMap<>());

        assertEquals(Map.of("name", pet.getProperties().get("name"), "age", age, "owner", owner), properties);
    }

    @Test
    void collectsThePropertiesOfASchemaComposedOfItself() {
        var cat = new ComposedSchema();
        cat.addAllOfItem(new Schema<>().$ref("#/components/schemas/Cat"));
        cat.addProperty("lives", new IntegerSchema());
        openAPI.getComponents().addSchemas("Cat", cat);

        var properties = resolver.resolveAllProperties(new Schema<>().$ref("#/components/schemas/Cat"),
                new IdentityHashMap<>());

        assertEquals(cat.getProperties(), properties);
    }
}
