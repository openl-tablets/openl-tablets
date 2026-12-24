package org.openl.rules.ruleservice.servlet;

import java.io.IOException;
import java.io.InputStream;
import java.net.FileNameMap;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.annotation.WebInitParam;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import de.qaware.xff.filter.ForwardedHeaderFilter;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;

import org.openl.info.OpenLInfoLogger;
import org.openl.rules.ruleservice.api.AccessDeniedHandler;
import org.openl.rules.ruleservice.api.AuthorizationChecker;
import org.openl.rules.ruleservice.core.RuleServiceRedeployLock;
import org.openl.util.StringUtils;
import org.openl.web.CorsPolicy;

/**
 * An uber filter which process different parts of the request logic.
 * <p>
 * The reasons why it was done in one place:
 * 1. To fix the order of the processing parts. It could be defined in web.xml file, but it required additional steps
 * to support it in the SpringBoot.
 * 2. Reduce complexity by removing common parts.
 *
 * @author Yury Molchan
 */
@WebFilter(value = "/*", initParams = @WebInitParam(name = "xForwardedPrefixStrategy", value = "PREPEND"))
@Slf4j
public class RuleServicesFilter implements Filter {


    private static final Pattern ALLOWED_PATH = Pattern.compile("/[a-zA-Z0-9_-]++([./][a-zA-Z0-9_-]++)*+");
    private static final String WELCOME_PAGE = "/index.html";
    /**
     * The administration paths served without authorization: the health checks, the information on the application
     * and its default configuration, which an orchestrator, a load balancer or a monitoring tool asks. Every other
     * path under {@code /admin/}, such as the list of services or a deployment, is authorized like a call of a rule.
     */
    private static final List<String> OPEN_ADMIN_PATHS = List.of("/admin/healthcheck/",
            "/admin/info/",
            "/admin/config/");
    /**
     * What a request address must not have to be served without authorization: a {@code .} or {@code ..} segment, a
     * {@code ;} parameter, a backslash, or an encoded dot, slash or backslash.
     */
    private static final Pattern RESHAPED = Pattern.compile("(^|/)\\.{1,2}(/|$)|[;\\\\]|%(2[eEfF]|5[cC])");
    /** The most paths kept as having no static resource; more start the set over, whatever paths are asked. */
    static final int MAX_ABSENT_STATIC_PATHS = 10_000;

    /**
     * The paths that have no static resource. A rule called by GET is not looked for on the class path again, which
     * costs a search through every library.
     */
    final Set<String> absentStaticPaths = ConcurrentHashMap.newKeySet();

    private Filter xForwardedFilter;
    // Mapping from the file extension to the MIME type.
    private FileNameMap mimeMap;

    // MDC
    public static final String REQUEST_ID_KEY = "requestId";
    private String requestIdHeaderKey;

    // Security
    private AuthorizationChecker[] authorizationCheckers;
    private AccessDeniedHandler accessDeniedHandler;

    // CORS
    private CorsPolicy cors;

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
        xForwardedFilter = new ForwardedHeaderFilter();
        xForwardedFilter.init(filterConfig);

        var servletContext = filterConfig.getServletContext();
        mimeMap = servletContext::getMimeType;

        ApplicationContext appContext = SpringInitializer.getApplicationContext(servletContext);
        var env = appContext.getEnvironment();

        // MDC
        requestIdHeaderKey = StringUtils.trimToNull(env.getProperty("log.request-id.header"));

        // Security
        var checkers = appContext.getBeansOfType(AuthorizationChecker.class).values().toArray(new AuthorizationChecker[0]);
        Arrays.sort(checkers, AnnotationAwareOrderComparator.INSTANCE);
        log.info("Available Authorization checkers: {}", Arrays.toString(checkers));
        authorizationCheckers = checkers;
        accessDeniedHandler = appContext.getBeansOfType(AccessDeniedHandler.class).values().stream().min(AnnotationAwareOrderComparator.INSTANCE).get();

