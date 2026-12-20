package com.example.deliveryservice.service;

import com.example.deliveryservice.client.Notification;
import com.example.deliveryservice.client.NotificationServiceClient;
import com.example.deliveryservice.domain.Delivery;
import com.example.deliveryservice.domain.DeliveryChannel;
import com.example.deliveryservice.domain.DeliveryStatus;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Consumes the notification feed and keeps a delivery ledger.
 *
 * Delivery is simulated: it resolves a recipient from the event payload and
 * records DELIVERED. No real email/push provider is contacted. The ledger is
 * in-memory per pod and keyed by the upstream eventId (idempotent sync); see
 * the deployment notes for why delivery-service runs as a single replica.
 */
@Service
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);

    private final NotificationServiceClient client;
    private final ObjectMapper objectMapper;
    private final Map<String, Delivery> ledger = new ConcurrentHashMap<>();

    public DeliveryService(NotificationServiceClient client, ObjectMapper objectMapper) {
        this.client = client;
        this.objectMapper = objectMapper;
    }

    /** Pulls the upstream feed and creates a delivery for every unseen event. */
    public List<Delivery> sync(String authorization) {
        List<Delivery> created = new ArrayList<>();
        for (Notification notification : client.fetch(authorization)) {
            String eventId = notification.eventId();
            if (eventId == null || eventId.isBlank() || ledger.containsKey(eventId)) {
                continue;
            }
            Delivery delivery = deliver(notification);
            if (ledger.putIfAbsent(eventId, delivery) == null) {
                created.add(delivery);
                log.info("DELIVERY: {} {} -> {} via {} ({})",
                        delivery.status(), delivery.eventType(), delivery.recipient(),
                        delivery.channel(), delivery.aggregateId());
            }
        }
        return created;
    }

    public List<Delivery> findAll() {
        return ledger.values().stream()
                .sorted(Comparator.comparing(Delivery::createdAt).thenComparing(Delivery::eventId))
                .toList();
    }

    public Optional<Delivery> findById(String id) {
        return ledger.values().stream().filter(d -> d.id().equals(id)).findFirst();
    }

    private Delivery deliver(Notification notification) {
        long customerId = customerId(notification.payload());
        DeliveryChannel channel = "OrderCancelled".equals(notification.eventType())
                ? DeliveryChannel.PUSH : DeliveryChannel.EMAIL;
        Instant now = Instant.now();
        return new Delivery(
                UUID.randomUUID().toString(),
                notification.eventId(),
                notification.eventType(),
                notification.aggregateId(),
                channel,
                "customer-" + customerId + "@example.com",
                DeliveryStatus.DELIVERED,
                1,
                now,
                now);
    }

    private long customerId(String payload) {
        if (payload == null || payload.isBlank()) {
            return 0;
        }
        try {
            JsonNode tree = objectMapper.readTree(payload);
            return tree.path("customerId").asLong(0);
        } catch (JsonProcessingException e) {
            log.warn("Ignoring malformed notification payload: {}", e.getMessage());
            return 0;
        }
    }
}
