package com.example.userservice;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Simulates a legacy CRM endpoint with its own (foreign) model.
 * order-service ACL translates it. Security still requires a JWT; this
 * endpoint requires `customer.read` for service-to-service calls.
 *
 * <p>Customer ids are provisioned by {@link CustomerIdProvisioner} for
 * self-registered Keycloak users. The directory is deterministic and has no
 * database, so every positive id is a known customer; legacy ids (1..1000)
 * keep their original synthetic data. Only non-positive ids are unknown.</p>
 */
@RestController
@RequestMapping("/legacy/users")
public class LegacyUserController {

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('SCOPE_customer.read') or hasRole('ADMIN')")
    public LegacyUserView get(@PathVariable long id) {
        if (id < 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "no such user");
        }
        String subscription = switch ((int) (id % 3)) {
            case 0 -> "G";
            case 1 -> "S";
            default -> "N";
        };
        String accountStatus = (id % 10 == 9) ? "I" : "A";
        return new LegacyUserView(id, "User " + id, accountStatus, subscription);
    }

    public record LegacyUserView(
            @com.fasterxml.jackson.annotation.JsonProperty("user_id") long userId,
            @com.fasterxml.jackson.annotation.JsonProperty("full_name") String fullName,
            @com.fasterxml.jackson.annotation.JsonProperty("account_status") String accountStatus,
            @com.fasterxml.jackson.annotation.JsonProperty("subscription_code") String subscriptionCode) {
    }
}
