package com.korur.oba.shrine.device.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.keycloak.exception.ExceptionDomainKeycloakError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.scheduler.UlakLoginProfileSchedulerLogConstant;
import com.korur.oba.shrine.device.dto.projection.DeviceAppListTargetProjection;
import com.korur.oba.shrine.device.dto.projection.DeviceLoginProfileTargetProjection;
import com.korur.oba.shrine.device.exception.ExceptionDomainDeviceError;
import com.korur.oba.shrine.device.service.DeviceInventoryService;
import com.korur.oba.shrine.device.service.DeviceLoginProfileDeliveryService;
import com.korur.oba.shrine.device.service.DeviceLoginProfileQueryService;
import com.korur.oba.shrine.device.service.DeviceLoginProfileService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * Unit tests of the rollout that sends each Mac its login profile.
 *
 * Bigger picture:
 * One batch per run, each Mac under its own organization, and one broken Mac never stops the rest, also when
 * the login server refuses its token. A refused organization costs one token request per run, and a login server
 * that serves nobody stops the run. A Mac that just accepted the login app is asked for its apps first, and a
 * failure there never holds back a profile.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("The login profile rollout")
class UlakLoginProfileSchedulerUnitTest {

    // The batch of one run.
    private static final int BATCH_SIZE = 50;
    private static final String FAILURE_MESSAGE = "database unavailable";

    @Mock
    private DeviceLoginProfileQueryService deviceLoginProfileQueryService;

    @Mock
    private DeviceLoginProfileDeliveryService deviceLoginProfileDeliveryService;

    @Mock
    private DeviceLoginProfileService deviceLoginProfileService;

    @Mock
    private DeviceInventoryService deviceInventoryService;

    @Mock
    private LoggingService loggingService;

