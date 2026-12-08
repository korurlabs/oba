package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketComplianceLinksInternal;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.vulnerability.dto.response.VulnerabilitySummaryResponse;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;

/**
 * Purpose:
 * Reads the summaries of the vulnerabilities and risks that a set of tickets, and all
 * their sub-tickets, link to.
 *
 * Bigger picture:
 * A ticket response shows the vulnerability it fixes and the risk it treats, and nests
 * its sub-tickets, which show theirs. Reading them per ticket would cost a query per
 * row, so this reader collects every linked ID first and asks each domain once, through
 * its query service. Shared by the ticket read and write services, so it is a component
 * and not a private method.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Component
@RequiredArgsConstructor
public class TicketComplianceLinkReader {

    // Reads the summaries of live vulnerabilities across the domain boundary, never its repository.
    private final VulnerabilityQueryService vulnerabilityQueryService;

    // Reads the summaries of live risks across the domain boundary, never its repository.
    private final ComplianceRiskQueryService riskQueryService;

    /**
     * Purpose:
     * Reads the vulnerability and risk summaries of these tickets and of every ticket
     * nested under them, in one call per linked domain.
     *
     * Bigger picture:
     * Feeds the ticket mapper, which fills the vulnerability and risk of each response
     * from the result. A deleted or foreign vulnerability or risk has no summary, so the
     * ticket shows no link for it while its ID stays stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param tickets        the tickets of the answer
     * @return the summaries per linked ID
     */
    public TicketComplianceLinksInternal readLinks(UUID organizationId, Collection<Ticket> tickets) {
        // Gather the tickets of the answer together with every sub-ticket the answer nests under them.
        Collection<Ticket> ticketsShown = findTicketsShown(tickets);
        // Note each vulnerability the shown tickets fix, once.
        Set<UUID> vulnerabilitiesFixed = selectVulnerabilitiesFixed(ticketsShown);
        // Note each risk the shown tickets treat, once.
        Set<UUID> risksTreated = selectRisksTreated(ticketsShown);
        // Read the live vulnerabilities among them in one call.
        Map<UUID, VulnerabilitySummaryResponse> vulnerabilities = vulnerabilityQueryService.getSummariesByIds(
                organizationId, vulnerabilitiesFixed);
        // Read the live risks among them in one call.
        Map<UUID, ComplianceRiskSummaryResponse> risks = riskQueryService.getSummariesByIds(organizationId,
                risksTreated);
        return new TicketComplianceLinksInternal(vulnerabilities, risks);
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
     * Picks the IDs of the vulnerabilities these tickets fix, each once.
     *
     * @param tickets the tickets shown
     * @return the vulnerability IDs
     */
    private static Set<UUID> selectVulnerabilitiesFixed(Collection<Ticket> tickets) {
        Set<UUID> vulnerabilitiesFixed = new LinkedHashSet<>();
        // A ticket without a vulnerability adds nothing.
        for (Ticket ticket : tickets) {
            if (ticket.getVulnerabilityId() != null) {
                vulnerabilitiesFixed.add(ticket.getVulnerabilityId());
            }
        }
        return vulnerabilitiesFixed;
    }

    /**
     * Picks the IDs of the risks these tickets treat, each once.
     *
     * @param tickets the tickets shown
     * @return the risk IDs
     */
    private static Set<UUID> selectRisksTreated(Collection<Ticket> tickets) {
        Set<UUID> risksTreated = new LinkedHashSet<>();
        // A ticket without a risk adds nothing.
        for (Ticket ticket : tickets) {
            if (ticket.getRiskId() != null) {
                risksTreated.add(ticket.getRiskId());
            }
        }
        return risksTreated;
    }
}
