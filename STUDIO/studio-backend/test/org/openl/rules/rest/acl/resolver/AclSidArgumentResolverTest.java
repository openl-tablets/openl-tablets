package org.openl.rules.rest.acl.resolver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Serializable;

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.acls.domain.GrantedAuthoritySid;
import org.springframework.security.acls.domain.PrincipalSid;
import org.springframework.security.acls.model.Sid;
import org.springframework.web.context.request.ServletWebRequest;

/**
 * A handler argument of the {@link Sid} type is read from the {@code sid} and {@code principal} request parameters.
 */
class AclSidArgumentResolverTest {

    private final AclSidArgumentResolver resolver = new AclSidArgumentResolver();

    @SuppressWarnings("unused")
    private void handler(Sid sid, Object object, Serializable serializable, PrincipalSid principalSid) {
        // Only the parameters are read: they are the arguments the resolver is asked about.
    }

    private static MethodParameter parameter(int index) throws NoSuchMethodException {
        var method = AclSidArgumentResolverTest.class.getDeclaredMethod("handler",
                Sid.class,
                Object.class,
                Serializable.class,
                PrincipalSid.class);
        return new MethodParameter(method, index);
    }

    @Test
    void resolvesOnlyASid() throws Exception {
        assertTrue(resolver.supportsParameter(parameter(0)));
        assertFalse(resolver.supportsParameter(parameter(1)));
        assertFalse(resolver.supportsParameter(parameter(2)));
        assertFalse(resolver.supportsParameter(parameter(3)));
    }

    @Test
    void readsAUserOrAGroup() throws Exception {
        var request = new MockHttpServletRequest();
        request.setParameter("sid", "jdoe");
        request.setParameter("principal", "true");
        assertEquals(new PrincipalSid("jdoe"),
                resolver.resolveArgument(parameter(0), null, new ServletWebRequest(request), null));

        request.setParameter("principal", "false");
        assertEquals(new GrantedAuthoritySid("Testers"), resolver.resolveArgument(parameter(0),
                null,
                new ServletWebRequest(withSid(request, "Testers")),
                null));
    }

    @Test
    void readsNothingWithoutASid() throws Exception {
        assertNull(resolver.resolveArgument(parameter(0),
                null,
                new ServletWebRequest(new MockHttpServletRequest()),
                null));
    }

    private static MockHttpServletRequest withSid(MockHttpServletRequest request, String sid) {
        request.setParameter("sid", sid);
        return request;
    }
}
