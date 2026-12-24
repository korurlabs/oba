package com.korur.oba.connect.cloudflare.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.entity.CloudflareConnection;
import com.korur.oba.connect.cloudflare.exception.ExceptionDomainCloudflareError;
import com.korur.oba.connect.cloudflare.fixture.CloudflareConnectionTestData;
import com.korur.oba.connect.cloudflare.repository.CloudflareConnectionRepository;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * The rules of a Cloudflare connection: its organization, one per organization, one organization per Access
 * application and the version of an update.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Checking a Cloudflare connection")
class CloudflareConnectionValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private CloudflareConnectionRepository cloudflareConnectionRepository;

    @Mock
    private LoggingService loggingService;

    private CloudflareConnectionValidator validator;

    @BeforeEach
    void setUp() {
        validator = new CloudflareConnectionValidator(cloudflareConnectionRepository, loggingService);
    }

    @Nested
    @DisplayName("ensureConnectionExistsForUpdate")
    class EnsureConnectionExistsForUpdate {

        @Test
        @DisplayName("The organization's connection is returned locked")
        void connectionOfOrganization_isReturned() {
            // Arrange: the organization has the connection.
            CloudflareConnection connection = CloudflareConnectionTestData.aStoredConnection(connectionId,
                    organizationId);
            when(cloudflareConnectionRepository.findByIdAndOrganizationIdForUpdate(connectionId, organizationId))
                    .thenReturn(Optional.of(connection));

            // Act: load it.
            CloudflareConnection found = validator.ensureConnectionExistsForUpdate(organizationId, connectionId);

            // Assert: the same connection.
            assertThat(found).isSameAs(connection);
        }

        @Test
        @DisplayName("A connection of another organization answers 404 CFL_NOT_001")
        void connectionOfAnotherOrganization_isNotFound() {
            // Arrange: the organization has no such connection.
            when(cloudflareConnectionRepository.findByIdAndOrganizationIdForUpdate(connectionId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: refused as missing.
            assertThatThrownBy(() -> validator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainCloudflareError.NOT_CLOUDFLARE_CONNECTION_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("ensureNoConnectionYet")
    class EnsureNoConnectionYet {

        @Test
        @DisplayName("An organization without a connection may create one")
        void noConnection_passes() {
            // Arrange: no connection.
            when(cloudflareConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act and Assert: no refusal.
            assertThatCode(() -> validator.ensureNoConnectionYet(organizationId)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A second connection of the organization answers 409 CFL_STA_001")
        void existingConnection_isRefused() {
            // Arrange: the organization has a connection.
            when(cloudflareConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(
                    CloudflareConnectionTestData.aStoredConnection(connectionId, organizationId)));

            // Act and Assert: refused with a conflict.
            assertThatThrownBy(() -> validator.ensureNoConnectionYet(organizationId))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainCloudflareError.STA_CLOUDFLARE_CONNECTION_EXISTS.getCode());
        }
    }

    @Nested
    @DisplayName("ensureAccessApplicationFree")
    class EnsureAccessApplicationFree {

        @Test
        @DisplayName("An AUD tag no connection holds is free")
        void unusedTag_passes() {
            // Arrange: no connection holds the tag.
            when(cloudflareConnectionRepository.findByAudTag(CloudflareConnectionTestData.AUD_TAG))
                    .thenReturn(Optional.empty());

            // Act and Assert: no refusal on create.
            assertThatCode(() -> validator.ensureAccessApplicationFree(CloudflareConnectionTestData.AUD_TAG, null))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("The connection's own AUD tag stays free for its update")
        void ownTag_passes() {
            // Arrange: the connection being updated holds the tag.
            when(cloudflareConnectionRepository.findByAudTag(CloudflareConnectionTestData.AUD_TAG)).thenReturn(
                    Optional.of(CloudflareConnectionTestData.aStoredConnection(connectionId, organizationId)));

            // Act and Assert: no refusal.
            assertThatCode(() -> validator.ensureAccessApplicationFree(CloudflareConnectionTestData.AUD_TAG,
                    connectionId)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An AUD tag another connection holds answers 409 CFL_STA_002")
        void tagOfAnotherConnection_isRefused() {
            // Arrange: another organization's connection holds the tag.
            when(cloudflareConnectionRepository.findByAudTag(CloudflareConnectionTestData.AUD_TAG)).thenReturn(
                    Optional.of(CloudflareConnectionTestData.aStoredConnection(UUID.randomUUID(), UUID.randomUUID())));

            // Act and Assert: refused with a conflict.
            assertThatThrownBy(() -> validator.ensureAccessApplicationFree(CloudflareConnectionTestData.AUD_TAG,
                    connectionId))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainCloudflareError.STA_CLOUDFLARE_ACCESS_APPLICATION_TAKEN.getCode());
        }
    }

    @Nested
    @DisplayName("ensureVersion")
    class EnsureVersion {

        @Test
        @DisplayName("An update based on the stored version passes")
        void currentVersion_passes() {
            // Arrange: the stored connection at version 3.
            CloudflareConnection connection = CloudflareConnectionTestData.aStoredConnection(connectionId,
                    organizationId);

            // Act and Assert: version 3 passes.
            assertThatCode(() -> validator.ensureVersion(connection, 3L)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An update based on an older version answers 409 CFL_STA_003")
        void olderVersion_isRefused() {
            // Arrange: the stored connection at version 3.
            CloudflareConnection connection = CloudflareConnectionTestData.aStoredConnection(connectionId,
                    organizationId);

            // Act and Assert: version 2 is refused.
            assertThatThrownBy(() -> validator.ensureVersion(connection, 2L))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainCloudflareError.STA_CLOUDFLARE_CONNECTION_VERSION_OUTDATED.getCode());
        }
    }
}
