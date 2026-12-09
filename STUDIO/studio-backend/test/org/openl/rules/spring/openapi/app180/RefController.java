package org.openl.rules.spring.openapi.app180;

import io.swagger.v3.oas.annotations.Parameter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A handler whose parameters are references only: each reference is a parameter of its own.
 */
@RestController
public class RefController {

    @GetMapping("/refs")
    @Parameter(ref = "#/components/parameters/page")
    @Parameter(ref = "#/components/parameters/size")
    public void refs() {
    }
}
