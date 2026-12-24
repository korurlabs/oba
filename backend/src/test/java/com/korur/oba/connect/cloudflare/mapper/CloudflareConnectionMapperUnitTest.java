package com.korur.oba.connect.cloudflare.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionCreateRequest;
import com.korur.oba.connect.cloudflare.dto.request.CloudflareConnectionUpdateRequest;
import com.korur.oba.connect.cloudflare.dto.response.CloudflareConnectionResponse;
import com.korur.oba.connect.cloudflare.entity.CloudflareConnection;
import com.korur.oba.connect.cloudflare.fixture.CloudflareConnectionTestData;

/**
 * Purpose:
 * The Cloudflare connection mapper copies every field between the requests, the entity, the response and
 * the audit values, and builds the caller of the posture API.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("Mapping a Cloudflare connection")
class CloudflareConnectionMapperUnitTest {

    private final CloudflareConnectionMapper mapper = new CloudflareConnectionMapper();
    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final Instant createdAt = Instant.parse("2026-12-01T09:00:00Z");
    private final Instant updatedAt = Instant.parse("2026-12-20T15:30:00Z");

    @Nested
    @DisplayName("toResponse")
    class ToResponse {

        @Test
        @DisplayName("Every field of the connection reaches the response")
        void storedConnection_mapsEveryField() {
            // Arrange: a stored connection with two different times, so a swapped or dropped time fails.
            CloudflareConnection connection = CloudflareConnection.builder()
                    .id(connectionId)
                    .teamDomain(CloudflareConnectionTestData.TEAM_DOMAIN)
                    .audTag(CloudflareConnectionTestData.AUD_TAG)
                    .version(3L)
                    .organizationId(organizationId)
                    .createdAt(createdAt)
                    .updatedAt(updatedAt)
                    .build();

            // Act: map it.
            CloudflareConnectionResponse response = mapper.toResponse(connection);

            // Assert: id, values, version and times are copied.
            assertThat(response.id()).isEqualTo(connectionId);
            assertThat(response.teamDomain()).isEqualTo(CloudflareConnectionTestData.TEAM_DOMAIN);
            assertThat(response.audTag()).isEqualTo(CloudflareConnectionTestData.AUD_TAG);
            assertThat(response.version()).isEqualTo(3L);
            assertThat(response.createdAt()).isEqualTo(createdAt);
            assertThat(response.updatedAt()).isEqualTo(updatedAt);
        }
    }

    @Nested
    @DisplayName("toPosturePrincipal")
    class ToPosturePrincipal {

        @Test
        @DisplayName("The connection's id, organization, team domain and AUD tag reach the posture caller")
        void storedConnection_mapsCaller() {
            // Arrange: a stored connection.
            CloudflareConnection connection = CloudflareConnectionTestData.aStoredConnection(connectionId,
                    organizationId);

            // Act: map it.
            CloudflarePosturePrincipal caller = mapper.toPosturePrincipal(connection);

            // Assert: every field is copied.
            assertThat(caller).isEqualTo(new CloudflarePosturePrincipal(connectionId, organizationId,
                    CloudflareConnectionTestData.TEAM_DOMAIN, CloudflareConnectionTestData.AUD_TAG));
        }
    }

    @Nested
    @DisplayName("toEntity")
    class ToEntity {

        @Test
        @DisplayName("A new connection carries the admin's values and the organization of the request")
        void createRequest_buildsConnectionOfOrganization() {
            // Arrange: the admin's values.
            CloudflareConnectionCreateRequest request = new CloudflareConnectionCreateRequest(
                    CloudflareConnectionTestData.TEAM_DOMAIN, CloudflareConnectionTestData.AUD_TAG);

            // Act: build the entity.
            CloudflareConnection connection = mapper.toEntity(organizationId, request);

            // Assert: values and owner are set, nothing else yet.
            assertThat(connection.getTeamDomain()).isEqualTo(CloudflareConnectionTestData.TEAM_DOMAIN);
            assertThat(connection.getAudTag()).isEqualTo(CloudflareConnectionTestData.AUD_TAG);
            assertThat(connection.getOrganizationId()).isEqualTo(organizationId);
            assertThat(connection.getId()).isNull();
            assertThat(connection.getCreatedById()).isNull();
        }
    }

    @Nested
    @DisplayName("updateEntity")
    class UpdateEntity {

        @Test
        @DisplayName("A full update replaces both values and keeps the owner")
        void updateRequest_replacesBothValues() {
            // Arrange: a stored connection and new values.
            CloudflareConnection connection = CloudflareConnectionTestData.aStoredConnection(connectionId,
                    organizationId);
            CloudflareConnectionUpdateRequest request = new CloudflareConnectionUpdateRequest(
                    CloudflareConnectionTestData.OTHER_TEAM_DOMAIN, CloudflareConnectionTestData.OTHER_AUD_TAG, 3L);

            // Act: apply the update.
            mapper.updateEntity(connection, request);

            // Assert: both values changed, the owner and the id did not.
            assertThat(connection.getTeamDomain()).isEqualTo(CloudflareConnectionTestData.OTHER_TEAM_DOMAIN);
            assertThat(connection.getAudTag()).isEqualTo(CloudflareConnectionTestData.OTHER_AUD_TAG);
            assertThat(connection.getOrganizationId()).isEqualTo(organizationId);
            assertThat(connection.getId()).isEqualTo(connectionId);
        }
    }

    @Nested
    @DisplayName("toAuditValues")
    class ToAuditValues {

        @Test
        @DisplayName("The audit values name the trusted team domain and AUD tag")
        void storedConnection_auditsBothValues() {
            // Arrange: a stored connection.
            CloudflareConnection connection = CloudflareConnectionTestData.aStoredConnection(connectionId,
                    organizationId);

            // Act: describe it for the audit row.
            Map<String, Object> auditValues = mapper.toAuditValues(connection);

            // Assert: exactly the two values.
            assertThat(auditValues).containsExactly(
                    Map.entry("teamDomain", CloudflareConnectionTestData.TEAM_DOMAIN),
                    Map.entry("audTag", CloudflareConnectionTestData.AUD_TAG));
        }
    }
}
