package com.example.orderservice.infrastructure.security;

import com.example.orderservice.domain.model.CustomerId;
import com.example.orderservice.domain.model.Money;
import com.example.orderservice.domain.model.Order;
import com.example.orderservice.domain.model.OrderId;
import com.example.orderservice.domain.model.OrderLine;
import com.example.orderservice.domain.model.OrderPricing;
import com.example.orderservice.domain.model.OrderStatus;
import com.example.orderservice.domain.model.ProductId;
import com.example.orderservice.domain.model.Quantity;
import com.example.orderservice.domain.port.OrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class OrderSecurityTest {

    @Test
    void ownerCanReadCancelOtherCannotAdminCan() {
        Order order = order(7);
        OrderSecurity security = new OrderSecurity(new FixedOrderRepository(order));

        JwtAuthenticationToken owner = token("7", "orders.read");
        JwtAuthenticationToken other = token("8", "orders.read");
        JwtAuthenticationToken admin = token("8", "orders.admin", "ROLE_ADMIN");

        assertThat(security.canRead("order-1", owner)).isTrue();
        assertThat(security.canCancel("order-1", owner)).isTrue();
        assertThat(security.canRead("order-1", other)).isFalse();
        assertThat(security.canCancel("order-1", other)).isFalse();
        assertThat(security.canRead("order-1", admin)).isTrue();
        assertThat(security.isAdmin(admin)).isTrue();
    }

    @Test
    void resolvesCustomerFromClaimOrNumericSubject() {
        Jwt claim = Jwt.withTokenValue("t").header("alg", "RS256").subject("uuid").claim("customer_id", "7").build();
        Jwt numericSub = Jwt.withTokenValue("t").header("alg", "RS256").subject("7").build();

        assertThat(CustomerIdResolver.resolve(claim).value()).isEqualTo(7L);
        assertThat(CustomerIdResolver.resolve(numericSub).value()).isEqualTo(7L);
    }

    private JwtAuthenticationToken token(String sub, String... authorities) {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "RS256").subject(sub).build();
        return new JwtAuthenticationToken(
                jwt,
                java.util.Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList(),
                sub);
    }

    private Order order(long customerId) {
        Money money = new Money(new BigDecimal("49.99"), "USD");
        OrderPricing pricing = new OrderPricing(money, Money.zero("USD"), Money.zero("USD"), Money.zero("USD"));
        return Order.restore(
                new OrderId("order-1"),
                new CustomerId(customerId),
                List.of(new OrderLine(new ProductId("keyboard"), "Keyboard", new Quantity(1), money)),
                Instant.now(),
                pricing,
                OrderStatus.PLACED,
                null,
                List.of());
    }

    static final class FixedOrderRepository implements OrderRepository {
        private final Order order;

        FixedOrderRepository(Order order) {
            this.order = order;
        }

        @Override
        public Order save(Order order) {
            return order;
        }

        @Override
        public Optional<Order> findById(OrderId id) {
            return id.value().equals(order.id().value()) ? Optional.of(order) : Optional.empty();
        }
    }
}
