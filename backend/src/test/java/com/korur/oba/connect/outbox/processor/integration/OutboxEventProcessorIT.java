package com.korur.oba.connect.outbox.processor.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 3. Java SDK
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.connect.outbox.entity.OutboxEvent;
import com.korur.oba.connect.outbox.processor.OutboxEventProcessor;
import com.korur.oba.connect.outbox.repository.OutboxEventRepository;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The outbox processor against the real database, where the claim's row lock and the transactions around
 * the dead letter move are real. An event the outbox job hung on kept the one scheduler thread, and so every
 * scheduled job of the instance, waiting for good.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
class OutboxEventProcessorIT extends ObaIntegrationTest {

    // An APPLE event of a type the Apple handler does not send, which it refuses with an internal error.
    private static final String INSERT_UNSUPPORTED_APPLE_EVENT = """
            INSERT INTO shrine.outbox_events (id, payload, event_type, target_system, next_attempt_at)
            VALUES (?, '{}', 'WELCOME_EMAIL'::shrine_outbox_event_type_enum,
                    'APPLE'::shrine_outbox_target_system_enum, now() + interval '1 day')
            """;

    @Autowired
    private OutboxEventProcessor outboxEventProcessor;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Nested
    @DisplayName("Processing one outbox event")
    class ProcessSingleEventInNewTransaction {

        @Test
        @DisplayName("An event that fails at once moves to the dead letter table and the job goes on")
        void handlerFailsAtOnce_movesTheEventToTheDeadLetterTableWithoutHanging() throws Exception {
            // Arrange: the next attempt lies a day ahead, so no scheduled outbox job claims the event first.
            UUID eventId = UUID.randomUUID();
            jdbcTemplate.update(INSERT_UNSUPPORTED_APPLE_EVENT, eventId);
            OutboxEvent event = outboxEventRepository.findById(eventId).orElseThrow();
            ExecutorService executor = Executors.newSingleThreadExecutor();

            // Act: on a thread of the test, so a move that waits on the claim's own lock fails the test.
            try {
                Future<?> processing = executor.submit(() -> outboxEventProcessor.processSingleEventInNewTransaction(event));
                processing.get(30, TimeUnit.SECONDS);
            } finally {
                executor.shutdownNow();
            }

            // Assert
            // The event has left the active outbox.
            assertThat(count("SELECT count(*) FROM shrine.outbox_events WHERE id = ?", eventId)).isZero();
            // It is kept once in the dead letter table.
            assertThat(count("SELECT count(*) FROM shrine.outbox_dead_events WHERE original_event_id = ?", eventId))
                    .isEqualTo(1L);
        }
    }
}
