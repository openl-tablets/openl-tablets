package org.openl.studio.security.oauth2;


import java.util.concurrent.atomic.AtomicReference;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.PropertyResolver;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.ClientRegistrations;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

import org.openl.util.StringUtils;

/**
 * Lazy ClientRegistrationRepository initialization, for the case when AS is not available for some reason.
 *
 * @author Eugene Biruk
 */
@RequiredArgsConstructor
@Slf4j
public class LazyClientRegistrationRepository implements ClientRegistrationRepository {


    private final AtomicReference<ClientRegistrationRepository> clientRegistrationRepository = new AtomicReference<>();
    private final PropertyResolver propertyResolver;

    private void init() {
        try {
            var clientRegistration = ClientRegistrations
                    .fromOidcIssuerLocation(propertyResolver.getProperty("security.oauth2.issuer-uri"))
                    .clientId(propertyResolver.getProperty("security.oauth2.client-id"))
                    .registrationId("webstudio")
                    .clientSecret(propertyResolver.getProperty("security.oauth2.client-secret"))
                    .scope(StringUtils.split(propertyResolver.getProperty("security.oauth2.scope"), ','))
                    .authorizationGrantType(
                            new AuthorizationGrantType(propertyResolver.getProperty("security.oauth2.grant-type")))
                    .build();
            clientRegistrationRepository.set(new InMemoryClientRegistrationRepository(clientRegistration));
        } catch (Exception e) {
            log.warn("The OAuth2 sign-in cannot be set up: the authorization server cannot be read.", e);
        }
    }

    @Override
    public ClientRegistration findByRegistrationId(String registrationId) {
        var repository = clientRegistrationRepository.get();
        if (repository == null) {
            synchronized (this) {
                repository = clientRegistrationRepository.get();
                if (repository == null) {
                    init();
                    repository = clientRegistrationRepository.get();
                }
            }
        }
        return repository != null ? repository.findByRegistrationId(registrationId) : null;
    }
}
