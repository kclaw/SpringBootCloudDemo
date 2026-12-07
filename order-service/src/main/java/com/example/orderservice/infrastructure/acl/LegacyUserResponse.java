package com.example.orderservice.infrastructure.acl;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The remote system's contract, kept private to the ACL.
 * Note the snake_case names and external codes - none of this leaks
 * into the domain.
 */
public record LegacyUserResponse(
        @JsonProperty("user_id") long userId,
        @JsonProperty("full_name") String fullName,
        @JsonProperty("account_status") String accountStatus,
        @JsonProperty("subscription_code") String subscriptionCode) {
}
