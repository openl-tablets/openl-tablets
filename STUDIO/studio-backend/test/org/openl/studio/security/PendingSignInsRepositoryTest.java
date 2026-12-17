package org.openl.studio.security;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.saml2.provider.service.authentication.AbstractSaml2AuthenticationRequest;
import org.springframework.security.saml2.provider.service.authentication.Saml2PostAuthenticationRequest;
import org.springframework.security.saml2.provider.service.registration.RelyingPartyRegistration;

/**
 * Checks that the SAML sign-ins of one session are found again by their relay state, several at once.
 *
 * @author Yury Molchan
 */
class PendingSignInsRepositoryTest {

    private static final RelyingPartyRegistration REGISTRATION = RelyingPartyRegistration.withRegistrationId("webstudio")
            .entityId("openlstudio-saml")
            .assertionConsumerServiceLocation("http://localhost/login/saml2/sso/webstudio")
            .assertingPartyMetadata(idp -> idp.entityId("http://idp")
                    .singleSignOnServiceLocation("http://idp/sso"))
            .build();

    private final PendingSignInsRepository repository = new PendingSignInsRepository();
    private final MockHttpSession session = new MockHttpSession();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void signsInEveryTabAtTheSignInPageInWhateverOrderTheyAnswer() {
        var tab1 = start("relay-1");
        var tab2 = start("relay-2");

        assertSame(tab1, repository.loadAuthenticationRequest(answer("relay-1")));
        assertSame(tab1, repository.removeAuthenticationRequest(answer("relay-1"), response));
        assertNull(repository.loadAuthenticationRequest(answer("relay-1")));

        assertSame(tab2, repository.removeAuthenticationRequest(answer("relay-2"), response));
    }

    @Test
    void forgetsTheOldestSignInsPastTheOnesItKeeps() {
        start("relay-0");
        AbstractSaml2AuthenticationRequest last = null;
        for (var i = 1; i <= PendingSignInsRepository.KEPT; i++) {
            last = start("relay-" + i);
        }

        assertNull(repository.loadAuthenticationRequest(answer("relay-0")));
        assertSame(last, repository.loadAuthenticationRequest(answer("relay-" + PendingSignInsRepository.KEPT)));
    }

    @Test
    void refusesAnAnswerWithoutARelayStateOrASession() {
        start("relay-1");

        assertNull(repository.loadAuthenticationRequest(answer(null)));
        assertNull(repository.removeAuthenticationRequest(answer(null), response));
        var noSession = new MockHttpServletRequest("POST", "/login/saml2/sso/webstudio");
        noSession.setParameter("RelayState", "relay-1");
        assertNull(repository.loadAuthenticationRequest(noSession));
        assertNull(repository.removeAuthenticationRequest(noSession, response));
    }

    @Test
    void forgetsASignInSavedWithoutARelayState() {
        start("relay-1");

        repository.saveAuthenticationRequest(null, answer("relay-1"), response);

        assertNull(repository.loadAuthenticationRequest(answer("relay-1")));
    }

    private AbstractSaml2AuthenticationRequest start(String relayState) {
        var request = Saml2PostAuthenticationRequest.withRelyingPartyRegistration(REGISTRATION)
                .samlRequest("request-" + relayState)
                .relayState(relayState)
                .id("ARQ-" + relayState)
                .build();
        var http = new MockHttpServletRequest("GET", "/saml2/authenticate/webstudio");
        http.setSession(session);
        repository.saveAuthenticationRequest(request, http, response);
        return request;
    }

    private MockHttpServletRequest answer(@Nullable String relayState) {
        var http = new MockHttpServletRequest("POST", "/login/saml2/sso/webstudio");
        http.setSession(session);
        if (relayState != null) {
            http.setParameter("RelayState", relayState);
        }
        return http;
    }
}
