package com.korur.oba.connect.cloudflare.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionCreateRequest;
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionUpdateRequest;
import com.korur.oba.connect.cloudflare.dto.response.CloudflareConnectionResponse;
import com.korur.oba.connect.cloudflare.entity.CloudflareConnection;
import com.korur.oba.connect.cloudflare.exception.ExceptionDomainCloudflareError;
import com.korur.oba.connect.cloudflare.fixture.CloudflareConnectionTestData;
import com.korur.oba.connect.cloudflare.mapper.CloudflareConnectionMapper;
import com.korur.oba.connect.cloudflare.repository.CloudflareConnectionRepository;
import com.korur.oba.connect.cloudflare.validator.CloudflareConnectionValidator;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Writing a Cloudflare connection: create, update and delete, each with its checks and its audit row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Writing a Cloudflare connection")
class CloudflareConnectionServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private CloudflareConnectionRepository cloudflareConnectionRepository;

    @Mock
    private CloudflareConnectionValidator cloudflareConnectionValidator;

    @Mock
    private AuditService auditService;

    @Mock
    private AuditLogMapper auditLogMapper;

    @Mock
    private LoggingService loggingService;

    private User actor;
    private CloudflareConnectionServiceImpl service;

    @BeforeEach
    void setUp() {
        actor = User.builder().build();
        actor.setId(UUID.randomUUID());
        service = new CloudflareConnectionServiceImpl(cloudflareConnectionRepository,
                new CloudflareConnectionMapper(), cloudflareConnectionValidator, auditService, auditLogMapper,
                loggingService);
    }

    // A refusal of the store for the named constraint, as Hibernate and Spring report it.
    private static DataIntegrityViolationException aViolationOf(String constraint) {
        ConstraintViolationException violation = new ConstraintViolationException("duplicate",
                new SQLException("duplicate"), constraint);
        return new DataIntegrityViolationException("duplicate", violation);
    }

    private static CloudflareConnectionCreateRequest aCreateRequest() {
        return new CloudflareConnectionCreateRequest(CloudflareConnectionTestData.TEAM_DOMAIN,
                CloudflareConnectionTestData.AUD_TAG);
    }

    @Nested
    @DisplayName("createConnection")
    class CreateConnection {

        @Test
        @DisplayName("A new connection is owned by the organization, created by the admin and audited")
        void create_savesConnectionAndAudits() {
            // Arrange: the store gives the saved row its id.
            when(cloudflareConnectionRepository.saveAndFlush(any(CloudflareConnection.class))).thenAnswer(call -> {
                CloudflareConnection saved = call.getArgument(0);
                saved.setId(connectionId);
                return saved;
            });

            // Act: create.
            CloudflareConnectionResponse response = service.createConnection(actor, organizationId, aCreateRequest());

            // Assert: the row holds the values, the organization and the creator.
            ArgumentCaptor<CloudflareConnection> saved = ArgumentCaptor.forClass(CloudflareConnection.class);
            verify(cloudflareConnectionRepository).saveAndFlush(saved.capture());
            assertThat(saved.getValue().getOrganizationId()).isEqualTo(organizationId);
            assertThat(saved.getValue().getCreatedById()).isEqualTo(actor.getId());
            assertThat(saved.getValue().getTeamDomain()).isEqualTo(CloudflareConnectionTestData.TEAM_DOMAIN);
            assertThat(saved.getValue().getAudTag()).isEqualTo(CloudflareConnectionTestData.AUD_TAG);
            assertThat(response.id()).isEqualTo(connectionId);
            assertThat(response.teamDomain()).isEqualTo(CloudflareConnectionTestData.TEAM_DOMAIN);
            assertThat(response.audTag()).isEqualTo(CloudflareConnectionTestData.AUD_TAG);
            // Assert: both checks ran and one audit row names the new values.
            verify(cloudflareConnectionValidator).ensureNoConnectionYet(organizationId);
            verify(cloudflareConnectionValidator).ensureAccessApplicationFree(CloudflareConnectionTestData.AUD_TAG, null);
            verify(auditLogMapper).toRequest(eq(organizationId), eq(actor.getId()),
                    eq("CLOUDFLARE_CONNECTION_CREATED"), eq("CloudflareConnection"), eq(connectionId), isNull(),
                    eq(Map.of("teamDomain", CloudflareConnectionTestData.TEAM_DOMAIN,
                            "audTag", CloudflareConnectionTestData.AUD_TAG)));
            verify(auditService).logInCurrentTransaction(any());
        }

        @Test
        @DisplayName("A second connection of the organization is refused before anything is written")
        void existingConnection_isRefused() {
            // Arrange: the organization already has a connection.
            doThrow(new ConflictException(ExceptionDomainCloudflareError.STA_CLOUDFLARE_CONNECTION_EXISTS))
                    .when(cloudflareConnectionValidator).ensureNoConnectionYet(organizationId);

            // Act and Assert: 409 CFL_STA_001.
            assertThatThrownBy(() -> service.createConnection(actor, organizationId, aCreateRequest()))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainCloudflareError.STA_CLOUDFLARE_CONNECTION_EXISTS.getCode());
            // Assert: no row and no audit.
            verifyNoInteractions(cloudflareConnectionRepository, auditService);
        }

        @Test
        @DisplayName("A concurrent create of the organization that won the race answers CFL_STA_001")
        void lostOrganizationRace_answersConnectionExists() {
            // Arrange: the one-per-organization constraint refuses the row.
            when(cloudflareConnectionRepository.saveAndFlush(any(CloudflareConnection.class)))
                    .thenThrow(aViolationOf("cloudflare_connections_organization_id_uk"));

            // Act and Assert: 409 CFL_STA_001.
            assertThatThrownBy(() -> service.createConnection(actor, organizationId, aCreateRequest()))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainCloudflareError.STA_CLOUDFLARE_CONNECTION_EXISTS.getCode());
            // Assert: no audit row.
            verifyNoInteractions(auditService);
        }

        @Test
        @DisplayName("A concurrent write that took the same Access application answers CFL_STA_002")
        void lostApplicationRace_answersApplicationTaken() {
            // Arrange: the one-organization-per-application constraint refuses the row.
            when(cloudflareConnectionRepository.saveAndFlush(any(CloudflareConnection.class)))
                    .thenThrow(aViolationOf("cloudflare_connections_aud_tag_uk"));

            // Act and Assert: 409 CFL_STA_002.
            assertThatThrownBy(() -> service.createConnection(actor, organizationId, aCreateRequest()))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainCloudflareError.STA_CLOUDFLARE_ACCESS_APPLICATION_TAKEN.getCode());
        }

        @Test
        @DisplayName("Another integrity failure goes up as it is")
        void otherIntegrityFailure_isRethrown() {
            // Arrange: the store refuses the row for another constraint.
            DataIntegrityViolationException failure = aViolationOf("cloudflare_connections_organization_id_fk");
            when(cloudflareConnectionRepository.saveAndFlush(any(CloudflareConnection.class))).thenThrow(failure);

            // Act and Assert: the same exception goes up.
            assertThatThrownBy(() -> service.createConnection(actor, organizationId, aCreateRequest()))
                    .isSameAs(failure);
        }
    }

    @Nested
    @DisplayName("updateConnection")
    class UpdateConnection {

        @Test
        @DisplayName("An update replaces both values and audits the values before and after")
        void update_replacesValuesAndAudits() {
            // Arrange: the stored connection, and new values based on its version.
            CloudflareConnection connection = CloudflareConnectionTestData.aStoredConnection(connectionId,
                    organizationId);
            when(cloudflareConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            when(cloudflareConnectionRepository.saveAndFlush(connection)).thenReturn(connection);
            CloudflareConnectionUpdateRequest request = new CloudflareConnectionUpdateRequest(
                    CloudflareConnectionTestData.OTHER_TEAM_DOMAIN, CloudflareConnectionTestData.OTHER_AUD_TAG, 3L);

            // Act: update.
            CloudflareConnectionResponse response = service.updateConnection(actor, organizationId, connectionId,
                    request);

            // Assert: the version and the new tag were checked, and both values replaced.
            verify(cloudflareConnectionValidator).ensureVersion(connection, 3L);
            verify(cloudflareConnectionValidator).ensureAccessApplicationFree(
                    CloudflareConnectionTestData.OTHER_AUD_TAG, connectionId);
            assertThat(response.id()).isEqualTo(connectionId);
            assertThat(response.teamDomain()).isEqualTo(CloudflareConnectionTestData.OTHER_TEAM_DOMAIN);
            assertThat(response.audTag()).isEqualTo(CloudflareConnectionTestData.OTHER_AUD_TAG);
            assertThat(response.version()).isEqualTo(3L);
            // Assert: one audit row with the old and the new values.
            verify(auditLogMapper).toRequest(eq(organizationId), eq(actor.getId()),
                    eq("CLOUDFLARE_CONNECTION_UPDATED"), eq("CloudflareConnection"), eq(connectionId),
                    eq(Map.of("teamDomain", CloudflareConnectionTestData.TEAM_DOMAIN,
                            "audTag", CloudflareConnectionTestData.AUD_TAG)),
                    eq(Map.of("teamDomain", CloudflareConnectionTestData.OTHER_TEAM_DOMAIN,
                            "audTag", CloudflareConnectionTestData.OTHER_AUD_TAG)));
            verify(auditService).logInCurrentTransaction(any());
        }

        @Test
        @DisplayName("An update based on an outdated version changes nothing")
        void outdatedVersion_changesNothing() {
            // Arrange: the stored connection, and an update based on an older version.
            CloudflareConnection connection = CloudflareConnectionTestData.aStoredConnection(connectionId,
                    organizationId);
            when(cloudflareConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);
            doThrow(new ConflictException(ExceptionDomainCloudflareError.STA_CLOUDFLARE_CONNECTION_VERSION_OUTDATED))
                    .when(cloudflareConnectionValidator).ensureVersion(connection, 2L);
            CloudflareConnectionUpdateRequest request = new CloudflareConnectionUpdateRequest(
                    CloudflareConnectionTestData.OTHER_TEAM_DOMAIN, CloudflareConnectionTestData.OTHER_AUD_TAG, 2L);

            // Act and Assert: 409 CFL_STA_003.
            assertThatThrownBy(() -> service.updateConnection(actor, organizationId, connectionId, request))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainCloudflareError.STA_CLOUDFLARE_CONNECTION_VERSION_OUTDATED.getCode());
            // Assert: the stored values and the store are untouched, no audit row.
            assertThat(connection.getAudTag()).isEqualTo(CloudflareConnectionTestData.AUD_TAG);
            verify(cloudflareConnectionRepository, never()).saveAndFlush(any());
            verifyNoInteractions(auditService);
        }
    }

    @Nested
    @DisplayName("deleteConnection")
    class DeleteConnection {

        @Test
        @DisplayName("A delete removes the connection and audits what it trusted")
        void delete_removesConnectionAndAudits() {
            // Arrange: the stored connection.
            CloudflareConnection connection = CloudflareConnectionTestData.aStoredConnection(connectionId,
                    organizationId);
            when(cloudflareConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenReturn(connection);

            // Act: delete.
            service.deleteConnection(actor, organizationId, connectionId);

            // Assert: the row is deleted and one audit row names what it trusted.
            verify(cloudflareConnectionRepository).delete(connection);
            verify(auditLogMapper).toRequest(eq(organizationId), eq(actor.getId()),
                    eq("CLOUDFLARE_CONNECTION_DELETED"), eq("CloudflareConnection"), eq(connectionId),
                    eq(Map.of("teamDomain", CloudflareConnectionTestData.TEAM_DOMAIN,
                            "audTag", CloudflareConnectionTestData.AUD_TAG)), isNull());
            verify(auditService).logInCurrentTransaction(any());
        }

        @Test
        @DisplayName("A connection of another organization is not deleted")
        void connectionOfAnotherOrganization_isNotDeleted() {
            // Arrange: the organization has no such connection.
            when(cloudflareConnectionValidator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .thenThrow(new NotFoundException(ExceptionDomainCloudflareError.NOT_CLOUDFLARE_CONNECTION_FOUND));

            // Act and Assert: 404 CFL_NOT_001.
            assertThatThrownBy(() -> service.deleteConnection(actor, organizationId, connectionId))
                    .isInstanceOf(NotFoundException.class);
            // Assert: nothing deleted, no audit row.
            verifyNoInteractions(cloudflareConnectionRepository, auditService);
        }
    }
}
