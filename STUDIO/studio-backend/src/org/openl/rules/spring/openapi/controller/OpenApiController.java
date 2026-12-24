package org.openl.rules.spring.openapi.controller;

import java.net.URI;
import jakarta.servlet.http.HttpServletRequest;

import com.fasterxml.jackson.core.io.JsonStringEncoder;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import org.openl.rules.openapi.OpenAPIConfiguration;
import org.openl.rules.spring.openapi.OpenApiUtils;
import org.openl.rules.spring.openapi.service.OpenApiSpringMvcReaderImpl;

/**
 * OpenAPI Controller
 */
@Controller
@Hidden
@RequiredArgsConstructor
public class OpenApiController {

    /** Where the documentation is drawn, as an address within the application. */
    private static final String UI_PATH = "/api-docs";

    /** How the address of the API stands in the generated document. */
    private static final String SERVER_URL = '"' + OpenApiUtils.SERVER_URL + '"';

    private final OpenApiSpringMvcReaderImpl openApiSpringMvcReader;
    private volatile String openApi;

    /**
     * Gets generated OpenAPI schema as JSON string.
     *
     * <p>The schema is generated once, never while the OpenAPI schema of a project is generated. Its server is the
     * address the request was sent to, so a client calls the API at the host, port and scheme it reached it by.
     *
     * @return json string
     */
    @GetMapping(value = "/openapi.json", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    public String openApi() {
        if (openApi == null) {
            synchronized (this) {
                if (openApi == null) {
                    // The OpenAPI schema of a project is generated with other converters in the swagger registry,
                    // which it swaps while it holds this lock. The reader resolves its schemas by the same registry.
                    synchronized (OpenAPIConfiguration.class) {
                        openApi = openApiSpringMvcReader.read();
                    }
                }
            }
        }
        return openApi.replace(SERVER_URL, quoted(OpenApiUtils.getRequestBasePath()));
    }

    private static String quoted(String value) {
        return '"' + new String(JsonStringEncoder.getInstance().quoteAsString(value)) + '"';
    }

    /**
     * Points a reader at the screen the documentation is drawn on.
     *
     * <p>The documentation used to be a page of its own, served from here. It is a screen of the application
     * now, so this address answers with where that screen is, and a link kept to it still leads there.
     *
     * @param request the request, read for the path the application is served under
     * @return the address of the screen
     */
    @GetMapping("/api-docs")
    public ResponseEntity<Void> getUi(HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(request.getContextPath() + UI_PATH))
                .build();
    }

}
