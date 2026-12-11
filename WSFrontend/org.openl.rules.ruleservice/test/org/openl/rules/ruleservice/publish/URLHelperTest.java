package org.openl.rules.ruleservice.publish;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class URLHelperTest {

    @ParameterizedTest
    @CsvSource(delimiterString = "->", value = {
            "deployment/project -> deployment/project",
            "/v1/deployment/project -> v1/deployment/project",
            "///rating -> rating",
            "Auto Rating/Main Project -> Auto%20Rating/Main%20Project",
            "rates+fees/50% -> rates%2Bfees/50%25",
            "a?b#c/d&e=f -> a%3Fb%23c/d%26e%3Df",
            "café -> caf%C3%A9",
            "v1/./old/../project -> v1/project",
            "trailing/ -> trailing/"})
    void makesTheAddressOfAService(String url, String address) {
        assertEquals(address, URLHelper.processURL(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/", "///"})
    void rejectsAUrlWithoutPath(String url) {
        var e = assertThrows(IllegalArgumentException.class, () -> URLHelper.processURL(url));
        assertEquals("Service URL '%s' has no path. Set a URL such as 'my-service' in rules-deploy.xml.".formatted(url),
                e.getMessage());
    }
}
