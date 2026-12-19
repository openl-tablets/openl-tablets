package org.openl.studio.security.ad;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Hashtable;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.naming.CompositeName;
import javax.naming.ConfigurationException;
import javax.naming.Context;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.PartialResultException;
import javax.naming.directory.DirContext;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import javax.naming.ldap.InitialLdapContext;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.PropertyResolver;
import org.springframework.ldap.core.DirContextAdapter;
import org.springframework.ldap.core.DirContextOperations;
import org.springframework.ldap.core.support.DefaultDirObjectFactory;
import org.springframework.ldap.support.LdapUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.ldap.userdetails.UserDetailsContextMapper;

import org.openl.rules.security.SimpleUser;
import org.openl.util.StringUtils;

@Slf4j
public class LdapToOpenLUserDetailsMapper implements UserDetailsContextMapper {
    private final UserDetailsContextMapper delegate;
    private final Consumer<SimpleUser> syncUserData;
    private final BiFunction<String, Collection<? extends GrantedAuthority>, Collection<GrantedAuthority>> privilegeMapper;

    private final String groupFilter;

    // Fields below are needed to make additional requests to AD:
    private final String domain;
    private final String url;
    private final String rootDn;
    private final String searchFilter;

    public LdapToOpenLUserDetailsMapper(UserDetailsContextMapper delegate,
                                        Consumer<SimpleUser> syncUserData,
                                        PropertyResolver propertyResolver,
                                        BiFunction<String, Collection<? extends GrantedAuthority>, Collection<GrantedAuthority>> privilegeMapper) {
        this.delegate = delegate;
        this.syncUserData = syncUserData;
        this.privilegeMapper = privilegeMapper;
        var domainProperty = propertyResolver.getProperty("security.ad.domain");
        this.domain = StringUtils.isNotBlank(domainProperty) ? domainProperty.toLowerCase(Locale.ROOT) : null;
        this.url = propertyResolver.getProperty("security.ad.server-url");
        this.searchFilter = propertyResolver.getProperty("security.ad.search-filter");
        this.groupFilter = propertyResolver.getProperty("security.ad.group-filter");

        rootDn = this.domain == null ? null : rootDnFromDomain(this.domain);
    }

    @Override
    public UserDetails mapUserFromContext(DirContextOperations ctx,
                                          String username,
                                          Collection<? extends GrantedAuthority> authorities) {
        var userDetails = delegate.mapUserFromContext(ctx, username, authorities);

        var firstName = ctx.getStringAttribute("givenName");
        var lastName = ctx.getStringAttribute("sn");
        var email = ctx.getStringAttribute("mail");
        var displayName = ctx.getStringAttribute("displayName");
        if (StringUtils.isBlank(displayName)) {
            displayName = ctx.getStringAttribute("cn");
        }

        var userAuthorities = getAuthorities(ctx,
                username,
                userDetails.getAuthorities());

        var fixedUsername = fixCaseMatching(ctx, username);

        var simpleUser = SimpleUser.builder()
                .setFirstName(firstName)
                .setLastName(lastName)
                .setUsername(fixedUsername)
                .setPrivileges(userAuthorities)
                .setEmail(email)
                .setDisplayName(displayName)
                .build();

        syncUserData.accept(simpleUser);

        var privileges = privilegeMapper.apply(fixedUsername, userAuthorities);

        return SimpleUser.builder(simpleUser).setPrivileges(privileges).build();
    }

    private String fixCaseMatching(DirContextOperations ctx, String username) {
        return Stream.of("userPrincipalName", "sAMAccountName", "uid", "krbPrincipalName")
                .map(ctx::getStringAttribute)
                .filter(username::equalsIgnoreCase)
                .findFirst()
                .orElseGet(() -> username.toLowerCase(Locale.ROOT));
    }

    @Override
    public void mapUserToContext(UserDetails user, DirContextAdapter ctx) {
        delegate.mapUserToContext(user, ctx);
    }

    private Collection<? extends GrantedAuthority> getAuthorities(DirContextOperations ctx,
                                                                  String username,
                                                                  Collection<? extends GrantedAuthority> fallbackAuthorities) {
        Collection<? extends GrantedAuthority> userAuthorities = null;

        Authentication authentication = AuthenticationHolder.getAuthentication();
        if (authentication != null && authentication.getCredentials() instanceof String password) {
            // Try to load nested groups and primary group of a user
            userAuthorities = loadUserAuthorities(ctx, username, password);
        }

        if (userAuthorities == null) {
            // Fallback to default implementation
            userAuthorities = fallbackAuthorities;
        }
        return userAuthorities;
    }

