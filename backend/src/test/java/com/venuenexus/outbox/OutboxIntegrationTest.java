package com.venuenexus.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.config.NexusProperties;
import com.venuenexus.platform.metrics.NexusMetrics;
import com.venuenexus.platform.redis.RedisKeys;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Clock;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end Testcontainers integration suite (PostgreSQL + Redis + Redpanda/Kafka)
 * for {@link OutboxRelay} and {@link StaffBadgeProjection}.
 * Skips gracefully when Docker daemon is unavailable.
 */
class OutboxIntegrationTest {

    private static PostgreSQLContainer<?> postgres;
    private static GenericContainer<?> redis;
    private static KafkaContainer redpanda;
    private static HikariDataSource dataSource;
    private static JdbcTemplate jdbcTemplate;
    private static TransactionTemplate txTemplate;
    private static LettuceConnectionFactory redisConnectionFactory;
    private static StringRedisTemplate redisTemplate;

    @BeforeAll
    static void setUpInfra() {
        Assumptions.assumeTrue(isDockerAvailable(), "Docker daemon unavailable — skipping OutboxIntegrationTest");

        postgres = new PostgreSQLContainer<>("postgres:16.3-alpine");
        postgres.start();

        redis = new GenericContainer<>(DockerImageName.parse("redis:7.2.5-alpine")).withExposedPorts(6379);
        redis.start();

        redpanda = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.1"));
        redpanda.start();

        HikariConfig hc = new HikariConfig();
        hc.setJdbcUrl(postgres.getJdbcUrl());
        hc.setUsername(postgres.getUsername());
        hc.setPassword(postgres.getPassword());
        hc.setMaximumPoolSize(10);
        dataSource = new HikariDataSource(hc);
        jdbcTemplate = new JdbcTemplate(dataSource);
        txTemplate = new TransactionTemplate(new DataSourceTransactionManager(dataSource));

        jdbcTemplate.execute("""
                CREATE TABLE outbox_event (
                    id UUID PRIMARY KEY,
                    tenant_id UUID,
                    location_id UUID,
                    event_type VARCHAR(100) NOT NULL,
                    aggregate_type VARCHAR(100) NOT NULL,
                    aggregate_id VARCHAR(255) NOT NULL,
                    payload JSONB NOT NULL,
                    status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
                    attempts INT NOT NULL DEFAULT 0,
                    last_attempt_at TIMESTAMPTZ,
                    published_at TIMESTAMPTZ,
                    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);

        redisConnectionFactory = new LettuceConnectionFactory(redis.getHost(), redis.getMappedPort(6379));
        redisConnectionFactory.afterPropertiesSet();
        redisTemplate = new StringRedisTemplate(redisConnectionFactory);
        redisTemplate.afterPropertiesSet();
    }

    @AfterAll
    static void tearDown() {
        if (redisConnectionFactory != null) {
            redisConnectionFactory.destroy();
        }
        if (dataSource != null) {
            dataSource.close();
        }
        if (redpanda != null) {
            redpanda.stop();
        }
        if (redis != null) {
            redis.stop();
        }
        if (postgres != null) {
            postgres.stop();
        }
    }

    @Test
    @DisplayName("OutboxRelay publishes to broker with SKIP LOCKED across two relays and StaffBadgeProjection updates Redis")
    void publishesOnceAcrossTwoRelaysAndUpdatesRedisProjection() throws Exception {
        Assumptions.assumeTrue(postgres != null && redpanda != null && redisTemplate != null);

        ObjectMapper mapper = new ObjectMapper();
        NexusProperties props = new NexusProperties();
        KafkaTemplate<String, String> kafkaTemplate = new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(Map.of(
                org.apache.kafka.clients.producer.ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, redpanda.getBootstrapServers(),
                org.apache.kafka.clients.producer.ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, org.apache.kafka.common.serialization.StringSerializer.class,
                org.apache.kafka.clients.producer.ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, org.apache.kafka.common.serialization.StringSerializer.class
        )));
        KafkaOutboxMessagePublisher publisher = new KafkaOutboxMessagePublisher(kafkaTemplate, mapper);
        JdbcOutboxStore store = new JdbcOutboxStore(jdbcTemplate);
        NexusMetrics metrics = new NexusMetrics(new SimpleMeterRegistry());

        UUID tenantId = UUID.randomUUID();
        UUID venueId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        String json = """
                {
                  "eventId": "%s",
                  "eventType": "session.pending",
                  "eventVersion": 1,
                  "occurredAt": "2026-12-07T14:00:00Z",
                  "tenantId": "%s",
                  "locationId": "%s",
                  "traceId": "trace-it-1",
                  "actor": {"type": "CUSTOMER", "id": "%s"},
                  "payload": {"sessionId": "%s", "venueId": "%s"}
                }
                """.formatted(eventId, tenantId, venueId, sessionId, sessionId, venueId);

        jdbcTemplate.update(
                "INSERT INTO outbox_event (id, tenant_id, location_id, event_type, aggregate_type, aggregate_id, payload) VALUES (?, ?, ?, ?, ?, ?, ?::jsonb)",
                eventId, tenantId, venueId, "session.pending", "CUSTOMER_SESSION", sessionId.toString(), json
        );

        OutboxRelay relay1 = new OutboxRelay(store, publisher, txTemplate, mapper, props, metrics, Clock.systemUTC());
        OutboxRelay relay2 = new OutboxRelay(store, publisher, txTemplate, mapper, props, metrics, Clock.systemUTC());

        ExecutorService exec = Executors.newFixedThreadPool(2);
        int publishedTotal = exec.submit(relay1::relayBatch).get() + exec.submit(relay2::relayBatch).get();
        exec.shutdown();

        assertThat(publishedTotal).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM outbox_event WHERE id = ?", String.class, eventId))
                .isEqualTo("PUBLISHED");

        // Consume from broker and feed into Redis-backed StaffBadgeProjection
        StaffBadgeProjection projection = new StaffBadgeProjection(
                new RedisStaffBadgeCounterStore(redisTemplate, new RedisKeys(props)),
                mapper,
                metrics,
                Clock.systemUTC()
        );

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, redpanda.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "outbox-it-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class
        ))) {
            consumer.subscribe(List.of(props.getEvents().getSessionsTopic()));
            ConsumerRecords<String, String> records = consumer.poll(Duration.ofSeconds(10));
            assertThat(records.count()).isEqualTo(1);
            records.forEach(r -> {
                projection.handleEventJson(r.value());
                projection.handleEventJson(r.value()); // duplicate delivery
            });
        }

        assertThat(projection.getPendingCount(tenantId, venueId)).isEqualTo(1L);
    }

    private static boolean isDockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable ex) {
            return false;
        }
    }
}

