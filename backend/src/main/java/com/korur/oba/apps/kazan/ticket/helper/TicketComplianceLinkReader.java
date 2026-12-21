package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketComplianceLinksInternal;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.vulnerability.dto.response.VulnerabilitySummaryResponse;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Reads the summaries of the controls that a set of tickets, and all their sub-tickets,
 * implement and of the vulnerabilities they fix, for a reader allowed to see compliance
 * data.
 *
 * Bigger picture:
 * A ticket response shows the control it implements and nests its sub-tickets, which
 * show theirs, and likewise the vulnerability it fixes. Reading them per ticket would
 * cost a query per row, so this reader collects every linked control and vulnerability
 * ID first and asks each domain once, through its query service. Compliance data and
 * vulnerabilities are open to members and above only, while guests may read tickets: a
 * guest gets no control or vulnerability summaries, so neither a control name nor a
 * weakness of the organization reaches an outside party through the board. Shared by the ticket read and write services, so
 * it is a component and not a private method.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-11
 */
@Component
@RequiredArgsConstructor
public class TicketComplianceLinkReader {

    // The lowest organization role that may read compliance data, the role of the compliance and vulnerability
    // endpoints.
    private static final OrganizationMemberRole COMPLIANCE_READER_ROLE = OrganizationMemberRole.MEMBER;

    // Reads the summaries of the organization's controls across the domain boundary, never its repository.
    private final ComplianceControlQueryService controlQueryService;

    // Reads the summaries of the organization's vulnerabilities across the domain boundary, never its repository.
    private final VulnerabilityQueryService vulnerabilityQueryService;

    // Reads the summaries of the assets expiration tickets name across the domain boundary, never its repository.
    private final ComplianceAssetQueryService assetQueryService;

    // Reads the reader's role in the organization, which decides whether compliance data is shown.
    private final OrganizationMemberQueryService organizationMemberQueryService;

    /**
     * Purpose:
     * Reads the control and vulnerability summaries of these tickets and of every ticket
     * nested under them, one call per domain, when the reader may see compliance data.
     *
     * Bigger picture:
     * Feeds the ticket mapper, which fills the control and the vulnerability of each
     * response from the result. A control or vulnerability of another organization, or a
     * deleted vulnerability, has no summary, and a reader below member gets no summaries at
     * all, so the ticket shows no link while its ID stays stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-11
     * @param organizationId the organization of the request
     * @param readerId       the user the answer is for
     * @param tickets        the tickets of the answer
     * @return the control and vulnerability summaries per linked ID
     */
    public TicketComplianceLinksInternal readLinks(UUID organizationId, UUID readerId, Collection<Ticket> tickets) {
        // Find out whether the reader's role in the organization opens compliance data.
        boolean complianceReader = isComplianceReader(organizationId, readerId);
        // Gather the tickets of the answer together with every sub-ticket the answer nests under them.
        Collection<Ticket> ticketsShown = findTicketsShown(tickets);
        // Note each control the shown tickets implement, once.
        Set<UUID> controlsImplemented = selectControlsImplemented(ticketsShown);
        // Read those controls in one call, or none for a reader who may not see them.
        Map<UUID, ComplianceRequirementControlResponse> controls = findControlSummaries(organizationId,
                controlsImplemented, complianceReader);
        // Note each vulnerability the shown tickets fix, once.
        Set<UUID> vulnerabilitiesFixed = selectVulnerabilitiesFixed(ticketsShown);
        // Read those vulnerabilities in one call, or none for a reader who may not see them.
        Map<UUID, VulnerabilitySummaryResponse> vulnerabilities = findVulnerabilitySummaries(organizationId,
                vulnerabilitiesFixed, complianceReader);
        // Note each asset the shown expiration tickets name, once.
        Set<UUID> assetsExpiring = selectAssetsExpiring(ticketsShown);
        // Read those assets in one call, or none for a reader who may not see the inventory.
        Map<UUID, ComplianceAssetSummaryResponse> assets = findAssetSummaries(organizationId, assetsExpiring,
                complianceReader);
        return new TicketComplianceLinksInternal(controls, vulnerabilities, assets);
    }

    /**
     * True when the reader is a member of the organization with at least the role that
     * reads compliance data. A user without a membership, such as a system actor, sees
     * no compliance data.
     *
     * @param organizationId the organization of the request
     * @param readerId       the user the answer is for, or null for none
     * @return whether the reader may see control summaries
     */
    private boolean isComplianceReader(UUID organizationId, UUID readerId) {
        // An answer for no user shows no compliance data.
        if (readerId == null) {
            return false;
        }
        OrganizationMember membership = organizationMemberQueryService.findMember(organizationId, readerId)
                .orElse(null);
        // Without a membership in the organization the reader sees no compliance data.
        if (membership == null) {
            return false;
        }
        return membership.getRole().isAtLeast(COMPLIANCE_READER_ROLE);
    }

