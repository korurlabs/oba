package com.korur.oba.apps.kazan.ticket.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.ticket.helper.TicketComplianceLinkReader;
import com.korur.oba.apps.kazan.vulnerability.dto.response.VulnerabilitySummaryResponse;

/**
 * Purpose:
 * Holds the summaries of the vulnerabilities and risks that a set of tickets links to,
 * each under its own ID.
 *
 * Bigger picture:
 * Read once per answer by {@link TicketComplianceLinkReader} and handed to the ticket
 * mapper as mapping context, so a list of tickets with all their sub-tickets costs one
 * query per linked domain instead of one per ticket. A linked ID without an entry is a
 * vulnerability or risk that was deleted since, which the ticket shows as no link.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param vulnerabilities the live vulnerability summaries per vulnerability ID
 * @param risks the live risk summaries per risk ID
 */
public record TicketComplianceLinksInternal(

        // Summaries of the live vulnerabilities the tickets fix.
        Map<UUID, VulnerabilitySummaryResponse> vulnerabilities,

        // Summaries of the live risks the tickets treat.
        Map<UUID, ComplianceRiskSummaryResponse> risks
) {
}
