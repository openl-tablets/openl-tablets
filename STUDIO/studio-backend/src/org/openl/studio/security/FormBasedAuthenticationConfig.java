package org.openl.studio.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;

import org.openl.studio.security.pat.filter.PatAuthenticationFilter;

// CrossSiteRequestFilter (web.xml) guards /rest/*, /mcp/* and /login against cross-site requests by the Origin and
// Sec-Fetch-Site headers, so the token-based CSRF protection of Spring Security is not needed on top of it.
@Configuration
@ConditionalOnExpression("'${user.mode}' == 'ad' || '${user.mode}' == 'multi'")
@SuppressWarnings("java:S4502")
public class FormBasedAuthenticationConfig {

    // REST endpoints and the WebSocket handshake - also accept Personal Access Tokens
    @Bean
    @Order(1)
    public SecurityFilterChain restEndpointsFilterChain(HttpSecurity http,
                                                        PatAuthenticationFilter patAuthenticationFilter) throws Exception {
        return http
                .securityMatcher(RequestMatchers.apiPatterns())
                .csrf(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .httpBasic(basic -> basic.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .addFilterBefore(patAuthenticationFilter, BasicAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .build();
    }

    // All other patterns - catch-all
    @Bean
    @Order(2)
    public SecurityFilterChain defaultFilterChain(
            HttpSecurity http, SessionRegistry sessionRegistry) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(form -> form.loginPage("/login").permitAll())
                .logout(logout -> logout.logoutUrl("/logout").permitAll())
                // The sign-in session must be tracked in the SessionRegistry: the online user marker is
                // calculated from it. -1 keeps the number of concurrent sessions unlimited.
                .sessionManagement(session -> session.maximumSessions(-1).sessionRegistry(sessionRegistry))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .build();
    }
}
