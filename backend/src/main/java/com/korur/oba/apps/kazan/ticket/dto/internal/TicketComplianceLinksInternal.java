package com.korur.oba.apps.kazan.ticket.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.ticket.helper.TicketComplianceLinkReader;
import com.korur.oba.apps.kazan.vulnerability.dto.response.VulnerabilitySummaryResponse;

/**
 * Purpose:
 * Holds the summaries of the controls that a set of tickets implements, of the
 * vulnerabilities it fixes and of the assets whose expiry it tracks, each under its own
 * ID.
 *
 * Bigger picture:
 * Read once per answer by {@link TicketComplianceLinkReader} and handed to the ticket
 * mapper as mapping context, so a list of tickets with all their sub-tickets costs one
 * control query, one vulnerability query and one asset query instead of one per ticket. A linked ID
 * without an entry is a control of another organization, or one the reader may not see
 * because compliance data is closed to guests; the ticket then shows no control. The
 * same holds for a linked vulnerability: one deleted since, of another organization, or
 * closed to the reader shows as none, and so does the asset an expiration ticket names.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-21
 * @param controls        the control summaries per control ID
 * @param vulnerabilities the vulnerability summaries per vulnerability ID
 * @param assets          the summaries of the assets the expiration tickets name, per asset ID
 */
public record TicketComplianceLinksInternal(

        // Summaries of the controls the tickets implement, empty for a reader without compliance access.
        Map<UUID, ComplianceRequirementControlResponse> controls,

        // Summaries of the vulnerabilities the tickets fix, empty for a reader who may not see vulnerabilities.
        Map<UUID, VulnerabilitySummaryResponse> vulnerabilities,

        // Summaries of the assets the expiration tickets name, empty for a reader without compliance access.
        Map<UUID, ComplianceAssetSummaryResponse> assets
) {
}
