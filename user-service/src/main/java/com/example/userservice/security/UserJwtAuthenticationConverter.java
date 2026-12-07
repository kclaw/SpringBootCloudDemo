package com.example.userservice.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/** OAuth2 scope + OIDC role mapping (Keycloak realm_access + generic roles). */
public final class UserJwtAuthenticationConverter {

    private UserJwtAuthenticationConverter() { }

    public static JwtAuthenticationConverter create() {
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Set<GrantedAuthority> out = new HashSet<>(scopes.convert(jwt));
            out.addAll(roles(jwt));
            return out;
        });
        return converter;
    }

    private static Collection<GrantedAuthority> roles(Jwt jwt) {
        Set<GrantedAuthority> out = new HashSet<>();
        Object roles = jwt.getClaim("roles");
        if (roles instanceof Collection<?> collection) {
            for (Object role : collection) {
                if (role instanceof String s && !s.isBlank()) {
                    out.add(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + s.toUpperCase()));
                }
            }
        }
        Object realm = jwt.getClaim("realm_access");
        if (realm instanceof java.util.Map<?, ?> m && m.get("roles") instanceof Collection<?> collection) {
            for (Object role : collection) {
                if (role instanceof String s && !s.isBlank()) {
                    out.add(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + s.toUpperCase()));
                }
            }
        }
        return out;
    }
}