    /**
     * Collects the tickets and, at every depth, their sub-tickets, each once.
     *
     * @param tickets the tickets of the answer
     * @return the tickets and all sub-tickets under them
     */
    private static Collection<Ticket> findTicketsShown(Collection<Ticket> tickets) {
        Set<Ticket> ticketsShown = new LinkedHashSet<>();
        Deque<Ticket> ticketsToVisit = new ArrayDeque<>(tickets);
        // Walk down the tree: every ticket seen for the first time adds its sub-tickets to the walk.
        while (!ticketsToVisit.isEmpty()) {
            Ticket ticket = ticketsToVisit.poll();
            if (ticketsShown.add(ticket)) {
                ticketsToVisit.addAll(ticket.getSubTickets());
            }
        }
        return ticketsShown;
    }

    /**
     * Picks the IDs of the controls these tickets implement, each once.
     *
     * @param tickets the tickets shown
     * @return the control IDs
     */
    private static Set<UUID> selectControlsImplemented(Collection<Ticket> tickets) {
        Set<UUID> controlsImplemented = new LinkedHashSet<>();
        // A ticket without a control adds nothing.
        for (Ticket ticket : tickets) {
            if (ticket.getControlId() != null) {
                controlsImplemented.add(ticket.getControlId());
            }
        }
        return controlsImplemented;
    }

    /**
     * Reads the summaries of these controls for a reader who may see compliance data,
     * and none for any other reader, without asking the compliance domain.
     *
     * @param organizationId      the organization of the request
     * @param controlsImplemented the controls the shown tickets implement
     * @param complianceReader    whether the reader may see compliance data
     * @return the control summaries per control ID; empty for a reader who may not see them
     */
    private Map<UUID, ComplianceRequirementControlResponse> findControlSummaries(UUID organizationId,
            Set<UUID> controlsImplemented, boolean complianceReader) {
        // A guest may read the ticket but not the controls, so the compliance domain is not asked.
        if (!complianceReader) {
            return new LinkedHashMap<>();
        }
        return controlQueryService.getSummariesByIds(organizationId, controlsImplemented);
    }

    /**
     * Picks the IDs of the vulnerabilities these tickets fix, each once.
     *
     * @param tickets the tickets shown
     * @return the vulnerability IDs
     */
    private static Set<UUID> selectVulnerabilitiesFixed(Collection<Ticket> tickets) {
        Set<UUID> vulnerabilitiesFixed = new LinkedHashSet<>();
        // A ticket that fixes no vulnerability adds nothing.
        for (Ticket ticket : tickets) {
            if (ticket.getVulnerabilityId() != null) {
                vulnerabilitiesFixed.add(ticket.getVulnerabilityId());
            }
        }
        return vulnerabilitiesFixed;
    }

    /**
     * Reads the summaries of these vulnerabilities for a reader who may see them, and none
     * for any other reader, without asking the vulnerability domain.
     *
     * @param organizationId       the organization of the request
     * @param vulnerabilitiesFixed the vulnerabilities the shown tickets fix
     * @param vulnerabilityReader  whether the reader may see vulnerabilities
     * @return the vulnerability summaries per vulnerability ID; empty for a reader who may not see them
     */
    private Map<UUID, VulnerabilitySummaryResponse> findVulnerabilitySummaries(UUID organizationId,
            Set<UUID> vulnerabilitiesFixed, boolean vulnerabilityReader) {
        // A guest may read the ticket but not the vulnerabilities, so the vulnerability domain is not asked.
        if (!vulnerabilityReader) {
            return new LinkedHashMap<>();
        }
        return vulnerabilityQueryService.getSummariesByIds(organizationId, vulnerabilitiesFixed);
    }

    /**
     * Picks the IDs of the assets these tickets name as the thing that expires, each once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param tickets the tickets shown
     * @return the asset IDs
     */
    private static Set<UUID> selectAssetsExpiring(Collection<Ticket> tickets) {
        Set<UUID> assetsExpiring = new LinkedHashSet<>();
        // Only an expiration ticket that names an asset adds one.
        for (Ticket ticket : tickets) {
            if (ticket.getExpiration() != null && ticket.getExpiration().getAssetId() != null) {
                assetsExpiring.add(ticket.getExpiration().getAssetId());
            }
        }
        return assetsExpiring;
    }

    /**
     * Reads the summaries of these assets for a reader who may see the asset inventory, and none for any other
     * reader, without asking the compliance domain.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId   the organization of the request
     * @param assetsExpiring   the assets the shown expiration tickets name
     * @param complianceReader whether the reader may see compliance data
     * @return the asset summaries per asset ID; empty for a reader who may not see them
     */
    private Map<UUID, ComplianceAssetSummaryResponse> findAssetSummaries(UUID organizationId,
            Set<UUID> assetsExpiring, boolean complianceReader) {
        // A guest may read the ticket but not the asset inventory, so the compliance domain is not asked.
        if (!complianceReader) {
            return new LinkedHashMap<>();
        }
        return assetQueryService.getAssetSummariesByIds(organizationId, assetsExpiring);
    }
}
