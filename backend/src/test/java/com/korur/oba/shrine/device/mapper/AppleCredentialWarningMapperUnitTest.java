package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;
import com.korur.oba.connect.apple.event.AppleCredentialEndingEvent;
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;

/**
 * Purpose:
 * Pins the warning email of an ending Apple credential: one recipient, the credential, its UTC end day,
 * what stops working and how to renew it.
 */
@DisplayName("Building the warning email of an ending Apple credential")
class AppleCredentialWarningMapperUnitTest {

    private final AppleCredentialWarningMapper mapper = new AppleCredentialWarningMapper();

    private final AppleCredentialEndingEvent event = new AppleCredentialEndingEvent(UUID.randomUUID(),
            UUID.randomUUID(), AppleExpiringCredential.ABM_TOKEN, Instant.parse("2027-01-19T23:30:00Z"));

    @Nested
    @DisplayName("toWarningEmail")
    class ToWarningEmail {

        @Test
        @DisplayName("A coming end names the credential, the UTC day and the renewal, to one recipient")
        void comingEnd_namesCredentialDayAndRenewal() {
            // Act
            OutboxCreateDTO outboxEvent = mapper.toWarningEmail("admin@example.com", event, 30);

            // Assert: a notification email of its own type.
            assertThat(outboxEvent.outboxEventType()).isEqualTo(OutboxEventType.ULAK_APPLE_CREDENTIAL_EMAIL);
            assertThat(outboxEvent.connectOutboxSystem()).isEqualTo(ConnectOutboxSystem.NOTIFICATION);
            EmailRequest email = (EmailRequest) outboxEvent.payload();
            assertThat(email.recipients()).isEqualTo(List.of("admin@example.com"));
            assertThat(email.emailTemplateType()).isEqualTo(EmailTemplateType.APPLE_CREDENTIAL_ENDING);
            // Assert: the variables name the credential, its end and the renewal.
            assertThat(email.variables()).containsEntry("credentialName", "Apple Business server token")
                    .containsEntry("state", "ends on")
                    .containsEntry("endDate", "2027-01-19 (UTC)")
                    .containsEntry("action", AppleExpiringCredential.ABM_TOKEN.getAction());
        }

        @Test
        @DisplayName("An ended credential says it ended")
        void ended_saysEnded() {
            // Act
            OutboxCreateDTO outboxEvent = mapper.toWarningEmail("admin@example.com", event, 0);

            // Assert
            EmailRequest email = (EmailRequest) outboxEvent.payload();
            assertThat(email.variables()).containsEntry("state", "ended on");
        }
    }
}
