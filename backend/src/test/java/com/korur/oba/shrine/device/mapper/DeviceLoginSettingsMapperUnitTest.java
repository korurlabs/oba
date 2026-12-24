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
import com.korur.oba.shrine.device.dto.response.DeviceLoginSettingsResponse;
import com.korur.oba.shrine.device.entity.DeviceLoginSettings;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * How an organization's Mac login settings reach the admin API and the audit log.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("Mac login settings mapping")
class DeviceLoginSettingsMapperUnitTest {

    private static final String ISSUER = "https://auth.example.com/realms/staff";
    // Not a real team: a placeholder of the right form.
    private static final String TEAM_ID = "TEAMID0000";

    private final DeviceLoginSettingsMapper mapper = new DeviceLoginSettingsMapper();

    private static DeviceLoginSettings aStoredSettingsRow() {
        return DeviceLoginSettings.builder()
                .id(UUID.randomUUID())
                .organizationId(UUID.randomUUID())
                .issuer(ISSUER)
                .teamId(TEAM_ID)
                .build();
    }

    @Nested
    @DisplayName("Mapping the settings to the admin API")
    class ToResponse {

        @Test
        @DisplayName("The response shows the issuer and the team id, and nothing else")
        void storedSettings_showIssuerAndTeamId() {
            // Arrange: stored settings.
            DeviceLoginSettings stored = aStoredSettingsRow();

            // Act: the settings are mapped.
            DeviceLoginSettingsResponse response = mapper.toResponse(stored);

            // Assert: both values are the stored ones.
            assertThat(response).isEqualTo(new DeviceLoginSettingsResponse(ISSUER, TEAM_ID));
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
