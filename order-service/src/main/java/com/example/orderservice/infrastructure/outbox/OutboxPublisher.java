package com.example.orderservice.infrastructure.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Polling relay: reads unpublished rows and appends them to a Redis Stream.
 *
 * <p>Rows are claimed with {@code SELECT ... FOR UPDATE SKIP LOCKED} inside a
 * transaction, so multiple order-service replicas can run this relay
 * concurrently without publishing the same pending row. The price is that the
 * row locks are held during the Redis write; keep the batch small.</p>
 *
 * <p>Delivery is still at-least-once: if the process dies after XADD but
 * before the row is marked published, the event is sent again. Consumers must
 * dedupe by eventId.</p>
 */
@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxEventJpaRepository outbox;
    private final StringRedisTemplate redis;
    private final String stream;
    private final int batchSize;

    public OutboxPublisher(OutboxEventJpaRepository outbox,
                           StringRedisTemplate redis,
                           @Value("${outbox.stream:orders:events}") String stream,
                           @Value("${outbox.batch-size:50}") int batchSize) {
        this.outbox = outbox;
        this.redis = redis;
        this.stream = stream;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${outbox.publish-interval-ms:1000}")
    @Transactional
    public void publishPending() {
        List<OutboxEventEntity> pending = outbox.findPending(PageRequest.of(0, batchSize));
        for (OutboxEventEntity event : pending) {
            try {
                Map<String, String> fields = new LinkedHashMap<>();
                fields.put("eventId", event.getId());
                fields.put("eventType", event.getEventType());
                fields.put("aggregateType", event.getAggregateType());
                fields.put("aggregateId", event.getAggregateId());
                fields.put("occurredAt", event.getOccurredAt().toString());
                fields.put("payload", event.getPayload());

                redis.opsForStream().add(StreamRecords.string(fields).withStreamKey(stream));

                event.markPublished(Instant.now());
                outbox.save(event);
                log.info("Published outbox event {} ({}) to {}",
                        event.getId(), event.getEventType(), stream);
            } catch (Exception e) {
                event.recordFailure();
                outbox.save(event);
                log.warn("Could not publish outbox event {} (attempt {}), will retry: {}",
                        event.getId(), event.getAttempts(), e.getMessage());
            }
        }
    }
}
