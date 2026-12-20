package com.example.deliveryservice.web;

import com.example.deliveryservice.domain.Delivery;
import com.example.deliveryservice.service.DeliveryService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/deliveries")
public class DeliveryController {

    private final DeliveryService deliveryService;

    public DeliveryController(DeliveryService deliveryService) {
        this.deliveryService = deliveryService;
    }

    @GetMapping
    public List<Delivery> all() {
        return deliveryService.findAll();
    }

    @GetMapping("/{id}")
    public Delivery one(@PathVariable String id) {
        return deliveryService.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Delivery " + id + " not found"));
    }

    /**
     * Pulls new notifications and records their deliveries. The incoming Bearer
     * token is forwarded to notification-service, so the caller needs the same
     * {@code notifications.read} scope the upstream feed requires.
     */
    @PostMapping("/sync")
    public List<Delivery> sync(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return deliveryService.sync(authorization);
    }
}
