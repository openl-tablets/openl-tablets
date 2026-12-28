package org.openl.rules.ruleservice.publish.jaxrs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import org.junit.jupiter.api.Test;

import org.openl.classloader.OpenLClassLoader;
import org.openl.rules.openapi.OpenAPIConfiguration;

/**
 * The request object of a rule with several parameters takes its description from the request body in the OpenAPI
 * file of the project.
 */
class RequestDescriptionOpenApiTest {

    @SuppressWarnings("unused")
    public interface Service {
        Double premium(Integer age, Double rate);
    }

    @Test
    void describesTheRequestAndItsFields() throws Exception {
        var request = publishedRequest("""
                application/json:
                  schema:
                    $ref: '#/components/schemas/Alias'
                """);

        assertEquals("What the premium is calculated from", request.getDescription());
        assertEquals("Age of the driver", request.getProperties().get("arg0").getDescription());
        assertNull(request.getProperties().get("arg1").getDescription());
    }

    @Test
    void describesTheRequestOfASchemaWrittenInPlace() throws Exception {
        var request = publishedRequest("""
                application/json:
                  schema:
                    type: object
                    description: Written in place
                """);

        assertEquals("Written in place", request.getDescription());
    }

    /** OpenAPI 3.1 allows a description next to a reference. OpenAPI 3.0 ignores it. */
    @Test
    void prefersTheDescriptionNextToAReference() throws Exception {
        var content = """
                application/json:
                  schema:
                    $ref: '#/components/schemas/Alias'
                    description: Written for the request
                """;

        assertEquals("Written for the request", publishedRequest("3.1.0", content).getDescription());
        assertEquals("What the premium is calculated from", publishedRequest("3.0.1", content).getDescription());
    }

    @Test
    void describesAFieldByTheSchemaItRefersTo() throws Exception {
        var request = publishedRequest("""
                application/json:
                  schema:
                    type: object
                    properties:
                      arg0:
                        $ref: '#/components/schemas/Age'
                """);

        assertEquals("Age in full years", request.getProperties().get("arg0").getDescription());
    }

    @Test
    void ignoresAReferenceThatLeadsToNoSchema() throws Exception {
        var request = publishedRequest("""
                application/json:
                  schema:
                    type: object
                    properties:
                      arg0:
                        $ref: '#/components/schemas/Unknown'
                      arg1:
                        $ref: '#/components/schemas/Loop'
                """);

        assertNull(request.getProperties().get("arg0").getDescription());
        assertNull(request.getProperties().get("arg1").getDescription());
    }

    @Test
    void keepsTheRequestWithoutADescription() throws Exception {
        assertNull(publishedRequest("""
                application/json:
                  schema:
                    type: object
                    description: ' '
                """).getDescription());
        // The file describes no schema of the body, or a body of another type only
        assertNull(publishedRequest("application/json: {}").getDescription());
        assertNull(publishedRequest("""
                text/plain:
                  schema:
                    type: string
                    description: Plain text
                """).getDescription());
    }

    private static Schema<?> publishedRequest(String content) throws Exception {
        return publishedRequest("3.0.1", content);
    }

    /** Publishes a service. The OpenAPI file of its project has the given content of the request body. */
    private static Schema<?> publishedRequest(String version, String content) throws Exception {
        var projectFile = new OpenAPIV3Parser().readContents("""
                openapi: %s
                info:
                  title: Rules
                  version: 1.0.0
                paths:
                  /premium:
                    post:
                      requestBody:
                        content:
                %s
                      responses:
                        '200':
                          description: OK
                components:
                  schemas:
                    Alias:
                      $ref: '#/components/schemas/Driver'
                    Age:
                      type: integer
                      description: Age in full years
                    Loop:
                      $ref: '#/components/schemas/Loop'
                    Driver:
                      type: object
                      description: What the premium is calculated from
                      properties:
                        arg0:
                          type: integer
                          description: Age of the driver
                """.formatted(version, content.indent(10))).getOpenAPI();
        try (var classLoader = new OpenLClassLoader(RequestDescriptionOpenApiTest.class.getClassLoader())) {
            var enhanced = JAXRSOpenLServiceEnhancerHelper.enhanceInterface(Service.class,
                    new Object(),
                    classLoader,
                    projectFile,
                    false);
            return OpenAPIConfiguration.generateOpenAPI(enhanced, new ObjectMapper())
                    .getComponents()
                    .getSchemas()
                    .get("PremiumRequest");
        }
    }
}
