package com.korur.oba.apps.kazan.compliance.collector;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveredResource;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceAssetEntry;
import com.korur.oba.shrine.device.service.DeviceQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Unit tests for {@link UlakDeviceDiscoveryCollector}: which organizations sync their Macs and how each Mac
 * becomes a find.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Ulak Mac discovery")
class UlakDeviceDiscoveryCollectorUnitTest {

    // Reads the organization's managed Macs.
    private final DeviceQueryService deviceQueryService = mock(DeviceQueryService.class);

    // Tells which assigned users are still active people of the organization.
    private final OrganizationMemberQueryService organizationMemberQueryService =
            mock(OrganizationMemberQueryService.class);

    // The collector under test.
    private final UlakDeviceDiscoveryCollector collector = new UlakDeviceDiscoveryCollector(deviceQueryService,
            organizationMemberQueryService, mock(LoggingService.class));

    // The organization whose Macs are read.
    private final UUID organizationId = UUID.randomUUID();

    @Nested
    @DisplayName("source")
    class Source {

        @Test
        @DisplayName("The collector reads the Ulak source")
        void always_isUlak() {
            // Act and Assert: the collector names Ulak.
            assertThat(collector.source()).isEqualTo(ComplianceAssetSource.ULAK);
        }
    }

    @Nested
    @DisplayName("isAvailable")
    class IsAvailable {

        @Test
        @DisplayName("An organization that ever had a Mac syncs its Macs")
        void organizationWithDeviceHistory_isAvailable() {
            // Arrange: the device domain knows a device of the organization.
            when(deviceQueryService.hasEverHadDevices(organizationId)).thenReturn(true);

            // Act and Assert: the source is set up.
            assertThat(collector.isAvailable(organizationId)).isTrue();
        }

        @Test
        @DisplayName("An organization that never had a Mac has nothing to sync")
        void organizationWithoutDevices_isNotAvailable() {
            // Arrange: the device domain knows no device of the organization.
            when(deviceQueryService.hasEverHadDevices(organizationId)).thenReturn(false);

            // Act and Assert: the source is not set up.
            assertThat(collector.isAvailable(organizationId)).isFalse();
        }
    }

    @Nested
    @DisplayName("listAvailableOrganizationIds")
    class ListAvailableOrganizationIds {

        @Test
        @DisplayName("The daily job syncs every organization the device domain names")
        void organizationsWithDevices_areListed() {
            // Arrange: the device domain names one organization.
            when(deviceQueryService.listOrganizationIdsThatEverHadDevices()).thenReturn(List.of(organizationId));

            // Act and Assert: exactly that organization is listed.
            assertThat(collector.listAvailableOrganizationIds()).containsExactly(organizationId);
        }
    }

    @Nested
    @DisplayName("collect")
    class Collect {

        @Test
        @DisplayName("Each enrolled Mac is a find keyed by its serial, with its name, model and owner")
        void enrolledMacs_becomeFindsWithTheirOwner() {
            // Arrange: one named Mac with an owner, and one Mac that has reported neither name nor owner.
            UUID macOwner = UUID.randomUUID();
            when(deviceQueryService.listEnrolledDevices(organizationId)).thenReturn(List.of(
                    new DeviceAssetEntry("C02XK1ABJG5H", "Ayla's MacBook", "MacBook Pro", macOwner),
                    new DeviceAssetEntry("C02NEW000001", null, null, null)));
            activePeopleAre(Set.of(macOwner));

            // Act: the collector reads the organization's Macs.
            ComplianceDiscoveryResult ulakDiscovery = collector.collect(organizationId);

            // Assert: the result is of Ulak and holds both Macs in order.
            assertThat(ulakDiscovery.source()).isEqualTo(ComplianceAssetSource.ULAK);
            assertThat(ulakDiscovery.resources()).containsExactly(
                    new ComplianceDiscoveredResource(ComplianceAssetResourceType.ULAK_DEVICE, "C02XK1ABJG5H",
                            "Ayla's MacBook", null, null, null, Map.of(), "MacBook Pro", macOwner),
                    new ComplianceDiscoveredResource(ComplianceAssetResourceType.ULAK_DEVICE, "C02NEW000001",
                            "C02NEW000001", null, null, null, Map.of(), null, null));
        }

        @Test
        @DisplayName("An organization with no enrolled Mac yields an empty, complete result")
        void noEnrolledMac_yieldsNoFinds() {
            // Arrange: every Mac of the organization left management.
            when(deviceQueryService.listEnrolledDevices(organizationId)).thenReturn(List.of());

            // Act: the collector reads the organization's Macs.
            ComplianceDiscoveryResult ulakDiscovery = collector.collect(organizationId);

            // Assert: nothing is found, so the stored Macs show as missing.
            assertThat(ulakDiscovery.resources()).isEmpty();
        }

        @Test
        @DisplayName("A Mac assigned to a member who left names no owner")
        void macOfDepartedMember_hasNoOwner() {
            // Arrange: the Mac is still assigned to a user who is no active person of the organization.
            UUID departedMember = UUID.randomUUID();
            when(deviceQueryService.listEnrolledDevices(organizationId)).thenReturn(List.of(
                    new DeviceAssetEntry("C02OLD000001", "Old MacBook", "MacBook Air", departedMember)));
            activePeopleAre(Set.of(UUID.randomUUID()));

            // Act: the collector reads the organization's Macs.
            ComplianceDiscoveryResult ulakDiscovery = collector.collect(organizationId);

            // Assert: the find names no owner, so a departed member never answers for the Mac.
            assertThat(ulakDiscovery.resources()).singleElement()
                    .extracting(ComplianceDiscoveredResource::ownerId).isNull();
        }

        @Test
        @DisplayName("The active people are read once for all Macs of the organization")
        void manyMacs_readTheActivePeopleOnce() {
            // Arrange: three Macs with three different assigned users, two of them active.
            UUID firstOwner = UUID.randomUUID();
            UUID secondOwner = UUID.randomUUID();
            UUID departedMember = UUID.randomUUID();
            when(deviceQueryService.listEnrolledDevices(organizationId)).thenReturn(List.of(
                    new DeviceAssetEntry("C02AAA000001", "First", "MacBook Pro", firstOwner),
                    new DeviceAssetEntry("C02AAA000002", "Second", "MacBook Pro", secondOwner),
                    new DeviceAssetEntry("C02AAA000003", "Third", "MacBook Pro", departedMember)));
            activePeopleAre(Set.of(firstOwner, secondOwner));

            // Act: the collector reads the organization's Macs.
            ComplianceDiscoveryResult ulakDiscovery = collector.collect(organizationId);

            // Assert: one membership read for every role, and only the active owners are named.
            verify(organizationMemberQueryService, times(1)).findActiveHumanUserIdsByRoles(any(), any());
            verify(organizationMemberQueryService).findActiveHumanUserIdsByRoles(organizationId,
                    EnumSet.allOf(OrganizationMemberRole.class));
            assertThat(ulakDiscovery.resources()).extracting(ComplianceDiscoveredResource::ownerId)
                    .containsExactly(firstOwner, secondOwner, null);
        }
    }

    // Makes the given users the organization's active people.
    private void activePeopleAre(Set<UUID> activePeople) {
        when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(eq(organizationId), any()))
                .thenReturn(activePeople);
    }
}
