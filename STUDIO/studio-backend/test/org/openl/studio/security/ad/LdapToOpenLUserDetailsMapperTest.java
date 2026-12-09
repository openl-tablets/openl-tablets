package org.openl.studio.security.ad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.naming.Name;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.directory.DirContext;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ldap.core.DirContextOperations;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.ldap.userdetails.UserDetailsContextMapper;

/**
 * The user of OpenL Studio built from an Active Directory sign-in.
 *
 * @author Yury Molchan
 */
class LdapToOpenLUserDetailsMapperTest {

    private final DirContext context = mock(DirContext.class);
    @SuppressWarnings("unchecked")
    private final NamingEnumeration<SearchResult> userSearch = mock(NamingEnumeration.class);
    @SuppressWarnings("unchecked")
    private final NamingEnumeration<SearchResult> groupsSearch = mock(NamingEnumeration.class);
    private final DirContextOperations userData = mock(DirContextOperations.class);
    private LdapToOpenLUserDetailsMapper mapper;
    private Locale locale;

    @BeforeEach
    void setUp() throws NamingException {
        locale = Locale.getDefault();
        var delegate = mock(UserDetailsContextMapper.class);
        when(delegate.mapUserFromContext(any(), anyString(), any()))
                .thenReturn(new User("admin", "", List.of()));
        when(context.search(any(Name.class), anyString(), any(Object[].class), any(SearchControls.class)))
                .thenReturn(userSearch, groupsSearch);
        var environment = new MockEnvironment().withProperty("security.ad.domain", "example.com")
                .withProperty("security.ad.server-url", "ldap://localhost")
                .withProperty("security.ad.search-filter", "(userPrincipalName={0})")
                .withProperty("security.ad.group-filter", "(member:1.2.840.113556.1.4.1941:={2})");
        mapper = new LdapToOpenLUserDetailsMapper(delegate, user -> {
        }, environment, (username, authorities) -> new ArrayList<>(authorities)) {
            @Override
            DirContext bindAsUser(String bindPrincipal, String password) {
                return context;
            }
        };
        AuthenticationHolder.setAuthentication(new UsernamePasswordAuthenticationToken("ADMIN", "secret"));
    }

    @AfterEach
    void tearDown() {
        AuthenticationHolder.clear();
        Locale.setDefault(locale);
    }

    @Test
    void closesTheConnectionAfterReadingTheGroups() throws NamingException {
        when(userSearch.hasMoreElements()).thenReturn(true);

        mapper.mapUserFromContext(userData, "ADMIN", List.of());

        verify(userSearch).close();
        verify(groupsSearch).close();
        verify(context).close();
    }

    @Test
    void closesTheConnectionWhenTheAccountIsNotFound() throws NamingException {
        mapper.mapUserFromContext(userData, "ADMIN", List.of());

        verify(userSearch).close();
        verify(context).close();
    }

    @Test
    void closesTheConnectionWhenTheSearchFails() throws NamingException {
        when(userSearch.hasMoreElements()).thenReturn(true);
        when(groupsSearch.hasMore()).thenThrow(new NamingException("Connection reset"));

        mapper.mapUserFromContext(userData, "ADMIN", List.of());

        verify(groupsSearch).close();
        verify(context).close();
    }

    @Test
    void lowercasesTheUsernameRegardlessOfTheDefaultLocale() {
        Locale.setDefault(Locale.forLanguageTag("tr"));

        var user = mapper.mapUserFromContext(userData, "ADMIN", List.of());

        assertEquals("admin", user.getUsername());
    }
}