    private UlakLoginProfileScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new UlakLoginProfileScheduler(deviceLoginProfileQueryService, deviceLoginProfileDeliveryService,
                deviceLoginProfileService, deviceInventoryService, loggingService);
    }

    /** A Mac of its own organization that needs a login profile. */
    private static DeviceLoginProfileTargetProjection aMac() {
        DeviceLoginProfileTargetProjection mac = mock(DeviceLoginProfileTargetProjection.class);
        when(mac.getOrganizationId()).thenReturn(UUID.randomUUID());
        when(mac.getDeviceId()).thenReturn(UUID.randomUUID());
        return mac;
    }

    /** A Mac of the given organization that needs a login profile. */
    private static DeviceLoginProfileTargetProjection aMacOf(UUID organizationId) {
        DeviceLoginProfileTargetProjection mac = mock(DeviceLoginProfileTargetProjection.class);
        when(mac.getOrganizationId()).thenReturn(organizationId);
        when(mac.getDeviceId()).thenReturn(UUID.randomUUID());
        return mac;
    }

    /** A Mac of its own organization that accepted the login app and has not listed it. */
    private static DeviceAppListTargetProjection aMacToAsk() {
        DeviceAppListTargetProjection mac = mock(DeviceAppListTargetProjection.class);
        when(mac.getOrganizationId()).thenReturn(UUID.randomUUID());
        when(mac.getDeviceId()).thenReturn(UUID.randomUUID());
        return mac;
    }

    @Nested
    @DisplayName("Sending the login profiles of one batch of Macs")
    class DeliverLoginProfiles {

        @Test
        @DisplayName("Every listed Mac is delivered to under its own organization")
        void listedMacs_eachDeliveredUnderItsOrganization() {
            // Arrange: two Macs of different organizations need a profile.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: each Mac is delivered to with its own organization.
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(first.getOrganizationId(),
                    first.getDeviceId());
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(second.getOrganizationId(),
                    second.getDeviceId());
        }

        @Test
        @DisplayName("A Mac another run claimed since it was listed does not stop the rest of the batch")
        void macClaimedElsewhere_othersStillDelivered() {
            // Arrange: an overlapping run claimed the first Mac after this run listed it.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(first.getOrganizationId(),
                    first.getDeviceId())).thenReturn(false);

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the second Mac is still delivered to.
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(second.getOrganizationId(),
                    second.getDeviceId());
        }

        @Test
        @DisplayName("A Mac whose token answer cannot be read does not stop the rest of the batch")
        void unreadableAnswerForOneMac_othersStillDelivered() {
            // Arrange: the login server sends an unreadable answer for the first Mac.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(first.getOrganizationId(),
                    first.getDeviceId()))
                    .thenThrow(new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_ANSWER_UNREADABLE));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the second Mac is still delivered to.
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(second.getOrganizationId(),
                    second.getDeviceId());
        }

        @Test
        @DisplayName("A Mac whose token the login server refuses does not stop the next Mac")
        void refusedMacToken_nextMacStillDelivered() {
            // Arrange: the login server refuses the token of the first Mac.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(first.getOrganizationId(),
                    first.getDeviceId()))
                    .thenThrow(new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_MAC_REFUSED));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the second Mac is still delivered to.
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(second.getOrganizationId(),
                    second.getDeviceId());
        }

        @Test
        @DisplayName("After a refused organization, its other Macs are claimed without a token request")
        void refusedOrganization_laterMacsClaimedWithoutTokenRequest() {
            // Arrange: two Macs of one organization this server may not register.
            UUID organizationId = UUID.randomUUID();
            DeviceLoginProfileTargetProjection first = aMacOf(organizationId);
            DeviceLoginProfileTargetProjection second = aMacOf(organizationId);
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(organizationId, first.getDeviceId()))
                    .thenThrow(new ServiceUnavailableException(
                            ExceptionDomainKeycloakError.UPS_KEYCLOAK_REALM_NOT_SERVED));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the second Mac is claimed, so it leaves the list for a while, and asks for no token.
            verify(deviceLoginProfileService).claimMac(organizationId, second.getDeviceId());
            verify(deviceLoginProfileDeliveryService, never()).deliverLoginProfile(organizationId,
                    second.getDeviceId());
        }

        @Test
        @DisplayName("A refused organization does not stop the Macs of other organizations")
        void refusedOrganization_otherOrganizationsStillDelivered() {
            // Arrange: the first Mac's organization is refused, the second Mac belongs to another one.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(first.getOrganizationId(),
                    first.getDeviceId())).thenThrow(new ServiceUnavailableException(
                            ExceptionDomainKeycloakError.UPS_KEYCLOAK_REALM_NOT_SERVED));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the second Mac is still delivered to.
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(second.getOrganizationId(),
                    second.getDeviceId());
        }

        @Test
        @DisplayName("A login server that cannot be reached stops the run, so the next run tries the rest")
        void loginServerUnreachable_runStops() {
            // Arrange: the login server cannot be reached for the first Mac.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(first.getOrganizationId(),
                    first.getDeviceId()))
                    .thenThrow(new BadGatewayException(ExceptionDomainKeycloakError.UPS_KEYCLOAK_UNAVAILABLE));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the second Mac is neither delivered to nor claimed.
            verify(deviceLoginProfileDeliveryService, never()).deliverLoginProfile(second.getOrganizationId(),
                    second.getDeviceId());
            verifyNoInteractions(deviceLoginProfileService);
        }

        @Test
        @DisplayName("A login server that is not set up stops the run, so the next run tries the rest")
        void loginServerNotConfigured_runStops() {
            // Arrange: the service account of the login server is not set up.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(first.getOrganizationId(),
                    first.getDeviceId())).thenThrow(new ServiceUnavailableException(
                            ExceptionDomainKeycloakError.UPS_KEYCLOAK_REGISTRAR_NOT_CONFIGURED));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the second Mac is not delivered to.
            verify(deviceLoginProfileDeliveryService, never()).deliverLoginProfile(second.getOrganizationId(),
                    second.getDeviceId());
        }

        @Test
        @DisplayName("An unexpected failure on one Mac does not stop the rest of the batch")
        void unexpectedFailure_othersStillDelivered() {
            // Arrange: delivering to the first Mac fails unexpectedly.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(first.getOrganizationId(),
                    first.getDeviceId())).thenThrow(new IllegalStateException(FAILURE_MESSAGE));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the second Mac is still delivered to.
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(second.getOrganizationId(),
                    second.getDeviceId());
        }

        @Test
        @DisplayName("A failed read delivers nothing and the run ends without an exception")
        void failedRead_deliversNothing() {
            // Arrange: the read of the Macs fails.
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenThrow(new IllegalStateException(FAILURE_MESSAGE));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: no Mac is delivered to.
            verifyNoInteractions(deviceLoginProfileDeliveryService);
        }

        @Test
        @DisplayName("The run carries one request id while it delivers, and leaves none behind on the thread")
        void run_carriesOneRequestIdAndClearsItAfter() {
            // Arrange: two Macs need a profile, and each records the request id it was delivered under.
            DeviceLoginProfileTargetProjection first = aMac();
            DeviceLoginProfileTargetProjection second = aMac();
            List<String> requestIdsSeen = new ArrayList<>();
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceLoginProfileDeliveryService.deliverLoginProfile(any(), any())).thenAnswer(invocation -> {
                requestIdsSeen.add(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                return true;
            });

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: both Macs saw the same id, and the thread holds none after the run.
            assertThat(requestIdsSeen).hasSize(2);
            assertThat(requestIdsSeen.get(0)).isNotBlank().isEqualTo(requestIdsSeen.get(1));
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
        }

        @Test
        @DisplayName("Every Mac that just accepted the login app is asked for its apps under its own organization")
        void macsThatAcceptedTheApp_eachAskedUnderItsOrganization() {
            // Arrange: two Macs of different organizations accepted the login app and have not listed it.
            DeviceAppListTargetProjection first = aMacToAsk();
            DeviceAppListTargetProjection second = aMacToAsk();
            when(deviceLoginProfileQueryService.listMacsToAskForTheirApps(BATCH_SIZE))
                    .thenReturn(List.of(first, second));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: each Mac is asked with its own organization.
            verify(deviceInventoryService).queueInventory(first.getOrganizationId(), first.getDeviceId());
            verify(deviceInventoryService).queueInventory(second.getOrganizationId(), second.getDeviceId());
        }

        @Test
        @DisplayName("A Mac that cannot be asked for its apps does not stop the next one")
        void macThatCannotBeAsked_othersStillAsked() {
            // Arrange: asking the first Mac fails unexpectedly.
            DeviceAppListTargetProjection first = aMacToAsk();
            DeviceAppListTargetProjection second = aMacToAsk();
            when(deviceLoginProfileQueryService.listMacsToAskForTheirApps(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceInventoryService.queueInventory(first.getOrganizationId(), first.getDeviceId()))
                    .thenThrow(new IllegalStateException(FAILURE_MESSAGE));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the second Mac is still asked.
            verify(deviceInventoryService).queueInventory(second.getOrganizationId(), second.getDeviceId());
        }

        @Test
        @DisplayName("A Mac deleted since it was listed is logged at warn and does not stop the next one")
        void deletedMacToAsk_loggedAtWarnAndOthersStillAsked() {
            // Arrange: the first Mac was deleted since it was listed.
            DeviceAppListTargetProjection first = aMacToAsk();
            DeviceAppListTargetProjection second = aMacToAsk();
            when(deviceLoginProfileQueryService.listMacsToAskForTheirApps(BATCH_SIZE))
                    .thenReturn(List.of(first, second));
            when(deviceInventoryService.queueInventory(first.getOrganizationId(), first.getDeviceId()))
                    .thenThrow(new NotFoundException(ExceptionDomainDeviceError.NOT_DEVICE_FOUND));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the refusal is a warning with its code, never an error, and the second Mac is still asked.
            UUID deletedDeviceId = first.getDeviceId();
            verify(loggingService).warn(any(), any(), eq(UlakLoginProfileSchedulerLogConstant.APP_LIST_REFUSED),
                    eq(deletedDeviceId), eq(ExceptionDomainDeviceError.NOT_DEVICE_FOUND.getCode()));
            verify(loggingService, never()).error(any(), any(),
                    eq(UlakLoginProfileSchedulerLogConstant.APP_LIST_FAILED), any(), any());
            verify(deviceInventoryService).queueInventory(second.getOrganizationId(), second.getDeviceId());
        }

        @Test
        @DisplayName("A Mac that cannot be asked for its apps does not stop the profiles of the run")
        void macThatCannotBeAsked_profilesStillDelivered() {
            // Arrange: asking a Mac for its apps fails, and another Mac needs a profile.
            DeviceAppListTargetProjection macToAsk = aMacToAsk();
            DeviceLoginProfileTargetProjection macInNeed = aMac();
            when(deviceLoginProfileQueryService.listMacsToAskForTheirApps(BATCH_SIZE)).thenReturn(List.of(macToAsk));
            when(deviceInventoryService.queueInventory(macToAsk.getOrganizationId(), macToAsk.getDeviceId()))
                    .thenThrow(new IllegalStateException(FAILURE_MESSAGE));
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE)).thenReturn(List.of(macInNeed));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: the Mac in need is still delivered to.
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(macInNeed.getOrganizationId(),
                    macInNeed.getDeviceId());
        }

        @Test
        @DisplayName("A failed read of the Macs to ask asks no Mac and still delivers the profiles of the run")
        void failedReadOfMacsToAsk_profilesStillDelivered() {
            // Arrange: the read of the Macs to ask fails, and a Mac needs a profile.
            DeviceLoginProfileTargetProjection macInNeed = aMac();
            when(deviceLoginProfileQueryService.listMacsToAskForTheirApps(BATCH_SIZE))
                    .thenThrow(new IllegalStateException(FAILURE_MESSAGE));
            when(deviceLoginProfileQueryService.listMacsMissingLoginProfile(BATCH_SIZE)).thenReturn(List.of(macInNeed));

            // Act: the rollout runs.
            scheduler.deliverLoginProfiles();

            // Assert: no Mac is asked for its apps, and the Mac in need is delivered to.
            verifyNoInteractions(deviceInventoryService);
            verify(deviceLoginProfileDeliveryService).deliverLoginProfile(macInNeed.getOrganizationId(),
                    macInNeed.getDeviceId());
        }
    }
}
