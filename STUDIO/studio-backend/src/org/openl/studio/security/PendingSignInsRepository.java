package org.openl.studio.security;

import java.util.LinkedHashMap;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.jspecify.annotations.Nullable;
import org.springframework.security.saml2.core.Saml2ParameterNames;
import org.springframework.security.saml2.provider.service.authentication.AbstractSaml2AuthenticationRequest;
import org.springframework.security.saml2.provider.service.web.Saml2AuthenticationRequestRepository;
import org.springframework.web.util.WebUtils;

/**
 * Keeps the SAML sign-ins a session has started and not finished yet.
 *
 * <p>Each sign-in is found again by the relay state the identity provider sends back with its answer. So several
 * browser tabs can be at the sign-in page of the identity provider at once, and each of them is signed in when its
 * form is sent, in whatever order.
 *
 * <p>A session keeps the last {@value #KEPT} sign-ins it started. An answer to an older one, or one without a relay
 * state, is refused as one to a sign-in that was never started.
 *
 * @author Yury Molchan
 */
class PendingSignInsRepository implements Saml2AuthenticationRequestRepository<AbstractSaml2AuthenticationRequest> {

    static final int KEPT = 10;

    private static final String PENDING = PendingSignInsRepository.class.getName() + ".pending";

    @Override
    public @Nullable AbstractSaml2AuthenticationRequest loadAuthenticationRequest(HttpServletRequest request) {
        var session = request.getSession(false);
        var relayState = request.getParameter(Saml2ParameterNames.RELAY_STATE);
        if (session == null || relayState == null) {
            return null;
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            return pending(session).get(relayState);
        }
    }

    @Override
    public void saveAuthenticationRequest(@Nullable AbstractSaml2AuthenticationRequest authenticationRequest,
                                          HttpServletRequest request,
                                          HttpServletResponse response) {
        if (authenticationRequest == null || authenticationRequest.getRelayState() == null) {
            removeAuthenticationRequest(request, response);
            return;
        }
        var session = request.getSession();
        synchronized (WebUtils.getSessionMutex(session)) {
            var pending = new LinkedHashMap<>(pending(session));
            pending.put(authenticationRequest.getRelayState(), authenticationRequest);
            while (pending.size() > KEPT) {
                pending.pollFirstEntry();
            }
            session.setAttribute(PENDING, pending);
        }
    }

    @Override
    public @Nullable AbstractSaml2AuthenticationRequest removeAuthenticationRequest(HttpServletRequest request,
                                                                                    HttpServletResponse response) {
        var session = request.getSession(false);
        var relayState = request.getParameter(Saml2ParameterNames.RELAY_STATE);
        if (session == null || relayState == null) {
            return null;
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            var pending = new LinkedHashMap<>(pending(session));
            var removed = pending.remove(relayState);
            session.setAttribute(PENDING, pending);
            return removed;
        }
    }

    @SuppressWarnings("unchecked")
    private static LinkedHashMap<String, AbstractSaml2AuthenticationRequest> pending(HttpSession session) {
        var pending = session.getAttribute(PENDING);
        return pending instanceof LinkedHashMap<?, ?> map
                ? (LinkedHashMap<String, AbstractSaml2AuthenticationRequest>) map
                : new LinkedHashMap<>();
    }
}
