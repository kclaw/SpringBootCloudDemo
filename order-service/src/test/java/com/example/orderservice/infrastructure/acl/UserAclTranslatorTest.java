package com.example.orderservice.infrastructure.acl;

import com.example.orderservice.domain.model.Customer;
import com.example.orderservice.domain.model.MembershipLevel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserAclTranslatorTest {

    private final UserAclTranslator translator = new UserAclTranslator();

    @Test
    void translatesExternalCodesIntoInternalLanguage() {
        Customer customer = translator.translate(
                new LegacyUserResponse(7L, "Ada Lovelace", "A", "G"));

        assertThat(customer.id().value()).isEqualTo(7L);
        assertThat(customer.displayName()).isEqualTo("Ada Lovelace");
        assertThat(customer.level()).isEqualTo(MembershipLevel.PREMIUM);
        assertThat(customer.active()).isTrue();
    }

    @Test
    void mapsExternalInactiveStatus() {
        Customer customer = translator.translate(
                new LegacyUserResponse(9L, "Grace Hopper", "I", "S"));

        assertThat(customer.active()).isFalse();
        assertThat(customer.level()).isEqualTo(MembershipLevel.PLUS);
    }

    @Test
    void unknownSubscriptionCodeFallsBackToBasic() {
        Customer customer = translator.translate(
                new LegacyUserResponse(10L, "Alan Turing", "A", "X"));

        assertThat(customer.level()).isEqualTo(MembershipLevel.BASIC);
    }

    @Test
    void blankNameGetsSafeDisplayName() {
        Customer customer = translator.translate(
                new LegacyUserResponse(11L, "  ", "A", "N"));

        assertThat(customer.displayName()).isEqualTo("Customer 11");
    }
}
