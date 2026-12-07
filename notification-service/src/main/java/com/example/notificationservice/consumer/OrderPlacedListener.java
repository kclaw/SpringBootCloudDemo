package com.example.notificationservice.consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.stream.StreamListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Consumes order events from the Redis Stream.
 *
 * In-memory dedupe keeps the demo simple; production should persist
 * processed event IDs (or use an idempotent upsert).
 */
@Component
public class OrderPlacedListener implements StreamListener<String, MapRecord<String, String, String>> {

    private static final Logger log = LoggerFactory.getLogger(OrderPlacedListener.class);

    private final Set<String> processedEventIds = ConcurrentHashMap.newKeySet();
    private final List<Map<String, String>> received = new CopyOnWriteArrayList<>();

    @Override
    public void onMessage(MapRecord<String, String, String> message) {
        Map<String, String> event = message.getValue();
        String eventId = event.get("eventId");

        if (eventId == null || !processedEventIds.add(eventId)) {
            log.debug("Skipping duplicate event {}", eventId);
            return;
        }

        received.add(event);
        log.info("NOTIFICATION: received {} for {} -> {}",
                event.get("eventType"), event.get("aggregateId"), event.get("payload"));
    }

    public List<Map<String, String>> received() {
        return List.copyOf(received);
    }
}
