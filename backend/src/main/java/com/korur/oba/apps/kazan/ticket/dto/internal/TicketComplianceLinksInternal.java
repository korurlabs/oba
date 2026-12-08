package com.korur.oba.apps.kazan.ticket.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.ticket.helper.TicketComplianceLinkReader;

/**
 * Purpose:
 * Holds the summaries of the controls that a set of tickets implements, each under its
 * own ID.
 *
 * Bigger picture:
 * Read once per answer by {@link TicketComplianceLinkReader} and handed to the ticket
 * mapper as mapping context, so a list of tickets with all their sub-tickets costs one
 * control query instead of one per ticket. A linked ID without an entry is a control of
 * another organization, or one the reader may not see because compliance data is closed
 * to guests; the ticket then shows no control.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 * @param controls the control summaries per control ID
 */
public record TicketComplianceLinksInternal(

        // Summaries of the controls the tickets implement, empty for a reader without compliance access.
        Map<UUID, ComplianceRequirementControlResponse> controls
) {
}
