package com.korur.oba.connect.outbox.processor.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 3. Java SDK
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailAccountSyncPayload;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.connect.outbox.entity.OutboxEvent;
import com.korur.oba.connect.outbox.enums.ConnectOutboxPolicy;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.processor.OutboxEventProcessor;
import com.korur.oba.connect.outbox.repository.OutboxEventRepository;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.util.JsonUtil;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.StalwartServerStub;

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

    // Nobody but the test processes it, because the next attempt lies a day ahead.
    private static final String INSERT_MAIL_ACCOUNT_EVENT = """
            INSERT INTO shrine.outbox_events (id, payload, event_type, target_system, next_attempt_at)
            VALUES (?, ?, 'MAIL_ACCOUNT_SYNC'::shrine_outbox_event_type_enum,
                    'STALWART'::shrine_outbox_target_system_enum, now() + interval '1 day')
            """;

    @Autowired
    private MailAccountProperties mailAccountProperties;

    @Autowired
    private StalwartProperties stalwartProperties;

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

        @Test
        @DisplayName("A mail account the mail server fails on is given up after its attempts, and the next event is handled")
        void mailServerFails_countsTheAttemptsAndGoesOn() throws Exception {
            // Arrange: a member with a mailbox, one without, and a mail server that fails.
            Organization organization = createOrganization();
            OrganizationMember member = createActiveMember(organization, "example.test", OrganizationMemberRole.MEMBER);
            UUID failing = UUID.randomUUID();
            UUID next = UUID.randomUUID();
            jdbcTemplate.update(INSERT_MAIL_ACCOUNT_EVENT, failing,
                    payload(organization.getId(), member.getUser().getId()));
            jdbcTemplate.update(INSERT_MAIL_ACCOUNT_EVENT, next, payload(createOrganization().getId(), UUID.randomUUID()));
            int attemptsMax = ConnectOutboxPolicy.findBySystem(ConnectOutboxSystem.STALWART).getMaxAttempts();

            try (StalwartServerStub mailServer = new StalwartServerStub()) {
                mailServer.failWith(500);
                stalwartProperties.setInternalUrl(mailServer.url());
                stalwartProperties.setManagementApiKey("key");
                mailAccountProperties.setDomains(List.of(organization.getId() + ":example.test"));

                // Act and Assert: every attempt but the last is counted, and the event stays queued.
                for (int attempt = 1; attempt < attemptsMax; attempt++) {
                    outboxEventProcessor.processSingleEventInNewTransaction(
                            outboxEventRepository.findById(failing).orElseThrow());
                    assertThat(count("SELECT attempts FROM shrine.outbox_events WHERE id = ? AND status = 'ENQUEUED'",
                            failing)).isEqualTo(attempt);
                }

                // Act: the last attempt, and the event behind it.
                outboxEventProcessor.processSingleEventInNewTransaction(
                        outboxEventRepository.findById(failing).orElseThrow());
                outboxEventProcessor.processSingleEventInNewTransaction(
                        outboxEventRepository.findById(next).orElseThrow());
                assertThat(mailServer.requests()).hasSizeGreaterThanOrEqualTo(attemptsMax);
            } finally {
                stalwartProperties.setInternalUrl("");
                stalwartProperties.setManagementApiKey("");
                mailAccountProperties.setDomains(List.of());
            }

            // Assert: the first is a dead letter, and the second is done.
            assertThat(count("SELECT count(*) FROM shrine.outbox_events WHERE id = ?", failing)).isZero();
            assertThat(count("SELECT count(*) FROM shrine.outbox_dead_events WHERE original_event_id = ?", failing))
                    .isEqualTo(1L);
            assertThat(count("SELECT count(*) FROM shrine.outbox_events WHERE id = ? AND status = 'PROCESSED'", next))
                    .isEqualTo(1L);
        }

        private static String payload(UUID organizationId, UUID userId) {
            return JsonUtil.toJson(new MailAccountSyncPayload(organizationId, userId));
        }
    }
}
