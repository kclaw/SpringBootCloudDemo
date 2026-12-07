package com.example.orderservice.infrastructure.security;

import com.example.orderservice.domain.model.CustomerId;
import com.example.orderservice.domain.model.OrderId;
import com.example.orderservice.domain.port.OrderRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;

/**
 * Object-level authorization for the Order aggregate. `orders.read` /
 * `orders.cancel` are necessary but not sufficient: caller must own order or
 * be admin. Uses write-side `OrderRepository`, not eventually consistent read model.
 */
@Component("orderSecurity")
public class OrderSecurity {

    private final OrderRepository orders;

    public OrderSecurity(OrderRepository orders) {
        this.orders = orders;
    }

    public boolean canRead(String orderId, Authentication authentication) {
        if (isAdmin(authentication)) {
            return true;
        }
        return canAccess(orderId, authentication);
    }

    public boolean canCancel(String orderId, Authentication authentication) {
        return canRead(orderId, authentication);
    }

    public boolean isAdmin(Authentication authentication) {
        if (authentication == null) {
            return false;
        }
        boolean adminRole = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(a -> a.equals("ROLE_ADMIN") || a.equals("ROLE_ORDERS_ADMIN"));
        boolean adminScope = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(a -> a.equals("SCOPE_orders.admin"));
        return adminRole || adminScope;
    }

    private boolean canAccess(String orderId, Authentication authentication) {
        CustomerId requester = CustomerIdResolver.resolve(authentication);
        return orders.findById(new OrderId(orderId))
                .map(order -> order.customerId().equals(requester))
                .orElse(false);
    }
}
