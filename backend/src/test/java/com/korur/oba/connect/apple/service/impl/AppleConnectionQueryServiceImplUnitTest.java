package com.korur.oba.connect.apple.service.impl;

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
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.mapper.AppleConnectionMapper;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.connect.apple.validator.AppleConnectionValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;

/**
 * Purpose:
 * Pins the admin's reads of an organization's Apple connection: at most one in the list, another
 * organization's connection reads as missing, and the download is the public Apple Business certificate
 * only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading an Apple connection")
class AppleConnectionQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleConnectionRepository appleConnectionRepository;

    @Mock
    private DeviceEnrollmentQueryService deviceEnrollmentQueryService;

    @Mock
    private LoggingService loggingService;

    private AppleConnectionQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        AppleConnectionValidator validator = new AppleConnectionValidator(appleConnectionRepository,
                deviceEnrollmentQueryService, new ApplePlatformSettings(null, null, null), loggingService);
        service = new AppleConnectionQueryServiceImpl(appleConnectionRepository, new AppleConnectionMapper(),
                validator, loggingService);
    }

    private AppleConnection aConnection() {
        return AppleConnection.builder()
                .id(connectionId)
                .organizationId(organizationId)
                .abmCertificate("abm-public-certificate")
                .abmKeyEncrypted("plain-text-that-must-never-be-printed")
                .deviceCaNotAfter(Instant.parse("2046-12-20T09:30:00Z"))
                .build();
    }

    @Nested
    @DisplayName("listConnections")
    class ListConnections {

        @Test
        @DisplayName("The organization's one connection is listed")
        void connectionOfTheOrganization_isListed() {
            // Arrange: the organization has its connection.
            when(appleConnectionRepository.findByOrganizationId(organizationId))
                    .thenReturn(Optional.of(aConnection()));

            // Act: the connections are listed.
            List<AppleConnectionResponse> responses = service.listConnections(organizationId);

            // Assert: exactly the one connection.
            assertThat(responses).extracting(AppleConnectionResponse::id).containsExactly(connectionId);
        }

        @Test
        @DisplayName("An organization without a connection lists nothing")
        void noConnection_listsNothing() {
            // Arrange: the organization has no connection.
            when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act: the connections are listed.
            List<AppleConnectionResponse> responses = service.listConnections(organizationId);

            // Assert: the list is empty.
            assertThat(responses).isEmpty();
        }
    }

    @Nested
    @DisplayName("getConnection")
    class GetConnection {

        @Test
        @DisplayName("The organization's connection is answered")
        void connectionOfTheOrganization_isAnswered() {
            // Arrange: the organization has the connection.
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.of(aConnection()));

            // Act: the connection is read.
            AppleConnectionResponse response = service.getConnection(organizationId, connectionId);

            // Assert: it is the connection.
            assertThat(response.id()).isEqualTo(connectionId);
            assertThat(response.deviceCaNotAfter()).isEqualTo(Instant.parse("2046-12-20T09:30:00Z"));
        }

        @Test
        @DisplayName("A connection of another organization is refused as not found")
        void connectionOfAnotherOrganization_isNotFound() {
            // Arrange: the organization has no connection with the id.
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the read answers APL_NOT_001.
            assertThatThrownBy(() -> service.getConnection(organizationId, connectionId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("getAbmCertificate")
    class GetAbmCertificate {

        @Test
        @DisplayName("The public Apple Business certificate is answered, never its key")
        void connectionOfTheOrganization_answersPublicCertificate() {
            // Arrange: the organization has the connection.
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.of(aConnection()));

            // Act: the certificate is read.
            String certificate = service.getAbmCertificate(organizationId, connectionId);

            // Assert: it is the public certificate.
            assertThat(certificate).isEqualTo("abm-public-certificate");
        }

        @Test
        @DisplayName("The certificate of another organization's connection is refused as not found")
        void connectionOfAnotherOrganization_isNotFound() {
            // Arrange: the organization has no connection with the id.
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the download answers APL_NOT_001.
            assertThatThrownBy(() -> service.getAbmCertificate(organizationId, connectionId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND.getCode());
        }
    }
}
