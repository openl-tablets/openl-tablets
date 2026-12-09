package org.openl.studio.security;

import java.io.IOException;
import java.util.concurrent.locks.Lock;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.web.WebAttributes;

import org.openl.rules.webstudio.web.servlet.SpringInitializer;

@Slf4j
public class SecurityFilter implements Filter {


    @Override
    public void doFilter(ServletRequest servletRequest,
                         ServletResponse servletResponse,
                         FilterChain filterChain) throws IOException, ServletException {
        if (isHealthCheck(servletRequest)) {
            filterChain.doFilter(servletRequest, servletResponse);
            return;
        }

        var sc = servletRequest.getServletContext();
        /*has been moved ahead as there is the case when step3 in wizard has a user mode choosen
          and new filterChainProxy object required but context still have an old one, see comment in the EPBDS-10752*/
        SpringInitializer.refresh(sc);
        Lock readLock = SpringInitializer.getLock(sc);
        readLock.lock();
        try {
            var filterChainProxy = SpringInitializer.getApplicationContext(sc)
                    .getBean("filterChainProxy", Filter.class);
            filterChainProxy.doFilter(servletRequest, servletResponse, filterChain);
        } catch (RuntimeException e) {
            log.error(e.getMessage(), e);
            throw e;
        } finally {
            readLock.unlock();
        }
        logAuthenticationError(servletRequest);
    }

    /**
     * Logs the failure of a sign-in that could not be checked, for example when the user directory is unavailable.
     *
     * <p>The failure is logged once: it is removed from the session, so that later requests of the session do not
     * repeat it. The sign-in page learns of the failure from its own address, not from the session.
     */
    static void logAuthenticationError(ServletRequest servletRequest) {
        if (servletRequest instanceof HttpServletRequest request) {
            var session = request.getSession(false);
            if (session != null && session.getAttribute(
                    WebAttributes.AUTHENTICATION_EXCEPTION) instanceof AuthenticationServiceException ex) {
                log.error("Authentication error.", ex);
                session.removeAttribute(WebAttributes.AUTHENTICATION_EXCEPTION);
            }
        }
    }

    private static boolean isHealthCheck(@NonNull ServletRequest servletRequest) {
        if (servletRequest instanceof HttpServletRequest request) {
            var path = request.getServletPath();
            return "/healthcheck/startup".equals(path) || "/healthcheck/readiness".equals(path);
        }
        return false;
    }
}
