package com.example.userservice;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/users")
public class UserController {

    @Value("${server.port}")
    private String port;

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('SCOPE_users.read') and @userSecurity.canRead(#id, authentication)")
    public Map<String, Object> getUser(@PathVariable Long id, Authentication authentication) {
        return Map.of(
                "id", id,
                "name", "User " + id,
                "servedBy", "user-service:" + port
        );
    }
}
