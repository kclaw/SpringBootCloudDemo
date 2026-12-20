package com.example.deliveryservice.web;

import com.example.deliveryservice.client.Notification;
import com.example.deliveryservice.client.NotificationServiceClient;
import com.example.deliveryservice.service.DeliveryService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DeliveryControllerTest {

    private NotificationServiceClient client;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        client = mock(NotificationServiceClient.class);
        DeliveryService service = new DeliveryService(client, new ObjectMapper());
        mvc = MockMvcBuilders.standaloneSetup(new DeliveryController(service)).build();
    }

    @Test
    void syncForwardsAuthorizationAndReturnsNewDeliveries() throws Exception {
        when(client.fetch("Bearer alice")).thenReturn(List.of(
                new Notification("evt-1", "OrderPlaced", "Order", "ord-1",
                        "2026-12-20T15:31:17Z", "{\"customerId\":7}")));

        mvc.perform(post("/deliveries/sync").header(HttpHeaders.AUTHORIZATION, "Bearer alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].eventId").value("evt-1"))
                .andExpect(jsonPath("$[0].recipient").value("customer-7@example.com"));

        mvc.perform(get("/deliveries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", org.hamcrest.Matchers.hasSize(1)));
    }

    @Test
    void oneReturns404ForUnknownId() throws Exception {
        mvc.perform(get("/deliveries/missing"))
                .andExpect(status().isNotFound());
    }
}
