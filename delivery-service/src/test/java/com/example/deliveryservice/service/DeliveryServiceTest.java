package com.example.deliveryservice.service;

import com.example.deliveryservice.client.Notification;
import com.example.deliveryservice.client.NotificationServiceClient;
import com.example.deliveryservice.domain.Delivery;
import com.example.deliveryservice.domain.DeliveryChannel;
import com.example.deliveryservice.domain.DeliveryStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeliveryServiceTest {

    @Mock
    private NotificationServiceClient client;

    private DeliveryService service;

    @BeforeEach
    void setUp() {
        service = new DeliveryService(client, new ObjectMapper());
    }

    @Test
    void syncCreatesOneDeliveryPerNotificationAndIsIdempotent() {
        Notification placed = notification("evt-1", "OrderPlaced", "ord-1", "{\"customerId\":7}");
        when(client.fetch("Bearer alice")).thenReturn(List.of(placed));

        List<Delivery> first = service.sync("Bearer alice");
        assertThat(first).hasSize(1);
        Delivery delivery = first.get(0);
        assertThat(delivery.eventId()).isEqualTo("evt-1");
        assertThat(delivery.eventType()).isEqualTo("OrderPlaced");
        assertThat(delivery.aggregateId()).isEqualTo("ord-1");
        assertThat(delivery.channel()).isEqualTo(DeliveryChannel.EMAIL);
        assertThat(delivery.recipient()).isEqualTo("customer-7@example.com");
        assertThat(delivery.status()).isEqualTo(DeliveryStatus.DELIVERED);
        assertThat(delivery.attempts()).isEqualTo(1);
        assertThat(delivery.id()).isNotBlank();

        assertThat(service.sync("Bearer alice")).isEmpty();
        assertThat(service.findAll()).hasSize(1);
        verify(client, org.mockito.Mockito.times(2)).fetch("Bearer alice");
    }

    @Test
    void cancelledOrderUsesPushChannel() {
        when(client.fetch("Bearer alice")).thenReturn(List.of(
                notification("evt-2", "OrderCancelled", "ord-2", "{\"customerId\":8}")));

        Delivery delivery = service.sync("Bearer alice").get(0);
        assertThat(delivery.channel()).isEqualTo(DeliveryChannel.PUSH);
        assertThat(delivery.recipient()).isEqualTo("customer-8@example.com");
    }

    @Test
    void findByIdReturnsEmptyForUnknownDelivery() {
        when(client.fetch("Bearer alice")).thenReturn(List.of());
        service.sync("Bearer alice");
        assertThat(service.findById("missing")).isEmpty();
        assertThat(service.findAll()).isEmpty();
    }

    private static Notification notification(String eventId, String type, String aggregateId, String payload) {
        return new Notification(eventId, type, "Order", aggregateId, "2026-12-20T15:31:17Z", payload);
    }
}
