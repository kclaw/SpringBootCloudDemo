package com.example.userservice.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component("userSecurity")
public class UserSecurity {

    public boolean canRead(long id, Authentication authentication) {
        if (isAdmin(authentication)) {
            return true;
        }
        if (authentication instanceof JwtAuthenticationToken jwtAuth) {
            Jwt jwt = jwtAuth.getToken();
            Object claim = jwt.getClaim("customer_id");
            if (claim == null) claim = jwt.getClaim("customerId");
            if (claim instanceof Number n && n.longValue() == id) return true;
            if (claim instanceof String s) {
                try { return Long.parseLong(s) == id; } catch (NumberFormatException ignored) { return false; }
            }
            String subject = jwt.getSubject();
            if (subject != null && subject.matches("[0-9]+")) {
                try { return Long.parseLong(subject) == id; } catch (NumberFormatException ignored) { return false; }
            }
        }
        return false;
    }

    public boolean isAdmin(Authentication authentication) {
        if (authentication == null) return false;
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(a -> a.equals("ROLE_ADMIN") || a.equals("ROLE_USERS_ADMIN") || a.equals("SCOPE_users.admin"));
    }
}
