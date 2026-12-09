package org.openl.rules.spring.openapi.app170;

import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AController {

    @GetMapping("/a")
    @ApiResponse(responseCode = "204", description = "OK")
    public void a() {
    }
}
