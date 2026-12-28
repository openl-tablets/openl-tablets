package org.openl.studio.common;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.openl.info.OpenLVersion;
import org.openl.info.SysInfo;
import org.openl.studio.security.IncompleteProfileAllowed;

@RestController
@RequestMapping(produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Info")
@IncompleteProfileAllowed
public class SysInfoController {

    /**
     * The address of the OpenL information. It is answered to everyone, before the sign-in as well.
     */
    public static final String OPENL_INFO_PATH = "/public/info/openl.json";

    /**
     * The address of the build information. It is answered to everyone, before the sign-in as well.
     */
    public static final String BUILD_INFO_PATH = "/public/info/build.json";

    /**
     * The text that stands for a value the HTTP information hides.
     */
    private static final String MASK = "***";

    /**
     * The request headers whose values are hidden: they carry the cookies and the credentials of the request.
     */
    private static final Set<String> SECRET_HEADERS = secretHeaders();

    @Operation(summary = "info.get-sys-info.summary", description = "info.get-sys-info.desc")
    @GetMapping("/public/info/sys.json")
    public Map<String, Object> getSysInfo() {
        return SysInfo.get();
    }

    @Operation(summary = "info.get-openl-info.summary", description = "info.get-openl-info.desc")
    @GetMapping(OPENL_INFO_PATH)
    public Map<String, String> getOpenLInfo() {
        return OpenLVersion.get();
    }

    @Operation(summary = "info.get-build-info.summary", description = "info.get-build-info.desc")
    @GetMapping(BUILD_INFO_PATH)
    public Map<Object, Object> getBuildInfo() {
        return OpenLVersion.getBuildInfo();
    }

    @Operation(summary = "info.get-http-info.summary", description = "info.get-http-info.desc")
    @GetMapping("/public/info/http.json")
    public Map<Object, Object> getHttpInfo(HttpServletRequest request,
                                           @Parameter(hidden = true) @RequestHeader HttpHeaders headers) {
        var info = new LinkedHashMap<>();

        info.put("Protocol", request.getProtocol());
        info.put("Method", request.getMethod());
        info.put("RequestURL", request.getRequestURL());

        info.put("Scheme", request.getScheme());
        info.put("Secure", request.isSecure());
        info.put("ServerName", request.getServerName());
        info.put("ServerPort", request.getServerPort());
        info.put("LocalName", request.getLocalName());
        info.put("LocalAddr", request.getLocalAddr());
        info.put("LocalPort", request.getLocalPort());
        info.put("RemoteHost", request.getRemoteHost());
        info.put("RemoteAddr", request.getRemoteAddr());
        info.put("RemotePort", request.getRemotePort());

        info.put("RequestURI", request.getRequestURI());
        info.put("ContextPath", request.getContextPath());
        info.put("ServletPath", request.getServletPath());
        info.put("PathInfo", request.getPathInfo());

        info.put("QueryString", request.getQueryString());
        info.put("Parameters", request.getParameterMap());

        var servletContext = request.getServletContext();
        var context = new LinkedHashMap<>();
        context.put("ContextPath", servletContext.getContextPath());
        context.put("ServerInfo", servletContext.getServerInfo());
        context.put("ServletContextName", servletContext.getServletContextName());
        context.put("VirtualServerName", servletContext.getVirtualServerName());
        info.put("ServletContext", context);

        // The requested session id, the cookie values and the credentials are left out on purpose: a script on the
        // page of a signed-in user could read through this endpoint the HttpOnly session cookie and the authorization.
        info.put("RequestedSessionIdValid", request.isRequestedSessionIdValid());
        info.put("RequestedSessionIdFromCookie", request.isRequestedSessionIdFromCookie());
        info.put("RequestedSessionIdFromURL", request.isRequestedSessionIdFromURL());
        info.put("Cookies", maskCookies(request.getCookies()));

        info.put("CharacterEncoding", request.getCharacterEncoding());
        info.put("ContentType", request.getContentType());
        info.put("ContentLength", request.getContentLengthLong());
        info.put("Locale", request.getLocale());
        info.put("Locales", request.getLocales());

        info.put("RemoteUser", request.getRemoteUser());
        info.put("UserPrincipal", request.getUserPrincipal());
        info.put("AuthType", request.getAuthType());

        info.put("Headers", maskHeaders(headers));

        return info;
    }

    private static Cookie @Nullable [] maskCookies(Cookie @Nullable [] cookies) {
        if (cookies == null) {
            return null;
        }
        return Arrays.stream(cookies).map(cookie -> {
            var masked = (Cookie) cookie.clone();
            masked.setValue(MASK);
            return masked;
        }).toArray(Cookie[]::new);
    }

    private static HttpHeaders maskHeaders(HttpHeaders headers) {
        var masked = new HttpHeaders();
        headers.forEach((name, values) -> masked.put(name,
                SECRET_HEADERS.contains(name) ? Collections.nCopies(values.size(), MASK) : values));
        return masked;
    }

    private static Set<String> secretHeaders() {
        var names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.addAll(List.of(HttpHeaders.COOKIE, HttpHeaders.AUTHORIZATION, HttpHeaders.PROXY_AUTHORIZATION));
        return Collections.unmodifiableSet(names);
    }
}
