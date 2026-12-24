package com.korur.oba.apps.kazan.compliance.service.impl;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDevicePostureRuleEntry;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDevicePostureSnapshot;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceDeviceFindingMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDevicePostureSnapshotRepository;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins how the open findings of a set of Macs are read: the key of every rule of every Mac is asked for in one call,
 * each open ticket goes to the Mac its key names, and every Mac asked about gets a list. Also pins how the outcomes
 * of each Mac's latest check are read: one query, a Mac never checked is absent, and tied snapshots both count.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the open device findings of Macs")
class ComplianceDeviceFindingQueryServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();

    @Mock
    private TicketQueryService ticketQueryService;

    @Mock
    private ComplianceDeviceFindingMapper deviceFindingMapper;

    @Mock
    private ComplianceDevicePostureSnapshotRepository snapshotRepository;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ComplianceDeviceFindingQueryServiceImpl service;

    // An open ticket of the given Mac and rule.
    private static Ticket anOpenTicket(String serialNumber, ComplianceDeviceRuleKey ruleKey) {
        return Ticket.builder()
                .key("OPS-" + ruleKey.ordinal())
                .incident(TicketIncident.builder()
                        .incidentKey("ulak-device:" + serialNumber + ":" + ruleKey.name()).build())
                .build();
    }

    // The finding the mapper reads back from a ticket.
    private static ComplianceDeviceFindingInternal aFinding(String ticketKey, ComplianceDeviceRuleKey ruleKey) {
        return ComplianceDeviceFindingInternal.builder()
                .ticketKey(ticketKey)
                .ruleKey(ruleKey)
                .priority(TicketPriority.P1)
                .openedAt(Instant.parse("2026-12-22T09:00:00Z"))
                .build();
    }

    @Nested
    @DisplayName("Reading the open findings by serial number")
    class GetOpenFindingsBySerialNumber {

        @Test
        @SuppressWarnings("unchecked")
        @DisplayName("The key of every rule of every Mac is asked for in one call")
        void everyRuleOfEveryMac_isAskedForInOneCall() {
            // Arrange: no open ticket.
            when(ticketQueryService.getOpenIncidentTicketsByKeys(eq(ORGANIZATION_ID), anyCollection()))
                    .thenReturn(List.of());

            // Act
            service.getOpenFindingsBySerialNumber(ORGANIZATION_ID, List.of("C02A", "C02B"));

            // Assert: two Macs times every rule, each key built from the Mac and the rule.
            ArgumentCaptor<Collection<String>> keys = ArgumentCaptor.forClass(Collection.class);
            verify(ticketQueryService).getOpenIncidentTicketsByKeys(eq(ORGANIZATION_ID), keys.capture());
            assertThat(keys.getValue()).hasSize(2 * ComplianceDeviceRuleKey.values().length)
                    .contains("ulak-device:C02A:FILEVAULT", "ulak-device:C02B:BASELINE_PROFILES");
        }

        @Test
        @DisplayName("Each open ticket goes to the Mac its key names, and a Mac without one gets an empty list")
        void openTickets_goToTheirMac() {
            // Arrange: the first Mac fails FileVault and the firewall, the second nothing.
            Ticket fileVault = anOpenTicket("C02A", ComplianceDeviceRuleKey.FILEVAULT);
            Ticket firewall = anOpenTicket("C02A", ComplianceDeviceRuleKey.FIREWALL);
            ComplianceDeviceFindingInternal fileVaultFinding = aFinding("OPS-0", ComplianceDeviceRuleKey.FILEVAULT);
            ComplianceDeviceFindingInternal firewallFinding = aFinding("OPS-2", ComplianceDeviceRuleKey.FIREWALL);
            when(ticketQueryService.getOpenIncidentTicketsByKeys(eq(ORGANIZATION_ID), anyCollection()))
                    .thenReturn(List.of(fileVault, firewall));
            when(deviceFindingMapper.toFindingInternal(fileVault)).thenReturn(fileVaultFinding);
            when(deviceFindingMapper.toFindingInternal(firewall)).thenReturn(firewallFinding);

            // Act
            Map<String, List<ComplianceDeviceFindingInternal>> findings =
                    service.getOpenFindingsBySerialNumber(ORGANIZATION_ID, List.of("C02A", "C02B"));

            // Assert: the first Mac has both findings in ticket order, the second an empty list.
            assertThat(findings).containsOnlyKeys("C02A", "C02B");
            assertThat(findings.get("C02A")).containsExactly(fileVaultFinding, firewallFinding);
            assertThat(findings.get("C02B")).isEmpty();
        }

        @Test
        @DisplayName("Without a Mac the tickets are not read")
        void noMac_readsNoTickets() {
            // Act
            Map<String, List<ComplianceDeviceFindingInternal>> findings =
                    service.getOpenFindingsBySerialNumber(ORGANIZATION_ID, List.of());

            // Assert
            assertThat(findings).isEmpty();
            verify(ticketQueryService, never()).getOpenIncidentTicketsByKeys(any(), anyCollection());
        }
    }

    @Nested
    @DisplayName("Reading the outcomes of each Mac's latest check")
    class GetLatestRuleOutcomesByDeviceId {

        @Test
        @DisplayName("Each checked Mac gets the outcomes of its latest snapshot, a Mac never checked is absent, all "
                + "read in one query of the organization")
        void latestSnapshots_giveOutcomesOfCheckedMacsOnly() {
            // Arrange: of two Macs, Kazan has checked one, which failed FileVault and passed the firewall.
            UUID checkedDeviceId = UUID.randomUUID();
            List<UUID> deviceIds = List.of(checkedDeviceId, UUID.randomUUID());
            when(snapshotRepository.findLatestByDeviceIds(ORGANIZATION_ID, deviceIds)).thenReturn(List.of(
                    aSnapshot(checkedDeviceId, ComplianceDeviceRuleOutcome.FAIL, ComplianceDeviceRuleOutcome.PASS)));

            // Act: read the latest outcomes.
            Map<UUID, List<ComplianceDeviceRuleOutcome>> outcomes =
                    service.getLatestRuleOutcomesByDeviceId(ORGANIZATION_ID, deviceIds);

            // Assert: only the checked Mac, with both outcomes in rule order.
            assertThat(outcomes).containsOnlyKeys(checkedDeviceId);
            assertThat(outcomes.get(checkedDeviceId)).containsExactly(ComplianceDeviceRuleOutcome.FAIL,
                    ComplianceDeviceRuleOutcome.PASS);
            verify(snapshotRepository).findLatestByDeviceIds(ORGANIZATION_ID, deviceIds);
        }

        @Test
        @DisplayName("Two latest snapshots of one Mac with the same check time give the outcomes of both")
        void tiedLatestSnapshots_giveOutcomesOfBoth() {
            // Arrange: two snapshots of one Mac at the same check time, one passing and one with an UNKNOWN.
            UUID deviceId = UUID.randomUUID();
            List<UUID> deviceIds = List.of(deviceId);
            when(snapshotRepository.findLatestByDeviceIds(ORGANIZATION_ID, deviceIds)).thenReturn(List.of(
                    aSnapshot(deviceId, ComplianceDeviceRuleOutcome.PASS),
                    aSnapshot(deviceId, ComplianceDeviceRuleOutcome.UNKNOWN)));

            // Act: read the latest outcomes.
            Map<UUID, List<ComplianceDeviceRuleOutcome>> outcomes =
                    service.getLatestRuleOutcomesByDeviceId(ORGANIZATION_ID, deviceIds);

            // Assert: the UNKNOWN is kept beside the PASS, so it still counts.
            assertThat(outcomes.get(deviceId)).containsExactly(ComplianceDeviceRuleOutcome.PASS,
                    ComplianceDeviceRuleOutcome.UNKNOWN);
        }
    }

    // A snapshot of the given device with one rule result per outcome, in the order given.
    private static ComplianceDevicePostureSnapshot aSnapshot(UUID deviceId, ComplianceDeviceRuleOutcome... outcomes) {
        List<ComplianceDevicePostureRuleEntry> results = new ArrayList<>();
        for (ComplianceDeviceRuleOutcome outcome : outcomes) {
            results.add(ComplianceDevicePostureRuleEntry.builder()
                    .ruleKey(ComplianceDeviceRuleKey.values()[results.size()])
                    .outcome(outcome)
                    .build());
        }
        return ComplianceDevicePostureSnapshot.builder()
                .organizationId(ORGANIZATION_ID)
                .deviceId(deviceId)
                .results(results)
                .build();
    }
}
