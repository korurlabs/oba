package com.korur.oba.connect.cloudflare.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.connect.cloudflare.dto.response.CloudflareConnectionResponse;
import com.korur.oba.connect.cloudflare.fixture.CloudflareConnectionTestData;
import com.korur.oba.connect.cloudflare.mapper.CloudflareConnectionMapper;
import com.korur.oba.connect.cloudflare.repository.CloudflareConnectionRepository;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Reading a Cloudflare connection: the admin's list, the organization lookup of a posture request and the team
 * name the organization's Macs enroll WARP in.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading a Cloudflare connection")
class CloudflareConnectionQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private CloudflareConnectionRepository cloudflareConnectionRepository;

    @Mock
    private LoggingService loggingService;

    private CloudflareConnectionQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new CloudflareConnectionQueryServiceImpl(cloudflareConnectionRepository,
                new CloudflareConnectionMapper(), loggingService);
    }

    @Nested
    @DisplayName("listConnections")
    class ListConnections {

        @Test
        @DisplayName("The organization's one connection is listed")
        void organizationHasConnection_listsIt() {
            // Arrange: the organization has its connection.
            when(cloudflareConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(
                    CloudflareConnectionTestData.aStoredConnection(connectionId, organizationId)));

            // Act: list.
            List<CloudflareConnectionResponse> responses = service.listConnections(organizationId);

            // Assert: the one connection.
            assertThat(responses).hasSize(1);
            assertThat(responses.get(0).id()).isEqualTo(connectionId);
            assertThat(responses.get(0).audTag()).isEqualTo(CloudflareConnectionTestData.AUD_TAG);
        }

        @Test
        @DisplayName("An organization without a connection gets an empty list")
        void organizationHasNoConnection_listsNothing() {
            // Arrange: no connection.
            when(cloudflareConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act: list.
            List<CloudflareConnectionResponse> responses = service.listConnections(organizationId);

            // Assert: empty.
            assertThat(responses).isEmpty();
        }
    }

    @Nested
    @DisplayName("findAccessApplication")
    class FindAccessApplication {

        @Test
        @DisplayName("The Access application of a connection resolves to that connection's caller")
        void connectedApplication_resolvesCaller() {
            // Arrange: a connection holds the tag and the team domain.
            when(cloudflareConnectionRepository.findByAudTagAndTeamDomain(
                    CloudflareConnectionTestData.AUD_TAG, CloudflareConnectionTestData.TEAM_DOMAIN))
                    .thenReturn(Optional.of(CloudflareConnectionTestData.aStoredConnection(connectionId,
                            organizationId)));

            // Act: look the application up.
            Optional<CloudflarePosturePrincipal> found = service.findAccessApplication(
                    CloudflareConnectionTestData.TEAM_DOMAIN, CloudflareConnectionTestData.AUD_TAG);

            // Assert: the connection's caller, with its organization.
            assertThat(found).contains(new CloudflarePosturePrincipal(connectionId, organizationId,
                    CloudflareConnectionTestData.TEAM_DOMAIN, CloudflareConnectionTestData.AUD_TAG));
        }

        @Test
        @DisplayName("An Access application no organization connected resolves to nothing")
        void unknownApplication_resolvesNothing() {
            // Arrange: no connection holds the pair.
            when(cloudflareConnectionRepository.findByAudTagAndTeamDomain(
                    CloudflareConnectionTestData.AUD_TAG, CloudflareConnectionTestData.OTHER_TEAM_DOMAIN))
                    .thenReturn(Optional.empty());

            // Act: look the application up with another team's issuer.
            Optional<CloudflarePosturePrincipal> found = service.findAccessApplication(
                    CloudflareConnectionTestData.OTHER_TEAM_DOMAIN, CloudflareConnectionTestData.AUD_TAG);

            // Assert: nothing.
            assertThat(found).isEmpty();
        }
    }

    @Nested
    @DisplayName("Finding the team the organization's Macs enroll WARP in")
    class FindTeamName {

        @Test
        @DisplayName("The team name is the connection's team domain without the cloudflareaccess.com suffix")
        void organizationHasConnection_findsTeamName() {
            // Arrange: the organization connected korur.cloudflareaccess.com.
            when(cloudflareConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(
                    CloudflareConnectionTestData.aStoredConnection(connectionId, organizationId)));

            // Act: find the team.
            Optional<String> teamName = service.findTeamName(organizationId);

            // Assert: the first label of the team domain.
            assertThat(teamName).contains("korur");
        }

        @Test
        @DisplayName("An organization without a connection has no team")
        void organizationHasNoConnection_findsNothing() {
            // Arrange: no connection.
            when(cloudflareConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act: find the team.
            Optional<String> teamName = service.findTeamName(organizationId);

            // Assert: nothing.
            assertThat(teamName).isEmpty();
        }
    }
}
