package com.korur.oba.apps.mail.handler.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 3. Java SDK
import java.io.IOException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailAccountSyncPayload;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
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
 * A mail server that fails, against the real outbox and database. The handler runs in the transaction that counts the
 * attempts, so a failure that rolled it back would repeat forever and keep every newer event of Oba waiting.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("The outbox and a mail server that fails")
class MailAccountOutboxEventHandlerIT extends ObaIntegrationTest {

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

    private StalwartServerStub mailServer;

    @BeforeEach
    void setUpFailingMailServer() throws IOException {
        mailServer = new StalwartServerStub();
        mailServer.failWith(500);
        stalwartProperties.setInternalUrl(mailServer.url());
        stalwartProperties.setManagementApiKey("key");
    }

    @AfterEach
    void tearDownMailServer() {
        mailServer.close();
        stalwartProperties.setInternalUrl("");
        stalwartProperties.setManagementApiKey("");
        mailAccountProperties.setDomains(List.of());
    }

    @Nested
    @DisplayName("Handling the event of a mail account")
    class Handle {

        private final int attemptsMax = ConnectOutboxPolicy.findBySystem(ConnectOutboxSystem.STALWART).getMaxAttempts();

        // The event of a member with a mailbox, which needs the mail server.
        private UUID queueFailing() {
            Organization organization = createOrganization();
            OrganizationMember member = createActiveMember(organization, "example.test",
                    OrganizationMemberRole.MEMBER);
            mailAccountProperties.setDomains(List.of(organization.getId() + ":example.test"));
            return queue(organization.getId(), member.getUser().getId());
        }

        private UUID queue(UUID organizationId, UUID userId) {
            UUID eventId = UUID.randomUUID();
            jdbcTemplate.update(INSERT_MAIL_ACCOUNT_EVENT, eventId,
                    JsonUtil.toJson(new MailAccountSyncPayload(organizationId, userId)));
            return eventId;
        }

        private void process(UUID eventId) {
            outboxEventProcessor.processSingleEventInNewTransaction(
                    outboxEventRepository.findById(eventId).orElseThrow());
        }

        @Test
        @DisplayName("A failed attempt is counted, and the event stays queued")
        void mailServerFails_countsTheAttempt() {
            // Arrange: a member with a mailbox.
            UUID failing = queueFailing();

            // Act: the first attempt.
            process(failing);

            // Assert: the mail server was asked, and the count was not rolled back.
            assertThat(mailServer.requests()).isNotEmpty();
            assertThat(count("SELECT attempts FROM shrine.outbox_events WHERE id = ? AND status = 'ENQUEUED'",
                    failing)).isEqualTo(1L);
        }

        @Test
        @DisplayName("After its last attempt the event is given up")
        void lastAttemptFails_makesADeadLetter() {
            // Arrange: a member with a mailbox.
            UUID failing = queueFailing();

            // Act: every attempt it gets.
            for (int attempt = 1; attempt <= attemptsMax; attempt++) {
                process(failing);
            }

            // Assert: kept for an administrator, and out of the queue.
            assertThat(count("SELECT count(*) FROM shrine.outbox_events WHERE id = ?", failing)).isZero();
            assertThat(count("SELECT count(*) FROM shrine.outbox_dead_events WHERE original_event_id = ?", failing))
                    .isEqualTo(1L);
        }

        @Test
        @DisplayName("The event behind a failed one is handled")
        void nextEvent_isHandled() {
            // Arrange: behind it an event that needs no mail server.
            UUID failing = queueFailing();
            UUID next = queue(createOrganization().getId(), UUID.randomUUID());

            // Act: one after the other.
            process(failing);
            process(next);

            // Assert: the second is done.
            assertThat(count("SELECT count(*) FROM shrine.outbox_events WHERE id = ? AND status = 'PROCESSED'", next))
                    .isEqualTo(1L);
        }
    }
}
