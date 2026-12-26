package com.korur.oba.apps.mail.handler;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailAccountSyncPayload;
import com.korur.oba.apps.mail.service.MailAccountService;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.outbox.entity.OutboxEvent;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Handling the outbox events for the mail server")
class MailAccountOutboxEventHandlerUnitTest {

    private final MailAccountService mailAccountService = mock(MailAccountService.class);
    private final MailAccountOutboxEventHandler handler = new MailAccountOutboxEventHandler(mailAccountService,
            new MailboxValidator(new LoggingService()));

    @Nested
    @DisplayName("Choosing the events")
    class Supports {

        @ParameterizedTest
        @EnumSource(ConnectOutboxSystem.class)
        @DisplayName("Only those for the mail server are taken")
        void system_isTheMailServer(ConnectOutboxSystem system) {
            // Act and Assert: any other one has a handler of its own.
            assertThat(handler.supports(system)).isEqualTo(system == ConnectOutboxSystem.STALWART);
        }
    }

    @Nested
    @DisplayName("Handling an event")
    class Handle {

        @Test
        @DisplayName("The account named in the payload is brought in line")
        void accountSync_isHandled() {
            // Arrange: the payload as it is stored.
            UUID organizationId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            OutboxEvent event = OutboxEvent.builder().outboxEventType(OutboxEventType.MAIL_ACCOUNT_SYNC)
                    .payload(JsonUtil.toJson(new MailAccountSyncPayload(organizationId, userId))).build();

            // Act: handle it.
            handler.handle(event);

            // Assert: the same ids arrive.
            verify(mailAccountService).syncAccount(organizationId, userId);
        }

        @Test
        @DisplayName("Any other event is a mistake that is not tried again")
        void otherEvent_isRefused() {
            // Arrange: an event of another flow.
            OutboxEvent event = OutboxEvent.builder().outboxEventType(OutboxEventType.KAZAN_TICKET_EXPIRATION_EMAIL)
                    .payload("{}").build();

            // Act and Assert: refused for good.
            assertThatThrownBy(() -> handler.handle(event)).isInstanceOf(InternalProcessException.class);
            verifyNoInteractions(mailAccountService);
        }
    }
}
