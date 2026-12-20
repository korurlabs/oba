package com.korur.oba.connect.apple.handler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.apns.service.ApnsPushService;
import com.korur.oba.connect.outbox.dto.payload.UlakDevicePushPayload;
import com.korur.oba.connect.outbox.entity.OutboxEvent;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;

/**
 * Purpose:
 * Pins that the outbox hands Apple's events to this handler and that a push event reaches the push service
 * with the ids it carries.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Handling Apple outbox events")
class AppleOutboxEventHandlerUnitTest {

    @Mock
    private ApnsPushService apnsPushService;

    @Mock
    private LoggingService loggingService;

    // The handler under test.
    private AppleOutboxEventHandler handler;

    /**
     * Purpose:
     * Builds the handler over the mocks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        handler = new AppleOutboxEventHandler(apnsPushService, loggingService);
    }

    /**
     * Purpose:
     * Choosing the events of Apple.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Choosing the target system")
    class Supports {

        @Test
        @DisplayName("Only events for Apple are taken")
        void appleOnly_isSupported() {
            // Act and Assert
            assertThat(handler.supports(ConnectOutboxSystem.APPLE)).isTrue();
            assertThat(handler.supports(ConnectOutboxSystem.NOTIFICATION)).isFalse();
        }
    }

    /**
     * Purpose:
     * Handling one event.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Handling an event")
    class Handle {

        @Test
        @DisplayName("A device push event pushes the enrollment it names")
        void devicePush_pushesTheEnrollment() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID enrollmentId = UUID.randomUUID();
            OutboxEvent event = OutboxEvent.builder()
                    .id(UUID.randomUUID())
                    .outboxEventType(OutboxEventType.ULAK_DEVICE_PUSH)
                    .connectOutboxSystem(ConnectOutboxSystem.APPLE)
                    .payload(JsonUtil.toJson(new UlakDevicePushPayload(organizationId, enrollmentId)))
                    .build();

            // Act
            handler.handle(event);

            // Assert
            verify(apnsPushService).pushEnrollment(organizationId, enrollmentId);
        }

        @Test
        @DisplayName("Another event type ends at once without a push")
        void otherEventType_isRefused() {
            // Arrange
            OutboxEvent event = OutboxEvent.builder()
                    .id(UUID.randomUUID())
                    .outboxEventType(OutboxEventType.AZURE_BLOB_DELETE)
                    .connectOutboxSystem(ConnectOutboxSystem.APPLE)
                    .payload("{}")
                    .build();

            // Act and Assert
            assertThatThrownBy(() -> handler.handle(event)).isInstanceOf(InternalProcessException.class);
            verifyNoInteractions(apnsPushService);
        }
    }
}
