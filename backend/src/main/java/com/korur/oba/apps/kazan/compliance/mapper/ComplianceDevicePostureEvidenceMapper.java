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
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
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
 * @updated 2026-12-24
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
        // One table row per rule with its outcome and observed value, each value made safe for its cell.
        List<String> tableRows = buildTableRows(snapshot.getResults());
        // The description shows the Mac and the check time, the rule table, then the baseline.
        String description = buildDescription(snapshot, tableRows);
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
     * so the same profiles always read the same. The app vulnerability rule keeps the number of CVEs its apps carry,
     * since the versions it read would not fit a cell; when the rule is UNKNOWN nothing was counted, so it stays null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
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
            // Each rule reads its own reported value; the three version rules read the macOS version.
            switch (result.ruleKey()) {
                case FILEVAULT -> observed = Objects.toString(observation.fileVaultEnabled(), null);
                case FILEVAULT_KEY_ESCROW -> observed = Boolean.toString(observation.fileVaultKeyEscrowed());
                case FIREWALL -> observed = Objects.toString(observation.firewallEnabled(), null);
                case OS_UPDATE, OS_MINIMUM, MACOS_VULNERABILITIES -> observed = observation.osVersion();
                case APP_VULNERABILITIES -> {
                    // The app rule is judged on many app versions, so it keeps how many CVEs the apps carry. An
                    // UNKNOWN result counted nothing, so its value stays null rather than reading as zero CVEs.
                    if (result.outcome() != ComplianceDeviceRuleOutcome.UNKNOWN) {
                        observed = Integer.toString(result.missingCveIds().size());
                    }
                }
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
     * Builds one Markdown table row per rule entry: the rule, its outcome and the value the Mac reported.
     *
     * Bigger picture:
     * A value the Mac did not report reads "not reported". The Mac controls the reported values, so a pipe would end
     * the cell and a line break would end the row, and either would let a reported value reshape the table an auditor
     * reads: pipes are escaped and every line break (CRLF, CR or LF) becomes a space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param entries the rule entries of the snapshot
     * @return the rows, in the order of the entries
     */
    private static List<String> buildTableRows(List<ComplianceDevicePostureRuleEntry> entries) {
        List<String> rows = new ArrayList<>();
        // One table row per rule, in the order of the snapshot.
        for (ComplianceDevicePostureRuleEntry entry : entries) {
            String observed = NOT_REPORTED;
            // A reported value is shown as it was reported, made safe for its table cell.
            if (entry.observed() != null) {
                observed = entry.observed()
                        .replace(PIPE, ESCAPED_PIPE)
                        .replace(CARRIAGE_RETURN_LINE_FEED, LINE_BREAK_REPLACEMENT)
                        .replace(CARRIAGE_RETURN, LINE_BREAK_REPLACEMENT)
                        .replace(LINE_FEED, LINE_BREAK_REPLACEMENT);
            }
            rows.add(ROW_START + entry.ruleKey().name()
                    + CELL_SEPARATOR + entry.outcome().name()
                    + CELL_SEPARATOR + observed
                    + ROW_END);
        }
        return rows;
    }

    /**
     * Purpose:
     * Builds the evidence description: the Mac and the check time, the table of the rules, and the baseline.
     *
     * Bigger picture:
     * Written in Markdown like every evidence description. The rows arrive already safe for the table, so the
     * description only places them under the header.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param snapshot  the stored snapshot
     * @param tableRows one table row per rule, in the order of the snapshot
     * @return the description
     */
    private static String buildDescription(ComplianceDevicePostureSnapshot snapshot, List<String> tableRows) {
        StringBuilder description = new StringBuilder()
                .append(TITLE_PREFIX).append(snapshot.getSerialNumber())
                .append(CHECKED_AT).append(snapshot.getCheckedAt()).append(SENTENCE_END)
                .append(TABLE_HEADER);
        // The rows follow the header in the order of the snapshot.
        for (String row : tableRows) {
            description.append(row);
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
}
