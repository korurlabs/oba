package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.ComplianceDevicePostureEvidenceConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDevicePostureServiceLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDevicePostureBaselineEntry;
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDevicePostureRuleEntry;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceObservationInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDevicePostureSnapshot;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;

/**
 * Purpose:
 * Puts together the snapshot of one Mac's check and the DEVICE_POSTURE evidence that cites it.
 *
 * Bigger picture:
 * The snapshot keeps per rule the outcome and the value the Mac reported, and the six baseline values, so the
 * evidence still shows what was judged after the Mac or the baseline changed. The evidence title and description
 * repeat them in words and a table, so a DEVICES control shows the check without another screen. Log lines name the
 * Mac by its device ID only, never by its serial number.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class ComplianceDevicePostureEvidenceMapper {

    // Tags every log line of this mapper with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDevicePostureEvidenceMapper.class);

    // Gives the business day of the check, the day the evidence was collected.
    private final BusinessCalendar businessCalendar;

    // Records the start and end of each snapshot and evidence item put together.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Puts together the snapshot of one Mac's check, ready to be stored.
     *
     * Bigger picture:
     * Every rule result gets the value it was judged on, and the baseline is copied value by value, so later changes
     * of the Mac or the baseline never alter what the snapshot says.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization whose Mac was checked
     * @param posture        the outcome of the check with its inputs
     * @return the snapshot, not yet stored
     */
    public ComplianceDevicePostureSnapshot toSnapshot(UUID organizationId, ComplianceDevicePostureInternal posture) {
        // Record which Mac's snapshot is put together.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ComplianceDevicePostureServiceLogConstant.SNAPSHOT_BUILDING,
                posture.deviceId());
        // Each outcome keeps the value the Mac reported for its rule.
        List<ComplianceDevicePostureRuleEntry> results = buildRuleEntries(posture.results(), posture.observation());
        // The baseline is copied value by value, so a later change of it never alters the snapshot.
        DeviceBaselineEntry baseline = posture.baseline();
        ComplianceDevicePostureSnapshot snapshot = ComplianceDevicePostureSnapshot.builder()
                .organizationId(organizationId)
                .deviceId(posture.deviceId())
                .serialNumber(posture.serialNumber())
                .checkedAt(posture.checkedAt())
                .results(results)
                .baseline(ComplianceDevicePostureBaselineEntry.builder()
                        .fileVaultRequired(baseline.fileVaultRequired())
                        .firewallEnabled(baseline.firewallEnabled())
                        .screenLockSeconds(baseline.screenLockSeconds())
                        .minimumPasswordLength(baseline.minimumPasswordLength())
                        .updateDeadlineDays(baseline.updateDeadlineDays())
                        .minimumMacosVersion(baseline.minimumMacosVersion())
                        .build())
                .build();
        // Record that the snapshot is put together.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ComplianceDevicePostureServiceLogConstant.SNAPSHOT_BUILT,
                posture.deviceId());
        return snapshot;
    }

    /**
     * Purpose:
     * Puts together the DEVICE_POSTURE evidence of a stored snapshot, without its number, key and controls.
     *
     * Bigger picture:
     * The evidence names the snapshot as its only source and was collected on the business day of the check. Kazan
     * records it itself, so no member is its collector, creator or editor. The service adds the number, the key and
     * the controls.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param snapshot the stored snapshot
     * @return the evidence, not yet stored
     */
    public ComplianceEvidence toEvidence(ComplianceDevicePostureSnapshot snapshot) {
        // Record which snapshot evidence is put together for.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ComplianceDevicePostureServiceLogConstant.EVIDENCE_BUILDING,
                snapshot.getId());
        // The description lists every rule with its outcome and observed value, then the baseline.
        String description = buildDescription(snapshot);
        ComplianceEvidence evidence = ComplianceEvidence.builder()
                .organizationId(snapshot.getOrganizationId())
                .type(ComplianceEvidenceType.DEVICE_POSTURE)
                .devicePostureSnapshotId(snapshot.getId())
                .title(TITLE_PREFIX + snapshot.getSerialNumber())
                .description(description)
                .collectedAt(businessCalendar.dayOf(snapshot.getCheckedAt()))
                .build();
        // Record that the evidence is put together.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, ComplianceDevicePostureServiceLogConstant.EVIDENCE_BUILT,
                snapshot.getId());
        return evidence;
    }

    /**
     * Purpose:
     * Builds one snapshot entry per rule result, with the value the rule read from the Mac.
     *
     * Bigger picture:
     * A value the Mac did not report stays null, which is why its rule is UNKNOWN. The installed profiles are sorted,
     * so the same profiles always read the same.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param results     one result per rule
     * @param observation what the Mac last reported
     * @return the entries, in the order of the results
     */
    private static List<ComplianceDevicePostureRuleEntry> buildRuleEntries(
            List<ComplianceDeviceRuleResultInternal> results, ComplianceDeviceObservationInternal observation) {
        List<ComplianceDevicePostureRuleEntry> entries = new ArrayList<>();
        // Every rule gets the value it was judged on.
        for (ComplianceDeviceRuleResultInternal result : results) {
            String observed = null;
            // Each rule reads its own reported value; both version rules read the macOS version.
            switch (result.ruleKey()) {
                case FILEVAULT -> observed = Objects.toString(observation.fileVaultEnabled(), null);
                case FIREWALL -> observed = Objects.toString(observation.firewallEnabled(), null);
                case OS_UPDATE, OS_MINIMUM -> observed = observation.osVersion();
                case SIP -> observed = Objects.toString(observation.systemIntegrityProtectionEnabled(), null);
                case GATEKEEPER -> observed = Objects.toString(observation.gatekeeperEnabled(), null);
                case CHECK_IN -> observed = Objects.toString(observation.lastCheckInAt(), null);
                case BASELINE_PROFILES -> {
                    // Profiles the Mac never reported stay null; reported ones are listed in a fixed order.
                    if (observation.installedProfileIdentifiers() != null) {
                        observed = String.join(PROFILE_SEPARATOR,
                                new TreeSet<>(observation.installedProfileIdentifiers()));
                    }
                }
            }
            entries.add(ComplianceDevicePostureRuleEntry.builder()
                    .ruleKey(result.ruleKey())
                    .outcome(result.outcome())
                    .observed(observed)
                    .build());
        }
        return entries;
    }

    /**
     * Purpose:
     * Builds the evidence description: the Mac and the check time, a table of the rules, and the baseline.
     *
     * Bigger picture:
     * Written in Markdown like every evidence description. A value the Mac did not report reads "not reported", and
     * a reported value is made safe for its table cell by {@link #toTableCell}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param snapshot the stored snapshot
     * @return the description
     */
    private static String buildDescription(ComplianceDevicePostureSnapshot snapshot) {
        StringBuilder description = new StringBuilder()
                .append(TITLE_PREFIX).append(snapshot.getSerialNumber())
                .append(CHECKED_AT).append(snapshot.getCheckedAt()).append(SENTENCE_END)
                .append(TABLE_HEADER);
        // One table row per rule, in the order of the snapshot.
        for (ComplianceDevicePostureRuleEntry entry : snapshot.getResults()) {
            String observed = NOT_REPORTED;
            // A reported value is shown as it was reported, made safe for its table cell.
            if (entry.observed() != null) {
                observed = toTableCell(entry.observed());
            }
            description.append(ROW_START).append(entry.ruleKey().name())
                    .append(CELL_SEPARATOR).append(entry.outcome().name())
                    .append(CELL_SEPARATOR).append(observed)
                    .append(ROW_END);
        }
        ComplianceDevicePostureBaselineEntry baseline = snapshot.getBaseline();
        return description
                .append(BASELINE_FILEVAULT).append(baseline.fileVaultRequired())
                .append(BASELINE_FIREWALL).append(baseline.firewallEnabled())
                .append(BASELINE_SCREEN_LOCK).append(baseline.screenLockSeconds())
                .append(BASELINE_PASSWORD).append(baseline.minimumPasswordLength())
                .append(BASELINE_UPDATE_DEADLINE).append(baseline.updateDeadlineDays())
                .append(BASELINE_MINIMUM_MACOS).append(baseline.minimumMacosVersion())
                .append(SENTENCE_END)
                .toString();
    }

    /**
     * Purpose:
     * Makes a value the Mac reported safe for one Markdown table cell: pipes are escaped and every line break
     * (CRLF, CR or LF) becomes a space.
     *
     * Bigger picture:
     * The Mac controls these values, so a pipe would end the cell and a line break would end the row, and either
     * would let a reported value reshape the table an auditor reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param reported the value as the Mac reported it
     * @return the value with its pipes escaped and its line breaks replaced
     */
    private static String toTableCell(String reported) {
        return reported
                .replace(PIPE, ESCAPED_PIPE)
                .replace(CARRIAGE_RETURN_LINE_FEED, LINE_BREAK_REPLACEMENT)
                .replace(CARRIAGE_RETURN, LINE_BREAK_REPLACEMENT)
                .replace(LINE_FEED, LINE_BREAK_REPLACEMENT);
    }
}
