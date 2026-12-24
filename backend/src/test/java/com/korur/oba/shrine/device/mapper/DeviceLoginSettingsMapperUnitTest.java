package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.request.DeviceLoginSettingsUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceLoginSettingsResponse;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * How an organization's Mac login settings move between the admin API, the stored row and the audit log.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-25
 */
@DisplayName("Mac login settings mapping")
class DeviceLoginSettingsMapperUnitTest {

    private static final String ISSUER = "https://auth.example.com/realms/staff";
    // Not a real team: a placeholder of the right form.
    private static final String TEAM_ID = "TEAMID0000";
    private static final long VERSION = 3L;
    private static final String NEW_ISSUER = "https://new.example.com/realms/staff";
    // Not a real team: a placeholder of the right form.
    private static final String NEW_TEAM_ID = "TEAMID0001";

    private final DeviceLoginSettingsMapper mapper = new DeviceLoginSettingsMapper();

    private static DeviceLoginSettings aStoredSettingsRow() {
        return DeviceLoginSettings.builder()
                .id(UUID.randomUUID())
                .organizationId(UUID.randomUUID())
                .issuer(ISSUER)
                .teamId(TEAM_ID)
                .version(VERSION)
                .build();
    }

    @Nested
    @DisplayName("Mapping a first save to a new row")
    class ToEntity {

        @Test
        @DisplayName("The new row holds the organization, the issuer and the team id, at version 1 and without id")
        void firstSave_buildsNewRow() {
            // Arrange: the organization and the settings the owner saved with version 0.
            UUID organizationId = UUID.randomUUID();
            DeviceLoginSettingsUpdateRequest request = new DeviceLoginSettingsUpdateRequest(ISSUER, TEAM_ID, 0L);

            // Act: the request is mapped.
            DeviceLoginSettings settings = mapper.toEntity(organizationId, request);

            // Assert: every field comes from the request or the organization; the sent version is not copied.
            assertThat(settings.getId()).isNull();
            assertThat(settings.getOrganizationId()).isEqualTo(organizationId);
            assertThat(settings.getIssuer()).isEqualTo(ISSUER);
            assertThat(settings.getTeamId()).isEqualTo(TEAM_ID);
            assertThat(settings.getVersion()).isEqualTo(1L);
        }
    }

    @Nested
    @DisplayName("Mapping a later save onto the stored row")
    class UpdateEntity {

        @Test
        @DisplayName("The stored row takes the issuer and the team id and keeps its id, organization and version")
        void laterSave_overwritesValues() {
            // Arrange: a stored row and new settings sent with its version.
            DeviceLoginSettings stored = aStoredSettingsRow();
            UUID id = stored.getId();
            UUID organizationId = stored.getOrganizationId();
            DeviceLoginSettingsUpdateRequest request =
                    new DeviceLoginSettingsUpdateRequest(NEW_ISSUER, NEW_TEAM_ID, VERSION);

            // Act: the request is mapped onto the row.
            mapper.updateEntity(stored, request);

            // Assert: both values are the new ones; the version is left to Hibernate.
            assertThat(stored.getId()).isEqualTo(id);
            assertThat(stored.getOrganizationId()).isEqualTo(organizationId);
            assertThat(stored.getIssuer()).isEqualTo(NEW_ISSUER);
            assertThat(stored.getTeamId()).isEqualTo(NEW_TEAM_ID);
            assertThat(stored.getVersion()).isEqualTo(VERSION);
        }
    }

    @Nested
    @DisplayName("Mapping the settings to the admin API")
    class ToResponse {

        @Test
        @DisplayName("The response shows the issuer, the team id and the version, and nothing else")
        void storedSettings_showIssuerTeamIdAndVersion() {
            // Arrange: stored settings.
            DeviceLoginSettings stored = aStoredSettingsRow();

            // Act: the settings are mapped.
            DeviceLoginSettingsResponse response = mapper.toResponse(stored);

            // Assert: all three values are the stored ones, so a change can send the version back.
            assertThat(response).isEqualTo(new DeviceLoginSettingsResponse(ISSUER, TEAM_ID, VERSION));
        }
    }

    @Nested
    @DisplayName("Mapping the settings to their audit row")
    class ToAuditValues {

        @Test
        @DisplayName("The audit row holds the issuer and then the team id")
        void storedSettings_auditIssuerThenTeamId() {
            // Arrange: stored settings.
            DeviceLoginSettings stored = aStoredSettingsRow();

            // Act: the settings are mapped.
            Map<String, Object> auditValues = mapper.toAuditValues(stored);

            // Assert: both values, in a fixed order.
            assertThat(List.copyOf(auditValues.keySet())).containsExactly("issuer", "teamId");
            assertThat(auditValues).containsEntry("issuer", ISSUER).containsEntry("teamId", TEAM_ID);
        }
    }
}
