package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDeviceFindingServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDevicePostureRuleEntry;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDevicePostureSnapshot;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceDeviceFindingMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDevicePostureSnapshotRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDeviceFindingQueryService;
import com.korur.oba.apps.kazan.compliance.util.ComplianceDeviceFindingKeyUtil;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Implements {@link ComplianceDeviceFindingQueryService}: the open finding tickets of a set of Macs, and the rule
 * outcomes of their latest check.
 *
 * Bigger picture:
 * The tickets are read through {@link TicketQueryService}, never the ticket repository, and each is read back as a
 * finding inside this read-only transaction, so no ticket entity leaves Kazan.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceDeviceFindingQueryServiceImpl implements ComplianceDeviceFindingQueryService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDeviceFindingQueryServiceImpl.class);

    // Reads the open tickets that carry one of the incident keys.
    private final TicketQueryService ticketQueryService;

    // Reads each open ticket back as a finding.
    private final ComplianceDeviceFindingMapper deviceFindingMapper;

    // Reads the latest posture snapshot of each Mac.
    private final ComplianceDevicePostureSnapshotRepository snapshotRepository;

    // Records what was asked and found, by counts only, so no serial number reaches the log.
    private final LoggingService loggingService;

    @Override
    public Map<String, List<ComplianceDeviceFindingInternal>> getOpenFindingsBySerialNumber(
            UUID organizationId, Collection<String> serialNumbers) {
        // Record whose Macs are asked about and how many.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, OPEN_FINDINGS_FINDING, organizationId,
                serialNumbers.size());
        // A finding ticket is known by its key, so rebuild the key of every rule of every Mac.
        Map<String, String> macOfEachIncidentKey = buildMacOfEachIncidentKey(serialNumbers);
        // Read the tickets still to be worked under any of those keys, in one query.
        List<Ticket> openTickets = findOpenTickets(organizationId, macOfEachIncidentKey.keySet());
        // Hand each Mac its findings; a Mac without an open ticket gets an empty list.
        Map<String, List<ComplianceDeviceFindingInternal>> findingsOfEachMac =
                buildFindingsOfEachMac(serialNumbers, openTickets, macOfEachIncidentKey);
        // Record how many open findings the Macs have together.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, OPEN_FINDINGS_FOUND, organizationId,
                serialNumbers.size(), openTickets.size());
        return findingsOfEachMac;
    }

    @Override
    public Map<UUID, List<ComplianceDeviceRuleOutcome>> getLatestRuleOutcomesByDeviceId(UUID organizationId,
                                                                                      Collection<UUID> deviceIds) {
        // Record how many Macs are asked about, never which.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, LATEST_OUTCOMES_FINDING, deviceIds.size());
        // Read the latest posture snapshot of every Mac of the organization, in one query.
        List<ComplianceDevicePostureSnapshot> latestSnapshots = snapshotRepository.findLatestByDeviceIds(
                organizationId, deviceIds);
        // Hand each checked Mac the outcomes of its latest check.
        Map<UUID, List<ComplianceDeviceRuleOutcome>> outcomesOfEachMac = buildOutcomesOfEachMac(latestSnapshots);
        // Record how many of the Macs Kazan has checked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, LATEST_OUTCOMES_FOUND, deviceIds.size(),
                outcomesOfEachMac.size());
        return outcomesOfEachMac;
    }

    /**
     * Purpose:
     * Builds the incident key of every rule of every Mac, each with the serial number it belongs to.
     *
     * Bigger picture:
     * The reporter opens a finding under the key of its Mac and rule, so rebuilding every key finds every open
     * finding by an exact match, and the serial number of each key tells which Mac a found ticket belongs to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param serialNumbers the serial numbers of the Macs
     * @return the serial number of each incident key
     */
    private Map<String, String> buildMacOfEachIncidentKey(Collection<String> serialNumbers) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "buildMacOfEachIncidentKey");
        Map<String, String> macOfEachIncidentKey = new HashMap<>();
        // Every Mac may fail every rule.
        for (String serialNumber : serialNumbers) {
            // Each rule has its own ticket key for the Mac.
            for (ComplianceDeviceRuleKey ruleKey : ComplianceDeviceRuleKey.values()) {
                macOfEachIncidentKey.put(ComplianceDeviceFindingKeyUtil.buildIncidentKey(serialNumber, ruleKey),
                        serialNumber);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "buildMacOfEachIncidentKey");
        return macOfEachIncidentKey;
    }

    /**
     * Purpose:
     * Reads the open tickets under the given incident keys.
     *
     * Bigger picture:
     * The tickets are read through the ticket read service in one query, and not at all when there is no key,
     * because an empty IN list would ask the database for nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the Macs
     * @param incidentKeys   the incident keys of every rule of every Mac
     * @return the open tickets, oldest first
     */
    private List<Ticket> findOpenTickets(UUID organizationId, Collection<String> incidentKeys) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "findOpenTickets");
        // Without a Mac there is no key to look for, so the database is not asked.
        if (incidentKeys.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "findOpenTickets");
            return List.of();
        }
        List<Ticket> openTickets = ticketQueryService.getOpenIncidentTicketsByKeys(organizationId, incidentKeys);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "findOpenTickets");
        return openTickets;
    }

    /**
     * Purpose:
     * Hands each Mac the open tickets under its keys, read back as findings, oldest first.
     *
     * Bigger picture:
     * Every Mac asked about gets a list, empty when it has no open finding, so it reads as compliant rather than
     * missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param serialNumbers        the serial numbers of the Macs
     * @param openTickets          the open tickets under any of the Macs' keys, oldest first
     * @param macOfEachIncidentKey the serial number of each incident key
     * @return the open findings of each Mac, an empty list for a Mac without one
     */
    private Map<String, List<ComplianceDeviceFindingInternal>> buildFindingsOfEachMac(
            Collection<String> serialNumbers, List<Ticket> openTickets, Map<String, String> macOfEachIncidentKey) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "buildFindingsOfEachMac");
        Map<String, List<ComplianceDeviceFindingInternal>> findingsOfEachMac = new LinkedHashMap<>();
        // Every Mac asked about gets a list, so a Mac without findings reads as compliant rather than missing.
        for (String serialNumber : serialNumbers) {
            findingsOfEachMac.put(serialNumber, new ArrayList<>());
        }
        // Add each open ticket to the Mac its key was built for.
        for (Ticket ticket : openTickets) {
            String serialNumber = macOfEachIncidentKey.get(ticket.getIncident().getIncidentKey());
            findingsOfEachMac.get(serialNumber).add(deviceFindingMapper.toFindingInternal(ticket));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "buildFindingsOfEachMac");
        return findingsOfEachMac;
    }

    /**
     * Purpose:
     * Hands each checked Mac the rule outcomes of its latest snapshots.
     *
     * Bigger picture:
     * Two latest snapshots of one Mac with the same check time add their outcomes together, so a FAIL or UNKNOWN in
     * either still counts and the Mac never reads better than its worst latest result.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param latestSnapshots the latest posture snapshots of the Macs
     * @return the outcomes of each checked Mac by its shrine device id
     */
    private Map<UUID, List<ComplianceDeviceRuleOutcome>> buildOutcomesOfEachMac(
            List<ComplianceDevicePostureSnapshot> latestSnapshots) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "buildOutcomesOfEachMac");
        Map<UUID, List<ComplianceDeviceRuleOutcome>> outcomesOfEachMac = new HashMap<>();
        // Every latest snapshot adds its outcomes to its Mac.
        for (ComplianceDevicePostureSnapshot snapshot : latestSnapshots) {
            List<ComplianceDeviceRuleOutcome> outcomes = outcomesOfEachMac.get(snapshot.getDeviceId());
            // The first snapshot of a Mac starts its list.
            if (outcomes == null) {
                outcomes = new ArrayList<>();
                outcomesOfEachMac.put(snapshot.getDeviceId(), outcomes);
            }
            // Each rule's outcome counts, whatever its order.
            for (ComplianceDevicePostureRuleEntry result : snapshot.getResults()) {
                outcomes.add(result.outcome());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "buildOutcomesOfEachMac");
        return outcomesOfEachMac;
    }
}
