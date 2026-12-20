package com.korur.oba.connect.apple.apns.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.apns.event.ApnsCertificateRejectedEvent;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins how a push certificate Apple refused becomes visible: the connection turns FAILING with an error code
 * and the refusal is published for the incident.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Marking a refused push certificate")
class ApnsCertificateAlertServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleConnectionRepository appleConnectionRepository;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private LoggingService loggingService;

    // The service under test.
    private ApnsCertificateAlertServiceImpl service;

    /**
     * Purpose:
     * Builds the service over the mocks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @BeforeEach
    void setUp() {
        service = new ApnsCertificateAlertServiceImpl(appleConnectionRepository, applicationEventPublisher,
                loggingService);
    }

    /**
     * Purpose:
     * Marking the refused certificate.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Marking the refused certificate")
    class MarkCertificateRejected {

        @Test
        @DisplayName("The connection turns FAILING with the error code and the refusal is published")
        void connectionExists_turnsFailingAndPublishes() {
            // Arrange
            AppleConnection connection = AppleConnection.builder().id(connectionId).organizationId(organizationId)
                    .status(AppleConnectionStatus.CONNECTED).build();
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.of(connection));

            // Act
            service.markCertificateRejected(organizationId, connectionId);

            // Assert: Apple's message is never stored, only the code.
            assertThat(connection.getStatus()).isEqualTo(AppleConnectionStatus.FAILING);
            assertThat(connection.getLastError()).isEqualTo("APL_UPS_004");
            verify(appleConnectionRepository).save(connection);
            verify(applicationEventPublisher).publishEvent(new ApnsCertificateRejectedEvent(organizationId,
                    connectionId));
        }

        @Test
        @DisplayName("A connection deleted since the push is left alone and nothing is published")
        void connectionGone_savesAndPublishesNothing() {
            // Arrange
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.empty());

            // Act
            service.markCertificateRejected(organizationId, connectionId);

            // Assert
            verify(appleConnectionRepository, never()).save(any(AppleConnection.class));
            verifyNoInteractions(applicationEventPublisher);
        }
    }
}
