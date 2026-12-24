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
            "trailing/ -> trailing/",
            "administration/rates -> administration/rates",
            "v1/admin -> v1/admin",
            "Admin/rates -> Admin/rates",
            "a/../b -> b"})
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

    @ParameterizedTest
    @CsvSource(delimiterString = "->", value = {
            "admin -> admin",
            "/admin/ -> admin/",
            "admin/info/rates -> admin/info/rates",
            "x/../admin/info/s -> admin/info/s",
            "./admin/deploy -> admin/deploy"})
    void rejectsAUrlOfTheAdministration(String url, String address) {
        var e = assertThrows(IllegalArgumentException.class, () -> URLHelper.processURL(url));
        assertEquals(
                ("Service URL '%s' leads to '%s', which is reserved for the administration. "
                        + "Set another URL in rules-deploy.xml.").formatted(url, address),
                e.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"../x", "x/../../admin", "..", "x/..", "/x/../"})
    void rejectsAUrlLeadingOutOfTheApplication(String url) {
        var e = assertThrows(IllegalArgumentException.class, () -> URLHelper.processURL(url));
        assertEquals(
                "Service URL '%s' leads out of the application. Set a URL such as 'my-service' in rules-deploy.xml."
                        .formatted(url),
                e.getMessage());
    }
}