    /**
     * Load nested groups and primary group. If error is occurred return null.
     *
     * @return Not null list if successful and null if cannot load user authorities because of an error.
     */
    // Null tells a failed directory search, which falls back to the default authorities; empty is a user in no group.
    @SuppressWarnings("java:S1168")
    private Collection<GrantedAuthority> loadUserAuthorities(DirContextOperations userData,
                                                                       String username,
                                                                       String password) {
        try {
            var bindPrincipal = createBindPrincipal(username);
            String searchRoot = rootDn != null ? rootDn : searchRootFromPrincipal(bindPrincipal);

            var context = bindAsUser(bindPrincipal, password);
            try {
                return searchAuthorities(context, userData, username, bindPrincipal, searchRoot);
            } finally {
                LdapUtils.closeContext(context);
            }
        } catch (NamingException e) {
            log.error(e.getMessage(), e);
            return null;
        }
    }

    // Null tells an account that is not found, which falls back to the default authorities.
    @SuppressWarnings("java:S1168")
    private Collection<GrantedAuthority> searchAuthorities(DirContext context,
                                                           DirContextOperations userData,
                                                           String username,
                                                           String bindPrincipal,
                                                           String searchRoot) throws NamingException {
        var searchControls = new SearchControls();
        searchControls.setSearchScope(SearchControls.SUBTREE_SCOPE);
        var searchBaseDn = LdapUtils.newLdapName(searchRoot);

        // This search must be done using DirContext with java.naming.ldap.attributes.binary attribute is set to
        // "objectSid" because in current implementation of ActiveDirectoryLdapAuthenticationProvider the object
        // "userData" contains objectSid attribute with String type and is broken.
        var userSearch = context.search(searchBaseDn, searchFilter, new Object[]{bindPrincipal, username},
                searchControls);
        try {
            if (!userSearch.hasMoreElements()) {
                log.warn("Cannot find account '{}'. Skip nested groups and primary group search.", username);
                return null;
            }
        } finally {
            userSearch.close();
        }

        // Find all groups
        var groupsSearch = context.search(searchBaseDn,
                groupFilter,
                new Object[]{bindPrincipal, username, userData.getDn()},
                searchControls);
        try {
            // Fill authorities using search result
            return collectAuthorities(groupsSearch, searchRoot);
        } finally {
            groupsSearch.close();
        }
    }

    private static Collection<GrantedAuthority> collectAuthorities(NamingEnumeration<SearchResult> groupsSearch,
                                                                   String searchRoot)
            throws NamingException {
        var authorities = new ArrayList<GrantedAuthority>();
        try {
            while (groupsSearch.hasMore()) {
                authorities.add(new SimpleGrantedAuthority(groupName(groupsSearch.next().getName(), searchRoot)));
            }
        } catch (PartialResultException e) {
            log.info("Ignoring PartialResultException with message: {}", e.getMessage(), e);
        }
        return authorities;
    }

    /**
     * The name of a group found: the value of the first part of its distinguished name.
     *
     * @param resultName the name of the group as the search found it, relative to the search root
     * @param searchRoot the distinguished name the search starts from, which names the group the search found it
     *                   at the root
     */
    static String groupName(String resultName, String searchRoot) throws NamingException {
        var dn = LdapUtils.newLdapName(LdapUtils.convertCompositeNameToString(new CompositeName(resultName)));
        if (!searchRoot.isEmpty()) {
            dn.addAll(0, LdapUtils.newLdapName(searchRoot));
        }
        return String.valueOf(dn.getRdn(dn.size() - 1).getValue());
    }

    DirContext bindAsUser(String bindPrincipal, String password) throws NamingException {
        var env = new Hashtable<String, String>();
        env.put(Context.SECURITY_AUTHENTICATION, "simple");
        env.put(Context.SECURITY_PRINCIPAL, bindPrincipal);
        env.put(Context.PROVIDER_URL, url);
        env.put(Context.SECURITY_CREDENTIALS, password);
        env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
        env.put(Context.OBJECT_FACTORIES, DefaultDirObjectFactory.class.getName());
        // To handle "Unprocessed Continuation Reference(s)" errors
        env.put(Context.REFERRAL, "follow");

        return new InitialLdapContext(env, null);
    }

    private String searchRootFromPrincipal(String bindPrincipal) throws NamingException {
        var atChar = bindPrincipal.lastIndexOf('@');

        if (atChar < 0) {
            throw new ConfigurationException("User principal '" + bindPrincipal
                    + "' does not contain the domain, and no domain has been configured");
        }

        return rootDnFromDomain(bindPrincipal.substring(atChar + 1));
    }

    private String rootDnFromDomain(String domain) {
        String[] tokens = org.springframework.util.StringUtils.tokenizeToStringArray(domain, ".");
        return Arrays.stream(tokens).map(token -> "dc=" + token).collect(Collectors.joining(","));
    }

    private String createBindPrincipal(String username) {
        if (domain == null || username.toLowerCase(Locale.ROOT).endsWith(domain)) {
            return username;
        }

        return username + "@" + domain;
    }
}
