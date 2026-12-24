package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.ComplianceDeviceFindingConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDeviceFindingServiceLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.util.ComplianceDeviceFindingKeyUtil;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Puts together the incident ticket of one device rule a Mac fails, and reads such a ticket back as a finding.
 *
 * Bigger picture:
 * The ticket names the Mac by its serial number, so whoever works it finds the laptop, and says what the rule asks
 * of a Mac. Its key names the Mac and the rule, so the reporter keeps one open ticket per rule and Mac.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class ComplianceDeviceFindingMapper {

    // Tags every log line of this mapper with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDeviceFindingMapper.class);

    // Records the start and end of each ticket put together, by rule only.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Puts together the incident ticket of a Mac failing one device rule.
     *
     * Bigger picture:
     * The title stays far below the ticket limit: a serial number holds at most 64 characters and the longest rule
     * key, MACOS_VULNERABILITIES, 21, so a title has at most 112 of the 500 characters and no cut is needed. The
     * CVEs the Mac carries, listed only for the two vulnerability rules, are capped with a count of the rest. The
     * ticket keeps the list of the check that opened it: while it stays open, a later check finds it and does not
     * rewrite it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param serialNumber  the serial number of the Mac
     * @param ruleKey       the rule the Mac fails
     * @param missingCveIds the known CVEs the Mac still carries, sorted; empty for every rule but the two
     *                      vulnerability rules
     * @return the incident key, title and description
     */
    public IncidentReport toIncidentReport(String serialNumber, ComplianceDeviceRuleKey ruleKey,
                                           List<String> missingCveIds) {
        // Record which rule a ticket is put together for; the serial number stays out of the log.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                ComplianceDeviceFindingServiceLogConstant.INCIDENT_REPORT_BUILDING, ruleKey);
        // One key per Mac and rule, within the key column, so a repeated failure finds the open ticket.
        String incidentKey = ComplianceDeviceFindingKeyUtil.buildIncidentKey(serialNumber, ruleKey);
        // The title names the Mac and the rule it fails.
        String title = TITLE_PREFIX + serialNumber + TITLE_FAILS + ruleKey.name();
        // The missed CVEs, capped with a count of the rest; empty when the rule names none.
        String missingCvesSection = buildMissingCvesSection(missingCveIds);
        // The description says what the rule asks, which Mac fails it, what it misses, and what to do.
        String description = buildDescription(serialNumber, ruleKey, missingCvesSection);
        // Record that the ticket is put together.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                ComplianceDeviceFindingServiceLogConstant.INCIDENT_REPORT_BUILT, ruleKey);
        return new IncidentReport(incidentKey, title, description);
    }

    /**
     * Purpose:
     * Reads an open device finding ticket back as the finding Ulak shows on its device page.
     *
     * Bigger picture:
     * The rule comes from the incident key, which the reporter built from the Mac and the rule; the opened date is
     * when the ticket was made, so a Mac failing the same rule at every sync keeps the date of the first failure.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param ticket an open ticket carrying a device finding incident key
     * @return the finding
     */
    public ComplianceDeviceFindingInternal toFindingInternal(Ticket ticket) {
        // Record which ticket is read back; its key names no Mac.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                ComplianceDeviceFindingServiceLogConstant.FINDING_READING, ticket.getKey());
        // The incident key ends in the rule the Mac fails.
        ComplianceDeviceRuleKey ruleKey = ComplianceDeviceFindingKeyUtil.readRuleKey(
                ticket.getIncident().getIncidentKey());
        // The rest is copied from the ticket; the opened date is when the ticket was made.
        ComplianceDeviceFindingInternal finding = ComplianceDeviceFindingInternal.builder()
                .ticketKey(ticket.getKey())
                .title(ticket.getTitle())
                .ruleKey(ruleKey)
                .priority(ticket.getPriority())
                .openedAt(ticket.getCreatedAt())
                .build();
        // Record that the finding is read back.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                ComplianceDeviceFindingServiceLogConstant.FINDING_READ, ticket.getKey(), ruleKey);
        return finding;
    }

    /**
     * Purpose:
     * Builds the ticket description: what the rule asks, the Mac and the rule, what it misses, and what to do.
     *
     * Bigger picture:
     * Whoever works the ticket may not know the device rules, so the ticket states the requirement itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param serialNumber       the serial number of the Mac
     * @param ruleKey            the rule the Mac fails
     * @param missingCvesSection the section listing the missed CVEs, or empty when the rule names none
     * @return the description
     */
    private static String buildDescription(String serialNumber, ComplianceDeviceRuleKey ruleKey,
                                           String missingCvesSection) {
        // Each rule has its own requirement sentence.
        String requirement = switch (ruleKey) {
            case FILEVAULT -> REQUIREMENT_FILEVAULT;
            case FILEVAULT_KEY_ESCROW -> REQUIREMENT_FILEVAULT_KEY_ESCROW;
            case FIREWALL -> REQUIREMENT_FIREWALL;
            case OS_UPDATE -> REQUIREMENT_OS_UPDATE;
            case OS_MINIMUM -> REQUIREMENT_OS_MINIMUM;
            case SIP -> REQUIREMENT_SIP;
            case GATEKEEPER -> REQUIREMENT_GATEKEEPER;
            case CHECK_IN -> REQUIREMENT_CHECK_IN;
            case BASELINE_PROFILES -> REQUIREMENT_BASELINE_PROFILES;
            case MACOS_VULNERABILITIES -> REQUIREMENT_MACOS_VULNERABILITIES;
            case APP_VULNERABILITIES -> REQUIREMENT_APP_VULNERABILITIES;
        };
        return requirement
                + SECTION_BREAK
                + LABEL_SERIAL + serialNumber
                + LINE_BREAK
                + LABEL_RULE + ruleKey.name()
                + missingCvesSection
                + SECTION_BREAK
                + DESCRIPTION_ACTION;
    }

    /**
     * Purpose:
     * Builds the section that lists the fixed CVEs the Mac still carries.
     *
     * Bigger picture:
     * A Mac years behind may miss hundreds of CVEs, so the first ones in sorted order are listed and the rest are
     * counted; the total stays in the label, so the ticket still says how far behind the Mac is.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param missingCveIds the fixed CVEs the Mac still carries, sorted
     * @return the section starting with a section break, or empty when no CVE is missed
     */
    private String buildMissingCvesSection(List<String> missingCveIds) {
        // Record how many CVEs the section is built for; the CVEs themselves stay out of the log.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                ComplianceDeviceFindingServiceLogConstant.MISSING_CVES_SECTION_BUILDING, missingCveIds.size());
        StringBuilder section = new StringBuilder();
        // A rule that names no CVE adds no section; otherwise the label carries the total, so the ticket says how
        // many CVEs the Mac misses even past the cap.
        if (!missingCveIds.isEmpty()) {
            section.append(SECTION_BREAK).append(LABEL_MISSING_CVES).append(missingCveIds.size())
                    .append(MISSING_CVES_COUNT_END);
        }
        // How many CVEs are named: all of them, or the cap when there are more.
        int listed = Math.min(missingCveIds.size(), MISSING_CVES_LISTED_MAX);
        // List the first CVEs in sorted order, up to the cap.
        for (int position = 0; position < listed; position++) {
            // Every CVE after the first is set apart from the one before.
            if (position > 0) {
                section.append(MISSING_CVES_SEPARATOR);
            }
            section.append(missingCveIds.get(position));
        }
        // CVEs past the cap are counted, not listed.
        if (missingCveIds.size() > listed) {
            section.append(MISSING_CVES_MORE_START).append(missingCveIds.size() - listed).append(MISSING_CVES_MORE_END);
        }
        // Record that the section is built.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                ComplianceDeviceFindingServiceLogConstant.MISSING_CVES_SECTION_BUILT, missingCveIds.size());
        return section.toString();
    }
}
