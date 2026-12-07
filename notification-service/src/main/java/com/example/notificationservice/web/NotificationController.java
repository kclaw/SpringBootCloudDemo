package com.example.notificationservice.web;

import com.example.notificationservice.consumer.OrderPlacedListener;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/notifications")
public class NotificationController {

    private final OrderPlacedListener listener;

    public NotificationController(OrderPlacedListener listener) {
        this.listener = listener;
    }

    @GetMapping
    public List<Map<String, String>> received() {
        return listener.received();
    }
}
