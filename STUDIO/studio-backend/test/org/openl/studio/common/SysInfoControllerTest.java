package org.openl.studio.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import jakarta.servlet.http.Cookie;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletContext;

import org.openl.studio.common.projection.FieldProjectionSupport;
import org.openl.studio.config.ObjectMapperConfig;

/**
 * The public HTTP information echoes no cookie value and no credential, so a script on the page cannot read the
 * HttpOnly session cookie or the authorization of the request through it.
 *
 * @author Yury Molchan
 */
class SysInfoControllerTest {

    private static final String SESSION_ID = "SECRET-SESSION-ID";
    private static final String CREDENTIALS = "Basic YWRtaW46YWRtaW4=";
    private static final String PROXY_CREDENTIALS = "Bearer PROXY-TOKEN";

    private final ObjectMapper objectMapper = new ObjectMapperConfig().objectMapper(new FieldProjectionSupport());

    @Test
    void cookieValuesAndCredentialsAreMasked() throws Exception {
        var request = request();
        request.setCookies(new Cookie("JSESSIONID", SESSION_ID));
        var headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, "JSESSIONID=" + SESSION_ID);
        headers.add(HttpHeaders.AUTHORIZATION, CREDENTIALS);
        headers.add(HttpHeaders.PROXY_AUTHORIZATION, PROXY_CREDENTIALS);
        headers.add(HttpHeaders.ACCEPT, "application/json");

        var json = objectMapper.readTree(objectMapper.writeValueAsString(
                new SysInfoController().getHttpInfo(request, headers)));

        var text = json.toString();
        assertFalse(text.contains(SESSION_ID), text);
        assertFalse(text.contains(CREDENTIALS), text);
        assertFalse(text.contains(PROXY_CREDENTIALS), text);

        var cookie = json.get("Cookies").get(0);
        assertEquals("JSESSIONID", cookie.get("name").asText());
        assertEquals("***", cookie.get("value").asText());

        var echoed = json.get("Headers");
        assertEquals("[\"***\"]", echoed.get(HttpHeaders.COOKIE).toString());
        assertEquals("[\"***\"]", echoed.get(HttpHeaders.AUTHORIZATION).toString());
        assertEquals("[\"***\"]", echoed.get(HttpHeaders.PROXY_AUTHORIZATION).toString());
        assertEquals("[\"application/json\"]", echoed.get(HttpHeaders.ACCEPT).toString());
    }

    @Test
    void requestWithoutCookiesHasNoCookies() {
        var request = request();

        var info = new SysInfoController().getHttpInfo(request, new HttpHeaders());

        assertNull(info.get("Cookies"));
    }

    private static MockHttpServletRequest request() {
        var context = new MockServletContext() {
            @Override
            public String getVirtualServerName() {
                return "localhost";
            }
        };
        return new MockHttpServletRequest(context, "GET", "/rest/public/info/http.json");
    }
}
