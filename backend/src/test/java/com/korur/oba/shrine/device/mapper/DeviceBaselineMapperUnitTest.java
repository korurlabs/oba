package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.request.DeviceBaselineUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.entity.DeviceBaseline;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Pins what the device baseline mapper builds: the effective baseline, the admin API response, and the row a
 * change writes.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping the device baseline")
class DeviceBaselineMapperUnitTest {

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private LoggingService loggingService;

    private DeviceBaselineMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new DeviceBaselineMapper(userQueryService, loggingService);
    }

    @Nested
    @DisplayName("Building the effective baseline from the organization's row")
    class ToEntry {

        @Test
        @DisplayName("Every field comes from the row, which is not the defaults")
        void row_givesEveryField() {
            // Arrange: an organization's own baseline.
            DeviceBaseline row = DeviceBaseline.builder()
                    .organizationId(UUID.randomUUID())
                    .fileVaultRequired(true)
                    .firewallEnabled(false)
                    .screenLockSeconds(120)
                    .minimumPasswordLength(20)
                    .updateDeadlineDays(3)
                    .minimumMacosVersion("15.0.1")
                    .build();

            // Act: the row is mapped.
            DeviceBaselineEntry baseline = mapper.toEntry(row);

            // Assert: the entry repeats the row.
            assertThat(baseline).isEqualTo(new DeviceBaselineEntry(true, false, 120, 20, 3, "15.0.1", false));
        }
    }

    @Nested
    @DisplayName("Building the defaults")
    class ToDefaultEntry {

        @Test
        @DisplayName("The defaults are a safe fleet and say that they are the defaults")
        void defaults_areSafe() {
            // Act: the defaults are built.
            DeviceBaselineEntry baseline = mapper.toDefaultEntry();

            // Assert: FileVault and firewall on, five minutes, twelve characters, two weeks, macOS 14.
            assertThat(baseline).isEqualTo(new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", true));
        }
    }

    @Nested
    @DisplayName("Building the Policy tab answer from the organization's row")
    class ToResponse {

        @Test
        @DisplayName("The answer repeats every setting, who changed it last by name and when")
        void row_givesEveryField() {
            // Arrange: an organization's own baseline, last changed by one of its OWNERs, found with deleted people.
            UUID organizationId = UUID.randomUUID();
            UUID editorId = UUID.randomUUID();
            Instant changedAt = Instant.parse("2026-12-22T09:30:00Z");
            DeviceBaseline row = DeviceBaseline.builder()
                    .organizationId(organizationId)
                    .fileVaultRequired(false)
                    .firewallEnabled(true)
                    .screenLockSeconds(900)
                    .minimumPasswordLength(8)
                    .updateDeadlineDays(30)
                    .minimumMacosVersion("13.6")
                    .updatedByUserId(editorId)
                    .updatedAt(changedAt)
                    .version(4L)
                    .build();

            User editor = User.builder().id(editorId)
                    .profile(UserProfile.builder().firstName("Ayse").lastName("Yilmaz").build()).build();
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(editorId)))
                    .thenReturn(List.of(editor));

            // Act: the row is mapped.
            DeviceBaselineResponse baseline = mapper.toResponse(row);

            // Assert: every field is carried over, the editor's id and name, the change time and the version included.
            assertThat(baseline).isEqualTo(new DeviceBaselineResponse(false, true, 900, 8, 30, "13.6", changedAt,
                    editorId, "Ayse", "Yilmaz", 4L));
        }

        @Test
        @DisplayName("A row without a recorded editor looks nobody up and names nobody")
        void rowWithoutEditor_looksNobodyUp() {
            // Arrange: an organization's own baseline with no editor recorded.
            Instant changedAt = Instant.parse("2026-12-22T09:30:00Z");
            DeviceBaseline row = DeviceBaseline.builder()
                    .organizationId(UUID.randomUUID())
                    .fileVaultRequired(true)
                    .firewallEnabled(true)
                    .screenLockSeconds(300)
                    .minimumPasswordLength(12)
                    .updateDeadlineDays(14)
                    .minimumMacosVersion("14.0")
                    .updatedAt(changedAt)
                    .build();

            // Act: the row is mapped.
            DeviceBaselineResponse baseline = mapper.toResponse(row);

            // Assert: the editor fields stay null and no user is read.
            assertThat(baseline).isEqualTo(
                    new DeviceBaselineResponse(true, true, 300, 12, 14, "14.0", changedAt, null, null, null, 1L));
            verifyNoInteractions(userQueryService);
        }

        @Test
        @DisplayName("An editor who cannot be found keeps the id with null names")
        void editorNotFound_keepsIdWithoutNames() {
            // Arrange: an organization's own baseline whose recorded editor the user lookup does not return.
            UUID organizationId = UUID.randomUUID();
            UUID editorId = UUID.randomUUID();
            Instant changedAt = Instant.parse("2026-12-22T09:30:00Z");
            DeviceBaseline row = DeviceBaseline.builder()
                    .organizationId(organizationId)
                    .fileVaultRequired(true)
                    .firewallEnabled(true)
                    .screenLockSeconds(300)
                    .minimumPasswordLength(12)
                    .updateDeadlineDays(14)
                    .minimumMacosVersion("14.0")
                    .updatedByUserId(editorId)
                    .updatedAt(changedAt)
                    .build();
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(editorId)))
                    .thenReturn(List.of());

            // Act: the row is mapped.
            DeviceBaselineResponse baseline = mapper.toResponse(row);

            // Assert: the editor id is kept and both names are null.
            assertThat(baseline).isEqualTo(
                    new DeviceBaselineResponse(true, true, 300, 12, 14, "14.0", changedAt, editorId, null, null, 1L));
        }
    }

    @Nested
    @DisplayName("Building the Policy tab answer from the defaults")
    class ToDefaultResponse {

        @Test
        @DisplayName("The defaults have no change time and no editor")
        void defaults_haveNoEditor() {
            // Act: the defaults are mapped.
            DeviceBaselineResponse baseline = mapper.toDefaultResponse();

            // Assert: the default settings, with the change time and the editor null and version 0, which a first
            // change sends back.
            assertThat(baseline).isEqualTo(
                    new DeviceBaselineResponse(true, true, 300, 12, 14, "14.0", null, null, null, null, 0L));
        }
    }

    @Nested
    @DisplayName("Building the organization's first row from a change")
    class ToEntity {

        @Test
        @DisplayName("The new row carries the organization, all six requested settings and version 1")
        void request_fillsEveryField() {
            // Arrange: a request with every setting away from the defaults.
            UUID organizationId = UUID.randomUUID();
            DeviceBaselineUpdateRequest request = new DeviceBaselineUpdateRequest(false, false, 60, 64, 1, "15.1",
                    0L);

            // Act: the request is mapped to the organization's new row.
            DeviceBaseline baseline = mapper.toEntity(organizationId, request);

            // Assert: every field of the request, the organization, version 1, and no editor before the service
            // sets one.
            assertThat(baseline.getOrganizationId()).isEqualTo(organizationId);
            assertThat(baseline.isFileVaultRequired()).isFalse();
            assertThat(baseline.isFirewallEnabled()).isFalse();
            assertThat(baseline.getScreenLockSeconds()).isEqualTo(60);
            assertThat(baseline.getMinimumPasswordLength()).isEqualTo(64);
            assertThat(baseline.getUpdateDeadlineDays()).isEqualTo(1);
            assertThat(baseline.getMinimumMacosVersion()).isEqualTo("15.1");
            assertThat(baseline.getVersion()).isEqualTo(1L);
            assertThat(baseline.getId()).isNull();
            assertThat(baseline.getUpdatedByUserId()).isNull();
        }
    }

    @Nested
    @DisplayName("Overwriting the organization's row with a change")
    class UpdateEntity {

        @Test
        @DisplayName("Every requested setting replaces the stored one; id, organization, editor and version stay")
        void request_overwritesEverySetting() {
            // Arrange: a stored row and a request that differs in every setting.
            UUID baselineId = UUID.randomUUID();
            UUID organizationId = UUID.randomUUID();
            UUID editorId = UUID.randomUUID();
            DeviceBaseline baseline = DeviceBaseline.builder()
                    .id(baselineId)
                    .organizationId(organizationId)
                    .fileVaultRequired(true)
                    .firewallEnabled(true)
                    .screenLockSeconds(300)
                    .minimumPasswordLength(12)
                    .updateDeadlineDays(14)
                    .minimumMacosVersion("14.0")
                    .updatedByUserId(editorId)
                    .version(5L)
                    .build();
            DeviceBaselineUpdateRequest request = new DeviceBaselineUpdateRequest(false, false, 3600, 8, 30, "15.1.2",
                    5L);

            // Act: the request is applied to the row.
            mapper.updateEntity(baseline, request);

            // Assert: the six settings come from the request; the version is left to Hibernate.
            assertThat(baseline.isFileVaultRequired()).isFalse();
            assertThat(baseline.isFirewallEnabled()).isFalse();
            assertThat(baseline.getScreenLockSeconds()).isEqualTo(3600);
            assertThat(baseline.getMinimumPasswordLength()).isEqualTo(8);
            assertThat(baseline.getUpdateDeadlineDays()).isEqualTo(30);
            assertThat(baseline.getMinimumMacosVersion()).isEqualTo("15.1.2");
            assertThat(baseline.getId()).isEqualTo(baselineId);
            assertThat(baseline.getOrganizationId()).isEqualTo(organizationId);
            assertThat(baseline.getUpdatedByUserId()).isEqualTo(editorId);
            assertThat(baseline.getVersion()).isEqualTo(5L);
        }
    }
}
