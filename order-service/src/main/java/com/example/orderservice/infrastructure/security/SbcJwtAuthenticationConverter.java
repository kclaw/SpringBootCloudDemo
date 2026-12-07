package com.example.orderservice.infrastructure.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * OAuth2 `scope` -> SCOPE_*; OIDC roles -> ROLE_*. Supports Keycloak-style
 * realm_access.roles / resource_access.*.roles plus generic `roles`.
 */
public final class SbcJwtAuthenticationConverter {

    private SbcJwtAuthenticationConverter() { }

    public static JwtAuthenticationConverter create() {
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
        scopes.setAuthorityPrefix("SCOPE_");
        scopes.setAuthoritiesClaimName("scope");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Set<GrantedAuthority> authorities = new HashSet<>(scopes.convert(jwt));
            authorities.addAll(roles(jwt));
            return authorities;
        });
        return converter;
    }

    private static Collection<GrantedAuthority> roles(Jwt jwt) {
        Set<GrantedAuthority> out = new HashSet<>();
        addRoles(out, jwt.getClaim("roles"));
        Map<String, Object> realmAccess = jwt.getClaim("realm_access");
        if (realmAccess != null) {
            addRoles(out, realmAccess.get("roles"));
        }
        Map<String, Object> resourceAccess = jwt.getClaim("resource_access");
        if (resourceAccess != null) {
            for (Object value : resourceAccess.values()) {
                if (value instanceof Map<?, ?> m) {
                    addRoles(out, m.get("roles"));
                }
            }
        }
        return out;
    }

    private static void addRoles(Set<GrantedAuthority> out, Object value) {
        if (value instanceof Collection<?> roles) {
            for (Object role : roles) {
                if (role instanceof String s && !s.isBlank()) {
                    String name = s.toUpperCase();
                    out.add(new SimpleGrantedAuthority(name.startsWith("ROLE_") ? name : "ROLE_" + name));
                }
            }
        } else if (value instanceof String s && !s.isBlank()) {
            String name = s.toUpperCase();
            out.add(new SimpleGrantedAuthority(name.startsWith("ROLE_") ? name : "ROLE_" + name));
        }
    }
}