        //CORS
        cors = CorsPolicy.read(env);
    }

    @Override
    public void doFilter(ServletRequest req, ServletResponse resp, FilterChain chain) throws IOException, ServletException {
        xForwardedFilter.doFilter(req, resp, (request, response) -> processForwarded(request, response, chain));
    }

    private void processForwarded(ServletRequest req, ServletResponse resp, FilterChain chain) throws IOException, ServletException {

        var request = (HttpServletRequest) req;
        var response = (HttpServletResponse) resp;

        // MDC. Insert generated id in MDC for each request.
        if (requestIdHeaderKey != null) {
            var requestId = request.getHeader(requestIdHeaderKey);
            if (StringUtils.isBlank(requestId)) {
                requestId = UUID.randomUUID().toString();
            }
            response.setHeader(requestIdHeaderKey, requestId);
            MDC.put(REQUEST_ID_KEY, requestId);
            try {
                process(request, response, chain);
            } finally {
                MDC.remove(REQUEST_ID_KEY);
            }
        } else {
            process(request, response, chain);
        }
    }

    // Locking per service needs the redeployment to tell which service a request goes to.
    @SuppressWarnings("java:S1135")
    private void process(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException, ServletException {

        var method = request.getMethod();
        var path = request.getPathInfo();
        if (path == null || path.equals("/")) {
            path = WELCOME_PAGE;
        }

        // UTF-8
        if (request.getCharacterEncoding() == null) {
            // In case if charset was not set in the request.
            // UTF-8 is used as default instead of ISO-8859-1
            request.setCharacterEncoding("UTF-8");
        }

        // Static content
        if (method.equals("GET") && isAllowedPath(path) && sendStaticResource(path, response)) {
            return;
        }

        // CORS. Ahead of the security: a pre-flight carries no credentials, and a refusal must carry the CORS headers
        // for a page of an allowed origin to read it.
        if (cors.handle(request, response)) {
            return;
        }

        // Security
        if (authorizationCheckers.length > 0 && !skipAuthorization(request, path) && !isAuthorized(request)) {
            accessDeniedHandler.handle(request, response);
            return;
        }

        // Lock RuleServices until all services are available
        // TODO: Replace locking of all requests by locking per OpenL service in RuleService
        if (path.startsWith("/admin/")) { // Do not block admin functionality
            chain.doFilter(request, response);
            return;
        }
        var lock = RuleServiceRedeployLock.getInstance().getReadLock();
        lock.lock();
        try {
            chain.doFilter(request, response);
        } finally {
            lock.unlock();
        }

    }

    /**
     * Sends the static resource found by the path.
     *
     * @return true if the resource is sent, false if there is no resource with such path
     */
    private boolean sendStaticResource(String path, HttpServletResponse response) throws IOException {
        try (var resourceStream = openStaticResource(path)) {
            if (resourceStream == null) {
                return false;
            }
            response.setStatus(HttpServletResponse.SC_OK);
            var mimeType = mimeMap.getContentTypeFor(path);

            response.setContentType(mimeType);
            resourceStream.transferTo(response.getOutputStream());
            return true;
        }
    }

    /**
     * The static resource of the path, or null when there is none. A path that is not under the static folder, or
     * has {@code ..}, has none, so a resource is never read from outside that folder.
     */
    @Nullable InputStream openStaticResource(String path) {
        var name = "static" + path;
        if (!name.startsWith("static/") || name.contains("..") || absentStaticPaths.contains(path)) {
            return null;
        }
        var resourceStream = getClass().getClassLoader().getResourceAsStream(name);
        if (resourceStream == null) {
            if (absentStaticPaths.size() >= MAX_ABSENT_STATIC_PATHS) {
                absentStaticPaths.clear();
            }
            absentStaticPaths.add(path);
        }
        return resourceStream;
    }

    private boolean isAuthorized(HttpServletRequest request) {
        try {
            for (AuthorizationChecker validator : authorizationCheckers) {
                if (validator.authorize(request)) {
                    log.debug("Authorized: {} {}; by: {}", request.getMethod(), request.getRequestURL(), validator);
                    return true;
                }
            }
        } catch (Exception e) {
            log.warn("Authorization failure.", e);
        }
        return false;
    }

    /**
     * Tells whether the request is served without authorization. Only the paths of {@link #OPEN_ADMIN_PATHS} are.
     * <p>
     * A request whose address is {@linkplain #isReshaped(HttpServletRequest) reshaped} is never served without
     * authorization, whatever path it resolves to.
     *
     * @param path the path of the request inside the application, as the servlet container resolved it
     */
    static boolean skipAuthorization(HttpServletRequest request, String path) {
        return !isReshaped(request) && OPEN_ADMIN_PATHS.stream().anyMatch(path::startsWith);
    }

    /**
     * Tells whether the address of the request, as the client sent it, can be read as two different paths.
     * <p>
     * The servlet container resolves {@code .} and {@code ..} segments, drops {@code ;} parameters and decodes the
     * address before it gives the path, while a REST endpoint is found by the address as it was sent. An address
     * with such a segment, a {@code ;} parameter, a backslash, or an encoded dot, slash or backslash can so look
     * like an open path and reach a protected one.
     * <p>
     * A decision to serve a request without authorization must not be taken by the path of such a request.
     */
    public static boolean isReshaped(HttpServletRequest request) {
        return RESHAPED.matcher(request.getRequestURI()).find();
    }

    /**
     * Check the path against a traversal vulnerability.
     */
    static boolean isAllowedPath(String path) {
        return ALLOWED_PATH.matcher(path).matches();
    }

    @Override
    public void destroy() {
        OpenLInfoLogger.memStat();
        authorizationCheckers = null;
        accessDeniedHandler = null;
        mimeMap = null;
        xForwardedFilter.destroy();
        xForwardedFilter = null;
    }
}
