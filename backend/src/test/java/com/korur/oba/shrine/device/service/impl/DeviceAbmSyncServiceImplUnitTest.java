package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalMatchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.abm.client.AbmClient;
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;
import com.korur.oba.connect.apple.abm.dto.AbmSession;
import com.korur.oba.connect.apple.abm.dto.AbmSyncState;
import com.korur.oba.connect.apple.abm.dto.api.AbmDevice;
import com.korur.oba.connect.apple.abm.dto.api.AbmDevicePageResponse;
import com.korur.oba.connect.apple.abm.dto.api.AbmProfileRequest;
import com.korur.oba.connect.apple.abm.dto.api.AbmProfileResponse;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.connect.apple.service.AppleConnectionService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.service.DeviceAbmSyncServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceAbmEntry;
import com.korur.oba.shrine.device.service.DeviceAbmQueryService;
import com.korur.oba.shrine.device.service.DeviceAbmService;

/**
 * Purpose:
 * Pins one run of the Apple Business sync: paging, cursor storage, the cursor restart, profile
 * definition and assignment, and how failures reach the connection and the devices.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Syncing an Apple connection with Apple Business")
class DeviceAbmSyncServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");
    private static final String PROFILE = "profile-1";
    private static final String NOT_ASSIGNED = ExceptionDomainAppleError.UPS_APPLE_ABM_PROFILE_NOT_ASSIGNED.getCode();

    private final UUID connectionId = UUID.randomUUID();
    private final UUID organizationId = UUID.randomUUID();
    private final AbmServerToken serverToken = new AbmServerToken("consumer", "consumer-value", "access",
            "access-value", NOW.plusSeconds(86400));
    private final AbmSession session = new AbmSession(serverToken, "session-value");

    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;

    @Mock
    private AppleConnectionService appleConnectionService;

    @Mock
    private DeviceAbmService deviceAbmService;

    @Mock
    private DeviceAbmQueryService deviceAbmQueryService;

    @Mock
    private AbmClient abmClient;

    @Mock
    private LoggingService loggingService;

    private DeviceAbmSyncServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DeviceAbmSyncServiceImpl(appleConnectionQueryService, appleConnectionService, deviceAbmService,
                deviceAbmQueryService, abmClient, Clock.fixed(NOW, ZoneOffset.UTC), loggingService);
    }

    private void givenState(String cursor, boolean devicesFetched, String profileUuid) {
        givenState(cursor, devicesFetched, profileUuid, null);
    }

    private void givenState(String cursor, boolean devicesFetched, String profileUuid, Instant fullReadStartedAt) {
        when(appleConnectionQueryService.getAbmSyncState(connectionId)).thenReturn(new AbmSyncState(connectionId,
                organizationId, serverToken, cursor, devicesFetched, profileUuid, fullReadStartedAt));
        when(abmClient.openSession(serverToken)).thenReturn(session);
    }

    private static AbmDevicePageResponse aPage(String cursor, boolean moreToFollow, String... serialNumbers) {
        List<AbmDevice> devices = new ArrayList<>();
        for (String serialNumber : serialNumbers) {
            devices.add(new AbmDevice(serialNumber, "MacBook Pro", null, null, null, "OSX", "Mac", "empty", null,
                    null, null, NOW, null, null, null));
        }
        return new AbmDevicePageResponse(cursor, devices, NOW, moreToFollow);
    }

    @Nested
    @DisplayName("syncConnection")
    class SyncConnection {

        @Test
        @DisplayName("A first full read stores every page's Macs, then the cursor, and completes the read")
        void firstRead_storesPagesAndCursor() {
            // Arrange: two pages, nobody waits for a profile.
            givenState(null, false, PROFILE);
            when(abmClient.fetchDevices(session, null)).thenReturn(aPage("cursor-1", true, "C02A"));
            when(abmClient.fetchDevices(session, "cursor-1")).thenReturn(aPage("cursor-2", false, "C02B"));
            when(deviceAbmQueryService.listSerialNumbersAwaitingProfile(organizationId, PROFILE, 1000))
                    .thenReturn(List.of());

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: each page's Mac stored before its cursor; the second completes the read; success stored.
            InOrder order = inOrder(deviceAbmService, appleConnectionService);
            order.verify(deviceAbmService).applyAbmEntry(organizationId, new DeviceAbmEntry("C02A", NOW, null, null, NOW));
            order.verify(appleConnectionService).recordAbmDevicePosition(organizationId, connectionId, "cursor-1",
                    false);
            order.verify(deviceAbmService).applyAbmEntry(organizationId, new DeviceAbmEntry("C02B", NOW, null, null, NOW));
            order.verify(appleConnectionService).recordAbmDevicePosition(organizationId, connectionId, "cursor-2",
                    true);
            order.verify(appleConnectionService).recordAbmSyncSucceeded(organizationId, connectionId);
        }

        @Test
        @DisplayName("Devices that are not Macs are left out and only their count is logged")
        void nonMacDevices_areLeftOut() {
            // Arrange: a full read listing one Mac and one iPhone.
            givenState(null, false, PROFILE);
            AbmDevice iPhone = new AbmDevice("F2LA", "iPhone 15", null, null, null, "iOS", "iPhone", "empty", null,
                    null, null, NOW, null, null, null);
            List<AbmDevice> devices = new ArrayList<>(aPage("cursor-1", false, "C02A").devices());
            devices.add(iPhone);
            when(abmClient.fetchDevices(session, null))
                    .thenReturn(new AbmDevicePageResponse("cursor-1", devices, NOW, false));
            when(deviceAbmQueryService.listSerialNumbersAwaitingProfile(organizationId, PROFILE, 1000))
                    .thenReturn(List.of());

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: only the Mac stored; the skip logged with the connection and a count, no serial number.
            verify(deviceAbmService).applyAbmEntry(organizationId, new DeviceAbmEntry("C02A", NOW, null, null, NOW));
            verify(deviceAbmService, never()).applyAbmEntry(eq(organizationId),
                    eq(new DeviceAbmEntry("F2LA", NOW, null, null, NOW)));
            verify(loggingService).debug(any(), any(), eq(DeviceAbmSyncServiceLogConstant.NON_MAC_SKIPPED),
                    eq(connectionId), eq(1));
        }

        @Test
        @DisplayName("After the full read, the stored cursor reads the changes")
        void completedRead_syncsChanges() {
            // Arrange: the read is complete; one page of changes.
            givenState("cursor-2", true, PROFILE);
            when(abmClient.syncDevices(session, "cursor-2")).thenReturn(aPage("cursor-3", false));
            when(deviceAbmQueryService.listSerialNumbersAwaitingProfile(organizationId, PROFILE, 1000))
                    .thenReturn(List.of());

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: no full read, the new cursor stored.
            verify(abmClient, never()).fetchDevices(any(), any());
            verify(appleConnectionService).recordAbmDevicePosition(organizationId, connectionId, "cursor-3", true);
        }

        @Test
        @DisplayName("A cursor Apple no longer accepts restarts the full read in the same run")
        void expiredCursor_restartsFullRead() {
            // Arrange: the sync cursor is refused, the full read then answers.
            givenState("old-cursor", true, PROFILE);
            when(abmClient.syncDevices(session, "old-cursor"))
                    .thenThrow(new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_ABM_CURSOR_EXPIRED));
            when(abmClient.fetchDevices(session, null)).thenReturn(aPage("cursor-1", false, "C02A"));
            when(deviceAbmQueryService.listSerialNumbersAwaitingProfile(organizationId, PROFILE, 1000))
                    .thenReturn(List.of());

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: the cursor dropped first, then the full read stored; the run succeeded.
            InOrder order = inOrder(appleConnectionService);
            order.verify(appleConnectionService).recordAbmFullReadStarted(organizationId, connectionId, NOW);
            order.verify(appleConnectionService).recordAbmDevicePosition(organizationId, connectionId, "cursor-1",
                    true);
            order.verify(appleConnectionService).recordAbmSyncSucceeded(organizationId, connectionId);
        }

        @Test
        @DisplayName("A run reads at most ten pages and continues from the stored cursor next time")
        void longList_isBoundedPerRun() {
            // Arrange: Apple always has more.
            givenState(null, false, PROFILE);
            when(abmClient.fetchDevices(any(), any())).thenReturn(aPage("cursor-n", true));
            when(deviceAbmQueryService.listSerialNumbersAwaitingProfile(organizationId, PROFILE, 1000))
                    .thenReturn(List.of());

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: ten pages, the read still incomplete.
            verify(abmClient, times(10)).fetchDevices(any(), any());
            verify(appleConnectionService, times(10)).recordAbmDevicePosition(organizationId, connectionId,
                    "cursor-n", false);
        }

        @Test
        @DisplayName("Apple's failure is stored as the connection's error code and ends the run")
        void appleFailure_isStoredAsCode() {
            // Arrange: Apple refuses the read.
            givenState(null, false, PROFILE);
            when(abmClient.fetchDevices(session, null))
                    .thenThrow(new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_REFUSED));

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: the code, no assignment, no success.
            verify(appleConnectionService).recordAbmSyncFailed(organizationId, connectionId, "APL_UPS_002");
            verify(appleConnectionService, never()).recordAbmSyncSucceeded(any(), any());
            verify(abmClient, never()).assignProfile(any(), any(), any());
        }

        @Test
        @DisplayName("The first batch defines the profile with its Macs, and each Mac's outcome is stored")
        void firstBatch_definesProfile() {
            // Arrange: no profile yet; two Macs wait; Apple assigns one and refuses the other.
            givenState("cursor-2", true, null);
            when(abmClient.syncDevices(session, "cursor-2")).thenReturn(aPage("cursor-3", false));
            when(deviceAbmQueryService.listSerialNumbersAwaitingProfile(organizationId, null, 1000))
                    .thenReturn(List.of("C02A", "C02B"));
            AbmProfileRequest profile = new AbmProfileRequest("Ulak", "https://mdm.test/ulak/mdm/x/enroll", true,
                    true, false, true, null, null, null, null, null, null, null, List.of("C02A", "C02B"));
            when(appleConnectionQueryService.buildAbmEnrollmentProfile(connectionId, List.of("C02A", "C02B")))
                    .thenReturn(profile);
            when(abmClient.defineProfile(session, profile)).thenReturn(new AbmProfileResponse(PROFILE,
                    Map.of("C02A", "SUCCESS", "C02B", "NOT_ACCESSIBLE"), null));

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: the profile stored, one success, one error code, no separate assignment.
            verify(appleConnectionService).recordAbmProfile(organizationId, connectionId, PROFILE);
            verify(deviceAbmService).recordProfileOutcome(organizationId, "C02A", PROFILE, null);
            verify(deviceAbmService).recordProfileOutcome(organizationId, "C02B", PROFILE, NOT_ASSIGNED);
            verify(abmClient, never()).assignProfile(any(), any(), any());
            verify(appleConnectionService).recordAbmSyncSucceeded(organizationId, connectionId);
        }

        @Test
        @DisplayName("With a profile, waiting Macs are assigned it; a Mac Apple did not answer for shows the error")
        void profile_isAssigned() {
            // Arrange: a profile exists; two Macs wait; Apple answers only for one.
            givenState("cursor-2", true, PROFILE);
            when(abmClient.syncDevices(session, "cursor-2")).thenReturn(aPage("cursor-3", false));
            when(deviceAbmQueryService.listSerialNumbersAwaitingProfile(organizationId, PROFILE, 1000))
                    .thenReturn(List.of("C02A", "C02B"));
            when(abmClient.assignProfile(session, PROFILE, List.of("C02A", "C02B")))
                    .thenReturn(new AbmProfileResponse(PROFILE, Map.of("C02A", "SUCCESS"), null));

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: one success, one error code, the profile not defined again.
            verify(deviceAbmService).recordProfileOutcome(organizationId, "C02A", PROFILE, null);
            verify(deviceAbmService).recordProfileOutcome(organizationId, "C02B", PROFILE, NOT_ASSIGNED);
            verify(abmClient, never()).defineProfile(any(), any());
        }

        @Test
        @DisplayName("A profile that cannot be built yet stores its code after the Macs were synced")
        void profileNotBuildable_isStoredAsCode() {
            // Arrange: the connection has no push topic yet.
            givenState("cursor-2", true, null);
            when(abmClient.syncDevices(session, "cursor-2")).thenReturn(aPage("cursor-3", false, "C02A"));
            when(deviceAbmQueryService.listSerialNumbersAwaitingProfile(organizationId, null, 1000))
                    .thenReturn(List.of("C02A"));
            when(appleConnectionQueryService.buildAbmEnrollmentProfile(eq(connectionId), any()))
                    .thenThrow(new ConflictException(
                            ExceptionDomainAppleError.STA_APPLE_APNS_TOPIC_MISSING));

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: the Mac stored, the code stored, nothing defined at Apple.
            verify(deviceAbmService).applyAbmEntry(eq(organizationId), any());
            ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
            verify(appleConnectionService).recordAbmSyncFailed(eq(organizationId), eq(connectionId), code.capture());
            assertThat(code.getValue()).isEqualTo(ExceptionDomainAppleError.STA_APPLE_APNS_TOPIC_MISSING.getCode());
            verify(abmClient, never()).defineProfile(any(), any());
            verify(deviceAbmService, never()).recordProfileOutcome(any(), any(), any(), any());
        }
    }

    @Nested
    @DisplayName("Marking the Macs a full read did not name")
    class UnlistedMacs {

        private static final Instant STARTED = Instant.parse("2026-12-19T12:00:00Z");

        private void givenNobodyWaits() {
            when(deviceAbmQueryService.listSerialNumbersAwaitingProfile(organizationId, PROFILE, 1000))
                    .thenReturn(List.of());
        }

        @Test
        @DisplayName("A full read completed after an expired cursor marks the Macs it did not name removed")
        void completedFullRead_marksUnlistedRemoved() {
            // Arrange: the cursor is refused; the full read names C02A; C02G was not named since its start.
            givenState("old-cursor", true, PROFILE);
            when(abmClient.syncDevices(session, "old-cursor"))
                    .thenThrow(new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_ABM_CURSOR_EXPIRED));
            when(abmClient.fetchDevices(session, null)).thenReturn(aPage("cursor-1", false, "C02A"));
            when(deviceAbmQueryService.listSerialNumbersNotListedSince(organizationId, NOW))
                    .thenReturn(List.of("C02G"));
            givenNobodyWaits();

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: the read started, its Mac stored, C02G removed as a removal of the change list, and only
            // then the completed read stored; nothing written for another organization.
            InOrder order = inOrder(appleConnectionService, deviceAbmService);
            order.verify(appleConnectionService).recordAbmFullReadStarted(organizationId, connectionId, NOW);
            order.verify(deviceAbmService).applyAbmEntry(organizationId, new DeviceAbmEntry("C02A", NOW, null, null,
                    NOW));
            order.verify(deviceAbmService).applyAbmEntry(organizationId, new DeviceAbmEntry("C02G", null, NOW, null,
                    null));
            order.verify(appleConnectionService).recordAbmDevicePosition(organizationId, connectionId, "cursor-1",
                    true);
            verify(deviceAbmService, never()).applyAbmEntry(not(eq(organizationId)), any());
            verify(deviceAbmQueryService, never()).listSerialNumbersNotListedSince(not(eq(organizationId)), any());
        }

        @Test
        @DisplayName("A full read completed in a later run compares with the start stored on the connection")
        void fullReadOverSeveralRuns_usesStoredStart() {
            // Arrange: the read started in an earlier run and continues from its cursor.
            givenState("cursor-1", false, PROFILE, STARTED);
            when(abmClient.fetchDevices(session, "cursor-1")).thenReturn(aPage("cursor-2", false, "C02B"));
            when(deviceAbmQueryService.listSerialNumbersNotListedSince(organizationId, STARTED))
                    .thenReturn(List.of("C02G"));
            givenNobodyWaits();

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: no new start, the earlier start used, the Mac marked removed.
            verify(appleConnectionService, never()).recordAbmFullReadStarted(any(), any(), any());
            verify(deviceAbmService).applyAbmEntry(organizationId, new DeviceAbmEntry("C02G", null, NOW, null,
                    null));
        }

        @Test
        @DisplayName("A full read cut at the run's page bound marks nothing")
        void partialFullRead_marksNothing() {
            // Arrange: Apple always has more.
            givenState(null, false, PROFILE);
            when(abmClient.fetchDevices(any(), any())).thenReturn(aPage("cursor-n", true, "C02A"));
            givenNobodyWaits();

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: the read is open, nothing is checked or removed.
            verify(deviceAbmQueryService, never()).listSerialNumbersNotListedSince(any(), any());
            verify(deviceAbmService, never()).applyAbmEntry(any(), argThat((DeviceAbmEntry entry) -> entry.removedAt() != null));
        }

        @Test
        @DisplayName("A full read Apple fails marks nothing")
        void failedFullRead_marksNothing() {
            // Arrange: the cursor is refused and the full read then fails.
            givenState("old-cursor", true, PROFILE);
            when(abmClient.syncDevices(session, "old-cursor"))
                    .thenThrow(new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_ABM_CURSOR_EXPIRED));
            when(abmClient.fetchDevices(session, null))
                    .thenThrow(new BadGatewayException(ExceptionDomainAppleError.UPS_APPLE_REFUSED));

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: the failure stored, nothing checked or written.
            verify(appleConnectionService).recordAbmSyncFailed(organizationId, connectionId, "APL_UPS_002");
            verify(deviceAbmQueryService, never()).listSerialNumbersNotListedSince(any(), any());
            verify(deviceAbmService, never()).applyAbmEntry(any(), any());
        }

        @Test
        @DisplayName("A full read whose start is unknown marks nothing")
        void unknownStart_marksNothing() {
            // Arrange: the read began before its start was stored.
            givenState("cursor-1", false, PROFILE);
            when(abmClient.fetchDevices(session, "cursor-1")).thenReturn(aPage("cursor-2", false, "C02B"));
            givenNobodyWaits();

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: the read completes, nothing is checked.
            verify(deviceAbmQueryService, never()).listSerialNumbersNotListedSince(any(), any());
            verify(appleConnectionService).recordAbmDevicePosition(organizationId, connectionId, "cursor-2", true);
        }

        @Test
        @DisplayName("A page of changes after the full read marks nothing")
        void changePage_marksNothing() {
            // Arrange: the read is complete; one page of changes.
            givenState("cursor-2", true, PROFILE, STARTED);
            when(abmClient.syncDevices(session, "cursor-2")).thenReturn(aPage("cursor-3", false, "C02A"));
            givenNobodyWaits();

            // Act: run the sync.
            service.syncConnection(connectionId);

            // Assert: no check for unlisted Macs.
            verify(deviceAbmQueryService, never()).listSerialNumbersNotListedSince(any(), any());
        }
    }
}
