package com.example.orderservice.interfaces.rest;

import com.example.orderservice.application.CancelOrderService;
import com.example.orderservice.application.OrderQueryService;
import com.example.orderservice.application.PlaceOrderCommand;
import com.example.orderservice.application.PlaceOrderService;
import com.example.orderservice.domain.model.CustomerId;
import com.example.orderservice.domain.model.OrderId;
import com.example.orderservice.infrastructure.security.CustomerIdResolver;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * CQRS + security: commands mutate, queries read only OrderQueryService.
 * `customerId` is NOT trusted from request JSON; it is derived from JWT.
 */
@RestController
@RequestMapping("/orders")
public class OrderController {

    private final PlaceOrderService placeOrder;
    private final CancelOrderService cancelOrder;
    private final OrderQueryService orderQuery;

    public OrderController(PlaceOrderService placeOrder,
                           CancelOrderService cancelOrder,
                           OrderQueryService orderQuery) {
        this.placeOrder = placeOrder;
        this.cancelOrder = cancelOrder;
        this.orderQuery = orderQuery;
    }

    // ---- Commands ----

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SCOPE_orders.write')")
    public OrderCreatedResponse place(@RequestBody PlaceOrderRequest request,
                                      @AuthenticationPrincipal Jwt jwt) {
        CustomerId customerId = CustomerIdResolver.resolve(jwt);
        PlaceOrderCommand command = new PlaceOrderCommand(
                customerId.value(),   // NOT request.customerId
                request.items().stream()
                        .map(item -> new PlaceOrderCommand.Item(
                                item.productId(), item.quantity(), item.unitPrice()))
                        .toList());
        OrderId id = placeOrder.place(command);
        return new OrderCreatedResponse(id.value(), "PLACED", "/orders/" + id.value());
    }

    @PostMapping("/{orderId}/cancel")
    @PreAuthorize("hasAuthority('SCOPE_orders.cancel') and @orderSecurity.canCancel(#orderId, authentication)")
    public OrderCancelledResponse cancel(@PathVariable String orderId,
                                         @RequestBody(required = false) CancelOrderRequest request,
                                         Authentication authentication) {
        String reason = request != null ? request.reason() : null;
        CustomerId requester = CustomerIdResolver.resolve(authentication);
        boolean admin = cancelOrderIsAdmin(authentication);
        CancelOrderService.OrderCancelledInfo info =
                cancelOrder.cancel(orderId, reason, requester, admin);
        return new OrderCancelledResponse(info.orderId(), info.status());
    }

    private boolean cancelOrderIsAdmin(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(a -> a.getAuthority())
                .anyMatch(a -> a.equals("ROLE_ADMIN") || a.equals("ROLE_ORDERS_ADMIN") || a.equals("SCOPE_orders.admin"));
    }

    // ---- Queries (read model only + object-level check) ----

    @GetMapping("/{orderId}")
    @PreAuthorize("hasAuthority('SCOPE_orders.read') and @orderSecurity.canRead(#orderId, authentication)")
    public OrderResponse get(@PathVariable String orderId) {
        return orderQuery.findById(orderId);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('SCOPE_orders.admin') or hasRole('ADMIN')")
    public List<OrderResponse> list() {
        return orderQuery.findAll();
    }
}
