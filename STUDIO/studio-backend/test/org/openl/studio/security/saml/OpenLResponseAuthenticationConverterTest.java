package org.openl.studio.security.saml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.opensaml.core.xml.XMLObject;
import org.opensaml.core.xml.schema.XSAny;
import org.opensaml.core.xml.schema.XSString;
import org.opensaml.saml.saml2.core.Assertion;
import org.opensaml.saml.saml2.core.Attribute;
import org.opensaml.saml.saml2.core.AttributeStatement;
import org.opensaml.saml.saml2.core.NameID;
import org.opensaml.saml.saml2.core.Response;
import org.opensaml.saml.saml2.core.Subject;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.saml2.provider.service.authentication.DefaultSaml2AuthenticatedPrincipal;
import org.springframework.security.saml2.provider.service.authentication.OpenSaml5AuthenticationProvider;
import org.springframework.security.saml2.provider.service.authentication.Saml2AuthenticationToken;
import org.springframework.security.saml2.provider.service.registration.RelyingPartyRegistration;

import org.openl.rules.security.SimpleUser;

class OpenLResponseAuthenticationConverterTest {

    private final MockEnvironment properties = new MockEnvironment()
            .withProperty("security.saml.attribute.username", "")
            .withProperty("security.saml.attribute.first-name", "givenName")
            .withProperty("security.saml.attribute.last-name", "sn")
            .withProperty("security.saml.attribute.display-name", "displayName")
            .withProperty("security.saml.attribute.email", "mail")
            .withProperty("security.saml.attribute.groups", "groups");
    private final AtomicReference<SimpleUser> synced = new AtomicReference<>();
    private final List<Object> mapped = new ArrayList<>();

    @Test
    void signsInTheUserTheAssertionNamesWithTheGrantedPrivileges() throws Exception {
        var authentication = converter().convert(response("john",
                attribute("givenName", string("John")),
                attribute("sn", any("Smith")),
                attribute("displayName", dom("John Smith")),
                attribute("mail", string("john@example.com")),
                attribute("groups", string("Analysts"), string("Testers"))));

        var user = synced.get();
        assertEquals("john", user.getUsername());
        assertEquals("John", user.getFirstName());
        assertEquals("Smith", user.getLastName());
        assertEquals("John Smith", user.getDisplayName());
        assertEquals("john@example.com", user.getEmail());
        assertEquals(List.of("john", List.of(authority("Analysts"), authority("Testers"))), mapped);

        var principal = (DefaultSaml2AuthenticatedPrincipal) authentication.getPrincipal();
        assertEquals("john", principal.getName());
        assertEquals("idp", principal.getRelyingPartyRegistrationId());
        assertEquals("<Response/>", authentication.getSaml2Response());
        assertEquals(List.of(authority("Viewers")), List.copyOf(authentication.getAuthorities()));
    }

    @Test
    void takesTheUserNameFromTheAttributeConfiguredForIt() {
        properties.setProperty("security.saml.attribute.username", "uid");

        converter().convert(response("AAdzZWNyZXQxH", attribute("uid", string("jsmith"))));

        assertEquals("jsmith", synced.get().getUsername());
    }

    @Test
    void takesTheFirstValueThatIsNotBlankAndTrimsIt() throws Exception {
        converter().convert(response("john",
                attribute("givenName", string("  "), string(null), dom(null), string(" John "), string("Johnny")),
                attribute("groups", string(" Analysts "), string(""))));

        assertEquals("John", synced.get().getFirstName());
        assertEquals(List.of("john", List.of(authority("Analysts"))), mapped);
    }

    @Test
    void ignoresTheAttributesNotConfigured() {
        properties.setProperty("security.saml.attribute.groups", "");

        converter().convert(response("john",
                attribute("cn", string("Johnny")),
                attribute("groups", string("Analysts")),
                attribute("", string("Administrators"))));

        var user = synced.get();
        assertNull(user.getFirstName());
        assertNull(user.getLastName());
        assertNull(user.getEmail());
        assertEquals(List.of("john", List.of()), mapped);
    }

    private OpenLResponseAuthenticationConverter converter() {
        return new OpenLResponseAuthenticationConverter(properties, synced::set, (name, authorities) -> {
            mapped.add(name);
            mapped.add(List.copyOf(authorities));
            return List.<GrantedAuthority>of(authority("Viewers"));
        });
    }

    private static OpenSaml5AuthenticationProvider.ResponseToken response(String nameId, Attribute... attributes) {
        var statement = mock(AttributeStatement.class);
        when(statement.getAttributes()).thenReturn(List.of(attributes));
        var name = mock(NameID.class);
        when(name.getValue()).thenReturn(nameId);
        var subject = mock(Subject.class);
        when(subject.getNameID()).thenReturn(name);
        var assertion = mock(Assertion.class);
        when(assertion.getSubject()).thenReturn(subject);
        when(assertion.getAttributeStatements()).thenReturn(List.of(statement));
        var response = mock(Response.class);
        when(response.getAssertions()).thenReturn(List.of(assertion));

        var registration = mock(RelyingPartyRegistration.class);
        when(registration.getRegistrationId()).thenReturn("idp");
        var token = mock(Saml2AuthenticationToken.class);
        when(token.getRelyingPartyRegistration()).thenReturn(registration);
        when(token.getSaml2Response()).thenReturn("<Response/>");
        var responseToken = mock(OpenSaml5AuthenticationProvider.ResponseToken.class);
        when(responseToken.getResponse()).thenReturn(response);
        when(responseToken.getToken()).thenReturn(token);
        return responseToken;
    }

    private static Attribute attribute(String name, XMLObject... values) {
        var attribute = mock(Attribute.class);
        when(attribute.getName()).thenReturn(name);
        when(attribute.getAttributeValues()).thenReturn(List.of(values));
        return attribute;
    }

    private static XMLObject string(String value) {
        var string = mock(XSString.class);
        when(string.getValue()).thenReturn(value);
        return string;
    }

    private static XMLObject any(String value) {
        var any = mock(XSAny.class);
        when(any.getTextContent()).thenReturn(value);
        return any;
    }

    private static XMLObject dom(String value) throws Exception {
        var object = mock(XMLObject.class);
        if (value != null) {
            var element = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
                    .createElement("AttributeValue");
            element.setTextContent(value);
            when(object.getDOM()).thenReturn(element);
        }
        return object;
    }

    private static GrantedAuthority authority(String name) {
        return new SimpleGrantedAuthority(name);
    }

}
