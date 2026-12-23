package org.openl.studio.common;

import java.util.concurrent.Callable;

import org.jspecify.annotations.Nullable;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Binds a request to the running test, as a request being served is bound to the thread serving it.
 *
 * @author Yury Molchan
 */
public final class CurrentRequest {

    private CurrentRequest() {
    }

    /**
     * Binds a {@code GET} request of the address.
     *
     * @param uri   the path of the request
     * @param query the query of the request, or {@code null} for none
     * @return the response being built for the request
     */
    public static MockHttpServletResponse bind(String uri, @Nullable String query) {
        var request = new MockHttpServletRequest("GET", uri);
        request.setQueryString(query);
        var response = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
        return response;
    }

    /**
     * Does the work in a request of its own on the current thread, and ends the request as the end of serving it does:
     * what the work registered with the request to be done at its end is done.
     */
    public static <T> T during(Callable<T> work) throws Exception {
        var request = new ServletRequestAttributes(new MockHttpServletRequest());
        RequestContextHolder.setRequestAttributes(request);
        try {
            return work.call();
        } finally {
            request.requestCompleted();
            RequestContextHolder.resetRequestAttributes();
        }
    }

    /** Unbinds the request, as the end of serving it does. */
    public static void reset() {
        RequestContextHolder.resetRequestAttributes();
    }
}
