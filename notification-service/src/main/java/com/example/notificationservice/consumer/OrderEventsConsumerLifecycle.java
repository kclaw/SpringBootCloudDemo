package com.example.notificationservice.consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamMessageListenerContainer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

/**
 * Starts a Redis Stream consumer with a consumer group. Retries on a timer
 * so the service can boot before Redis is ready.
 */
@Component
public class OrderEventsConsumerLifecycle {

    private static final Logger log = LoggerFactory.getLogger(OrderEventsConsumerLifecycle.class);

    private final RedisConnectionFactory connectionFactory;
    private final StringRedisTemplate redis;
    private final OrderPlacedListener listener;
    private final String stream;
    private final String group;

    private StreamMessageListenerContainer<String, MapRecord<String, String, String>> container;
    private volatile boolean restartRequested;

    public OrderEventsConsumerLifecycle(RedisConnectionFactory connectionFactory,
                                        StringRedisTemplate redis,
                                        OrderPlacedListener listener,
                                        @Value("${outbox.stream:orders:events}") String stream,
                                        @Value("${outbox.group:notification-group}") String group) {
        this.connectionFactory = connectionFactory;
        this.redis = redis;
        this.listener = listener;
        this.stream = stream;
        this.group = group;
    }

    @Scheduled(initialDelay = 0, fixedDelay = 5000)
    public synchronized void ensureRunning() {
        if (restartRequested) {
            restartRequested = false;
            stopContainer();
        }
        if (container != null && container.isRunning()) {
            return;
        }
        try {
            createGroupIfMissing();
            StreamMessageListenerContainer.StreamMessageListenerContainerOptions<String,
                    MapRecord<String, String, String>> options =
                    StreamMessageListenerContainer.StreamMessageListenerContainerOptions.builder()
                            .pollTimeout(Duration.ofSeconds(1))
                            .errorHandler(e -> {
                                log.warn("Redis stream error: {}", e.getMessage());
                                restartRequested = true;
                            })
                            .build();

            container = StreamMessageListenerContainer.create(connectionFactory, options);
            container.receiveAutoAck(
                    Consumer.from(group, "notification-" + UUID.randomUUID()),
                    StreamOffset.create(stream, ReadOffset.lastConsumed()),
                    listener);
            container.start();
            log.info("Listening to Redis Stream {} as group {}", stream, group);
        } catch (Exception e) {
            log.warn("Redis not ready yet ({}). Retrying in 5s.", e.getMessage());
        }
    }

    private void stopContainer() {
        if (container == null) {
            return;
        }
        try {
            container.stop();
        } catch (Exception e) {
            log.debug("Error stopping dead stream container: {}", e.getMessage());
        }
        container = null;
    }

    private void createGroupIfMissing() {
        try {
            redis.execute((RedisCallback<String>) connection ->
                    connection.streamCommands().xGroupCreate(
                            stream.getBytes(StandardCharsets.UTF_8),
                            group,
                            ReadOffset.from("0"),
                            true));
        } catch (Exception e) {
            if (isBusyGroup(e)) {
                log.debug("Consumer group {} already exists", group);
                return;
            }
            throw e;
        }
    }

    private boolean isBusyGroup(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause.getMessage() != null && cause.getMessage().contains("BUSYGROUP")) {
                return true;
            }
        }
        return false;
    }
}
