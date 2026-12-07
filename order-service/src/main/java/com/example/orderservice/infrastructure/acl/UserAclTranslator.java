package com.example.orderservice.infrastructure.acl;

import com.example.orderservice.domain.model.Customer;
import com.example.orderservice.domain.model.CustomerId;
import com.example.orderservice.domain.model.MembershipLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Translation layer: external codes -> internal ubiquitous language.
 *
 *   account_status A/I            -> active true/false
 *   subscription N/S/G            -> BASIC/PLUS/PREMIUM
 *   user_id/full_name             -> CustomerId/displayName
 */
@Component
public class UserAclTranslator {

    private static final Logger log = LoggerFactory.getLogger(UserAclTranslator.class);

    public Customer translate(LegacyUserResponse response) {
        MembershipLevel level = switch (response.subscriptionCode() == null ? "" : response.subscriptionCode()) {
            case "G" -> MembershipLevel.PREMIUM;
            case "S" -> MembershipLevel.PLUS;
            case "N" -> MembershipLevel.BASIC;
            default -> {
                log.warn("Unknown subscription code '{}' for user {}, defaulting to BASIC",
                        response.subscriptionCode(), response.userId());
                yield MembershipLevel.BASIC;
            }
        };

        return new Customer(
                new CustomerId(response.userId()),
                response.fullName() == null || response.fullName().isBlank()
                        ? "Customer " + response.userId()
                        : response.fullName(),
                level,
                "A".equals(response.accountStatus()));
    }
}
