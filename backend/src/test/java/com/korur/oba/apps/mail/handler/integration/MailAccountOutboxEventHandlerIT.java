package com.korur.oba.apps.mail.handler.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 3. Java SDK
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

    @Nested
    @DisplayName("Handling the event of a mail account")
    class Handle {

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
