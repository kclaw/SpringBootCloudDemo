package com.example.userservice;

import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Maps an OIDC subject ({@code sub}) to a stable numeric order-service
 * customer id.
 *
 * <p>Self-registered Keycloak users have no {@code customer_id} attribute and
 * a UUID subject. Deriving the id from a SHA-256 of the subject keeps it stable
 * across restarts without requiring a database in this demo, while still
 * avoiding the demo ids 7/8. Replace with a real customer table in production.</p>
 */
@Component
public class CustomerIdProvisioner {

    private static final long MIN_ID = 1000L;
    private static final long RANGE = 1_000_000_000L;

    public long customerIdFor(String subject) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(subject.getBytes(StandardCharsets.UTF_8));
            long value = ByteBuffer.wrap(digest).getLong() & Long.MAX_VALUE;
            long id = MIN_ID + Math.floorMod(value, RANGE);
            // The legacy CRM maps ids ending in 9 to an INACTIVE account. A
            // freshly registered user must be able to order, so skip those.
            return (id % 10 == 9) ? id + 1 : id;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
