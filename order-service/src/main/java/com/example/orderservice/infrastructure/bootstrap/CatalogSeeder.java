package com.example.orderservice.infrastructure.bootstrap;

import com.example.orderservice.application.CatalogProjector;
import com.example.orderservice.domain.model.Money;
import com.example.orderservice.domain.model.Product;
import com.example.orderservice.domain.model.ProductId;
import com.example.orderservice.domain.port.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Seeds a small demo catalog once. Existing rows are left untouched so stock
 * levels survive restarts.
 */
@Component
public class CatalogSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CatalogSeeder.class);

    private final ProductRepository products;
    private final CatalogProjector catalogProjector;

    public CatalogSeeder(ProductRepository products, CatalogProjector catalogProjector) {
        this.products = products;
        this.catalogProjector = catalogProjector;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed("keyboard", "Mechanical Keyboard", "49.99", 100);
        seed("mouse", "Wireless Mouse", "19.50", 100);
        seed("monitor", "27-inch Monitor", "199.00", 25);
        seed("headset", "Noise-cancelling Headset", "79.00", 40);
        seed("usb-c-hub", "USB-C Hub", "24.99", 2);
        seed("webcam", "4K Webcam", "129.00", 0);
    }

    private void seed(String id, String name, String price, int available) {
        ProductId productId = new ProductId(id);
        var existing = products.findById(productId);
        if (existing.isPresent()) {
            // Backfill/refresh the CQRS read model for databases seeded before the
            // read model existed. Projection is an idempotent upsert by product id.
            catalogProjector.project(existing.get());
            return;
        }
        products.save(Product.create(
                productId,
                name,
                new Money(new BigDecimal(price), "USD"),
                available));
        log.info("Seeded catalog product {} ({}) with {} unit(s)", id, name, available);
    }
}
