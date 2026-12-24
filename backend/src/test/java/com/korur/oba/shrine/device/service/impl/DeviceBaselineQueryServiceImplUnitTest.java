package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.response.DeviceBaselineResponse;
import com.korur.oba.shrine.device.entity.DeviceBaseline;
import com.korur.oba.shrine.device.mapper.DeviceBaselineMapper;
import com.korur.oba.shrine.device.repository.DeviceBaselineRepository;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Pins the effective device baseline: the organization's own row, or the defaults without writing one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the device baseline")
class DeviceBaselineQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DeviceBaselineRepository deviceBaselineRepository;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private LoggingService loggingService;

    private DeviceBaselineQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        DeviceBaselineMapper mapper = new DeviceBaselineMapper(userQueryService, loggingService);
        service = new DeviceBaselineQueryServiceImpl(deviceBaselineRepository, mapper, loggingService);
    }

    @Nested
    @DisplayName("getEffectiveBaseline")
    class GetEffectiveBaseline {

        @Test
        @DisplayName("An organization without a baseline follows the defaults")
        void noRow_givesDefaults() {
            // Arrange: the organization never set a baseline.
            when(deviceBaselineRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act: the effective baseline is read.
            DeviceBaselineEntry baseline = service.getEffectiveBaseline(organizationId);

            // Assert: the defaults apply and nothing is written.
            assertThat(baseline).isEqualTo(new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", true));
            verify(deviceBaselineRepository).findByOrganizationId(organizationId);
        }

        @Test
        @DisplayName("An organization's own baseline wins over the defaults")
        void ownRow_givesRow() {
            // Arrange: the organization set a weaker baseline with a week to update.
            DeviceBaseline row = DeviceBaseline.builder()
                    .organizationId(organizationId)
                    .fileVaultRequired(false)
                    .firewallEnabled(false)
                    .screenLockSeconds(900)
                    .minimumPasswordLength(8)
                    .updateDeadlineDays(7)
                    .minimumMacosVersion("15.1")
                    .build();
            when(deviceBaselineRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(row));

            // Act: the effective baseline is read.
            DeviceBaselineEntry baseline = service.getEffectiveBaseline(organizationId);

            // Assert: every field is the organization's.
            assertThat(baseline).isEqualTo(new DeviceBaselineEntry(false, false, 900, 8, 7, "15.1", false));
        }
    }

    @Nested
    @DisplayName("Getting the device baseline for the Policy tab")
    class GetBaseline {

        @Test
        @DisplayName("An organization without a baseline sees the defaults without an editor, and no row is written")
        void noRow_answersDefaults() {
            // Arrange: the organization never set a baseline.
            when(deviceBaselineRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act: an admin opens the Policy tab.
            DeviceBaselineResponse baseline = service.getBaseline(organizationId);

            // Assert: the defaults come back without an editor or change time, and the repository is only read.
            assertThat(baseline).isEqualTo(
                    new DeviceBaselineResponse(true, true, 300, 12, 14, "14.0", null, null, null, null, 0L));
            verify(deviceBaselineRepository).findByOrganizationId(organizationId);
            verifyNoMoreInteractions(deviceBaselineRepository);
        }

        @Test
        @DisplayName("An organization's own baseline is shown with every field, who changed it last and when")
        void ownRow_answersRow() {
            // Arrange: the organization set its own baseline.
            UUID editorId = UUID.randomUUID();
            Instant changedAt = Instant.parse("2026-12-22T09:30:00Z");
            DeviceBaseline row = DeviceBaseline.builder()
                    .organizationId(organizationId)
                    .fileVaultRequired(true)
                    .firewallEnabled(false)
                    .screenLockSeconds(600)
                    .minimumPasswordLength(16)
                    .updateDeadlineDays(5)
                    .minimumMacosVersion("15.2")
                    .updatedByUserId(editorId)
                    .updatedAt(changedAt)
                    .build();
            when(deviceBaselineRepository.findByOrganizationId(organizationId)).thenReturn(Optional.of(row));
            User editor = User.builder().id(editorId)
                    .profile(UserProfile.builder().firstName("Ayse").lastName("Yilmaz").build()).build();
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(editorId)))
                    .thenReturn(List.of(editor));

            // Act: an admin opens the Policy tab.
            DeviceBaselineResponse baseline = service.getBaseline(organizationId);

            // Assert: every field is the organization's, the editor and the change time included.
            assertThat(baseline).isEqualTo(new DeviceBaselineResponse(true, false, 600, 16, 5, "15.2", changedAt,
                    editorId, "Ayse", "Yilmaz", 1L));
        }
    }
}
