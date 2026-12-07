package com.example.orderservice.application;

import com.example.orderservice.domain.exception.InactiveCustomerException;

import com.example.orderservice.domain.exception.PriceMismatchException;
import com.example.orderservice.domain.exception.UnknownProductException;
import com.example.orderservice.domain.model.Customer;
import com.example.orderservice.domain.model.CustomerId;
import com.example.orderservice.domain.model.Order;
import com.example.orderservice.domain.model.OrderId;
import com.example.orderservice.domain.model.OrderLine;
import com.example.orderservice.domain.model.OrderPricing;
import com.example.orderservice.domain.model.Product;
import com.example.orderservice.domain.model.ProductId;
import com.example.orderservice.domain.model.Quantity;
import com.example.orderservice.domain.port.CustomerDirectory;
import com.example.orderservice.domain.port.OrderRepository;
import com.example.orderservice.domain.port.ProductRepository;
import com.example.orderservice.domain.service.OrderPricingService;
import com.example.orderservice.domain.service.StockAllocationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class PlaceOrderService {

    private final CustomerDirectory customers;
    private final ProductRepository products;
    private final OrderPricingService pricing;
    private final StockAllocationService stock;
    private final OrderRepository orders;
    private final OrderEventOutbox events;

    public PlaceOrderService(CustomerDirectory customers,
                             ProductRepository products,
                             OrderPricingService pricing,
                             StockAllocationService stock,
                             OrderRepository orders,
                             OrderEventOutbox events) {
        this.customers = customers;
        this.products = products;
        this.pricing = pricing;
        this.stock = stock;
        this.orders = orders;
        this.events = events;
    }

    /**
     * One local transaction: customer check, catalog pricing, stock
     * reservation, order row, outbox rows. Any failure leaves no stock
     * reservation and no order behind.
     */
    @Transactional
    public OrderId place(PlaceOrderCommand command) {
        Customer customer = customers.findById(new CustomerId(command.customerId()));
        if (!customer.active()) {
            throw new InactiveCustomerException(customer.id());
        }

        List<OrderLine> lines = linesFromCatalog(command);
        OrderPricing priced = pricing.price(customer, lines);

        stock.reserveAll(lines);
        Order order = orders.save(Order.place(customer.id(), lines, priced));
        events.publish(order);              // integration events -> outbox
        return order.id();                  // command side does NOT return a read model
    }

    private List<OrderLine> linesFromCatalog(PlaceOrderCommand command) {
        if (command.items() == null || command.items().isEmpty()) {
            throw new IllegalArgumentException("an order needs at least one item");
        }
        return command.items().stream()
                .map(this::toLine)
                .toList();
    }

    private OrderLine toLine(PlaceOrderCommand.Item item) {
        ProductId productId = new ProductId(item.productId());
        Product product = products.findById(productId)
                .orElseThrow(() -> new UnknownProductException(productId));

        if (item.unitPrice() != null
                && item.unitPrice().compareTo(product.price().amount()) != 0) {
            throw new PriceMismatchException(productId, item.unitPrice(), product.price());
        }

        return new OrderLine(
                product.id(),
                product.name(),
                new Quantity(item.quantity()),
                product.price());
    }
}
