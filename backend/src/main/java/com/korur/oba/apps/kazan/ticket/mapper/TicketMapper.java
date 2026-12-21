package com.korur.oba.apps.kazan.ticket.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backlog.entity.Backlog;
import com.korur.oba.apps.kazan.board.dto.response.BoardListResponse;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.mapper.BoardMapper;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.label.dto.response.LabelResponse;
import com.korur.oba.apps.kazan.label.mapper.LabelMapper;
import com.korur.oba.apps.kazan.milestone.entity.Milestone;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.project.mapper.ProjectMapper;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.sprint.entity.Sprint;
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketComplianceLinksInternal;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketCreateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketExpirationRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.response.AllTicketListResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.HomeSummaryResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketAssigneeResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketBacklogResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketBoardResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDetailResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDrillResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketListResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketMilestoneResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketParentResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketReviewerResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketSprintResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketSubTicketPlacementResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketLabel;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.helper.TicketComplianceLinkReader;
import com.korur.oba.apps.kazan.ticket.helper.TicketSeriesReader;
import com.korur.oba.apps.kazan.vulnerability.dto.response.VulnerabilitySummaryResponse;
import com.korur.oba.connect.azure.service.BlobUrlRewriterMapper;
import com.korur.oba.shrine.agent.service.AgentTicketRunReader;

/**
 * Purpose:
 * Maps tickets to their detail and list responses and requests to tickets, field by field.
 *
 * Bigger picture:
 * A ticket response names things the ticket only refers to by id: the control it implements and the
 * vulnerability it fixes, the playbook an incident is worked by, the runbook, playbook and neighbouring
 * tickets of a drill, the asset and neighbouring tickets of an expiration, and whether agents ever ran on it.
 * The mapper reads each of these itself, the compliance, vulnerability and asset summaries once per answer for
 * the ticket and every sub-ticket it nests, so a list costs no query per row and a guest sees no compliance
 * data. Assignees, reviewers and the creator keep their shared embedded mapper, which the chat and daily update
 * responses use as well.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class TicketMapper {

    // An answer that shows no control or vulnerability, such as the backlog detail and the cross-board list.
    private static final TicketComplianceLinksInternal NO_COMPLIANCE_LINKS = new TicketComplianceLinksInternal(
            Map.of(), Map.of(), Map.of());

    private final LabelMapper labelMapper;
    private final TicketEmbeddedMapper ticketEmbeddedMapper;
    private final ProjectMapper projectMapper;
    private final BoardMapper boardMapper;
    // Rewrites the blob URLs embedded in a rich-text description into signed URLs.
    private final BlobUrlRewriterMapper blobUrlRewriterMapper;
    // Reads the control and vulnerability summaries a ticket response shows, once per answer.
    private final TicketComplianceLinkReader ticketComplianceLinkReader;
    // Reads the ticket before and after a drill or expiration ticket in its series.
    private final TicketSeriesReader ticketSeriesReader;
    private final PlaybookQueryService playbookQueryService;
    private final RunbookQueryService runbookQueryService;
    // Asks Kaya whether agents ever ran on a ticket, because the runs live there.
    private final AgentTicketRunReader agentTicketRunReader;

    /**
     * Purpose:
     * Maps a ticket creation request to a new ticket.
     *
     * Bigger picture:
     * The root cause analysis and lessons learned go into the incident details; the incident key is set only
     * for a ticket a monitoring source opens. The service sets the key, the placement, the links and the
     * creator, which need reads and checks of their own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param request the ticket as the member described it
     * @return the new, unsaved ticket
     */
    public Ticket toEntity(TicketCreateRequest request) {
        // The incident review as the member wrote it; the incident key stays empty.
        TicketIncident incident = TicketIncident.builder()
                .rca(request.rca())
                .lessonsLearned(request.lessonsLearned())
                .build();
        return Ticket.builder()
                .incident(incident)
                .title(request.title())
                .description(request.description())
                .weight(request.weight())
                .dueDate(request.dueDate())
                .missionRank(request.missionRank())
                .type(request.type())
                .status(request.status())
                .priority(request.priority())
                .build();
    }

    /**
     * Purpose:
     * Applies a full update to an existing ticket.
     *
     * Bigger picture:
     * Every plain field is written as sent, so a null optional field (description, weight, due date, root cause
     * analysis, lessons learned) is cleared. The percentage is required and range checked on the request. The
     * service resolves the relations named by id and applies the status, since a status change carries its own
     * rules. The version is checked against the stored one and raised by Hibernate, never copied. The incident
     * key stays as it is.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     * @param ticket  the stored ticket
     * @param request the full update the member sent
     */
    public void updateEntity(Ticket ticket, TicketUpdateRequest request) {
        // The incident details the review is written to, started for a ticket that holds none yet.
        TicketIncident incident = findOrStartIncident(ticket);
        incident.setRca(request.rca());
        incident.setLessonsLearned(request.lessonsLearned());
        ticket.setTitle(request.title());
        ticket.setDescription(request.description());
        ticket.setPercentage(request.percentage());
        ticket.setWeight(request.weight());
        ticket.setDueDate(request.dueDate());
        ticket.setMissionRank(request.missionRank());
        ticket.setType(request.type());
        ticket.setPriority(request.priority());
    }

    /**
     * Purpose:
     * Maps the drill details of a create request onto new drill details, the five experiment fields included.
     *
     * Bigger picture:
     * The previous ticket is set only when the next drill ticket of a series is opened.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param request the drill details the member sent
     * @return the new drill details
     */
    public TicketDrill toDrill(TicketDrillRequest request) {
        return TicketDrill.builder()
                .type(request.type())
                .runbookId(request.runbookId())
                .playbookId(request.playbookId())
                .hypothesis(request.hypothesis())
                .scope(request.scope())
                .allowedFaults(request.allowedFaults())
                .abortConditions(request.abortConditions())
                .rollback(request.rollback())
                .intervalMonths(request.intervalMonths())
                .build();
    }

    /**
     * Purpose:
     * Replaces the drill details of a DRILL ticket with those of an update, as a full update.
     *
     * Bigger picture:
     * A null interval makes the drill a one-off, and a null runbook or experiment field clears it, so a move
     * between drill types leaves nothing of the old type behind. The previous ticket stays.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param drill   the stored drill details
     * @param request the drill details the member sent
     */
    public void updateDrill(TicketDrill drill, TicketDrillRequest request) {
        drill.setType(request.type());
        drill.setRunbookId(request.runbookId());
        drill.setPlaybookId(request.playbookId());
        drill.setHypothesis(request.hypothesis());
        drill.setScope(request.scope());
        drill.setAllowedFaults(request.allowedFaults());
        drill.setAbortConditions(request.abortConditions());
        drill.setRollback(request.rollback());
        drill.setIntervalMonths(request.intervalMonths());
    }

    /**
     * Purpose:
     * Maps the expiration details of a create request onto new expiration details.
     *
     * Bigger picture:
     * The previous ticket is set only when a renewal opens the next expiration ticket of a series.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param request the expiration details the member sent
     * @return the new expiration details
     */
    public TicketExpiration toExpiration(TicketExpirationRequest request) {
        return TicketExpiration.builder()
                .type(request.type())
                .expiresAt(request.expiresAt())
                .firstReminderDays(request.firstReminderDays())
                .renewalMonths(request.renewalMonths())
                .assetId(request.assetId())
                .build();
    }

    /**
     * Purpose:
     * Replaces the expiration details of an EXPIRATION ticket with those of an update, as a full update.
     *
     * Bigger picture:
     * A null renewal interval makes the expiry a one-off and a null asset clears it. The previous ticket stays,
     * since it is the renewal history.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param expiration the stored expiration details
     * @param request    the expiration details the member sent
     */
    public void updateExpiration(TicketExpiration expiration, TicketExpirationRequest request) {
        expiration.setType(request.type());
        expiration.setExpiresAt(request.expiresAt());
        expiration.setFirstReminderDays(request.firstReminderDays());
        expiration.setRenewalMonths(request.renewalMonths());
        expiration.setAssetId(request.assetId());
    }

    /**
     * Purpose:
     * Maps a ticket to its detail response for one reader.
     *
     * Bigger picture:
     * The description is rich-text HTML whose embedded blob URLs are signed before they leave the backend. The
     * control and the vulnerability of the ticket and of its sub-tickets are read once for the reader; one
     * deleted since, or one the reader may not see, is null. An INCIDENT ticket names its live playbook and a
     * DRILL ticket its drill details; a playbook, runbook or neighbouring ticket deleted since is named by its id
     * alone, so the detail still opens. An EXPIRATION ticket names its asset only for a reader who may see the
     * asset inventory. Whether agents ever ran on the ticket links it to its runs in Kaya, also
     * after its agents were unassigned.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param ticket   the ticket, read in the reader's organization
     * @param readerId the user the answer is for, which decides whether compliance data is shown
     * @return the ticket's detail response
     */
    public TicketDetailResponse toDetailResponse(Ticket ticket, UUID readerId) {
        UUID organizationId = ticket.getBoard().getOrganizationId();
        // The controls and vulnerabilities of the ticket and its sub-tickets, as far as the reader may see them.
        TicketComplianceLinksInternal complianceLinks = ticketComplianceLinkReader.readLinks(organizationId,
                readerId, List.of(ticket));
        // The incident review of the ticket; empty for a ticket without incident details.
        TicketIncident incident = findIncident(ticket);
        // The playbook an INCIDENT ticket is worked by, while that playbook is live.
        Playbook incidentPlaybook = findLivePlaybook(organizationId, incident.getPlaybookId());
        // A DRILL ticket names its runbook or playbook and its previous and next drill tickets.
        TicketDrillResponse drill = buildDrillResponse(organizationId, ticket);
        // An EXPIRATION ticket names its asset, as far as the reader may see it, and its previous and next tickets.
        TicketExpirationResponse expiration = buildExpirationResponse(ticket, complianceLinks);
        // A ticket on which agents ran links to its runs in Kaya.
        boolean hasAgentRuns = agentTicketRunReader.hasRuns(ticket.getId());
        return TicketDetailResponse.builder()
                .id(ticket.getId())
                .createdAt(ticket.getCreatedAt())
                .updatedAt(ticket.getUpdatedAt())
                .title(ticket.getTitle())
                .description(blobUrlRewriterMapper.rewriteHtmlBlobUrls(ticket.getDescription()))
                .key(ticket.getKey())
                .displayOrder(ticket.getDisplayOrder())
                .type(ticket.getType())
                .status(ticket.getStatus())
                .priority(ticket.getPriority())
                .missionRank(ticket.getMissionRank())
                .percentage(ticket.getPercentage())
                .weight(ticket.getWeight())
                .dueDate(ticket.getDueDate())
                .rca(incident.getRca())
                .lessonsLearned(incident.getLessonsLearned())
                .playbookId(incident.getPlaybookId())
                .playbookKey(selectPlaybookKey(incidentPlaybook))
                .playbookTitle(selectPlaybookTitle(incidentPlaybook))
                .createdBy(ticketEmbeddedMapper.toCreatedByResponse(ticket.getCreatedBy()))
                .createdBySystemActor(ticketEmbeddedMapper.toCreatedBySystemActorResponse(
                        ticket.getCreatedBySystemActor()))
                .assignees(buildAssignees(ticket))
                .reviewers(buildReviewers(ticket))
                .project(projectMapper.toListResponse(ticket.getProject()))
                .milestone(toMilestoneResponse(ticket.getMilestone()))
                .control(toLinkedControl(ticket.getControlId(), complianceLinks))
                .vulnerability(toLinkedVulnerability(ticket.getVulnerabilityId(), complianceLinks))
                .board(toBoardResponse(ticket.getBoard()))
                .parentTicketId(findParentTicketId(ticket))
                .subTickets(buildListRows(ticket.getSubTickets(), complianceLinks))
                .labels(buildLabels(ticket))
                .sprint(toSprintResponse(ticket.getSprint()))
                .backlog(toBacklogResponse(ticket.getBacklog()))
                .drill(drill)
                .expiration(expiration)
                .hasAgentRuns(hasAgentRuns)
                .version(ticket.getVersion())
                .build();
    }

    /**
     * Purpose:
     * Maps the tickets of a board list to their list responses, in list order.
     *
     * Bigger picture:
     * The controls and vulnerabilities are read once for the whole list, sub-tickets included, so a list costs
     * no query per row. A sub-ticket listed apart from its parent carries the parent's title and the placement of
     * the parent's sub-tickets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the request
     * @param readerId       the user the answer is for, which decides whether compliance data is shown
     * @param tickets        the tickets of the list
     * @return one list response per ticket
     */
    public List<TicketListResponse> toListResponses(UUID organizationId, UUID readerId, List<Ticket> tickets) {
        // The controls and vulnerabilities of the whole list, as far as the reader may see them.
        TicketComplianceLinksInternal complianceLinks = ticketComplianceLinkReader.readLinks(organizationId,
                readerId, tickets);
        // One row per ticket, each with its own control and vulnerability.
        return buildListRows(tickets, complianceLinks);
    }

    /**
     * Purpose:
     * Maps tickets to list responses without their control and vulnerability.
     *
     * Bigger picture:
     * The backlog detail does not show compliance links, so it reads none and every control and vulnerability is
     * null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param tickets the tickets to show
     * @return one list response per ticket
     */
    public List<TicketListResponse> toListResponsesWithoutLinks(List<Ticket> tickets) {
        // One row per ticket, with no control or vulnerability.
        return buildListRows(tickets, NO_COMPLIANCE_LINKS);
    }

    /**
     * Purpose:
     * Maps tickets to the rows of the cross-board ticket list.
     *
     * Bigger picture:
     * The cross-board list shows each ticket's sprint or backlog and the drill type of a DRILL ticket, and its
     * sub-tickets without their control and vulnerability.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param tickets the tickets of the list
     * @return one row per ticket, in list order
     */
    public List<AllTicketListResponse> toAllTicketListResponses(List<Ticket> tickets) {
        // One row per ticket, in list order.
        return buildAllTicketRows(tickets);
    }

    /**
     * Purpose:
     * Maps the open work counts to the home page summary.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param openIncidents     the open INCIDENT tickets
     * @param openSprintTickets the open tickets of the active sprints
     * @return the home page summary
     */
    public HomeSummaryResponse toHomeSummaryResponse(long openIncidents, long openSprintTickets) {
        return HomeSummaryResponse.builder()
                .openIncidents(openIncidents)
                .openSprintTickets(openSprintTickets)
                .build();
    }

    /**
     * Purpose:
     * Maps a board to the entry of the home page's focus board select.
     *
     * Bigger picture:
     * The board looks the same as in the board list, so the board's own mapper builds it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param board the board
     * @return the board as a list entry
     */
    public BoardListResponse toHomeBoardResponse(Board board) {
        return boardMapper.toListResponse(board);
    }

    /**
     * Purpose:
     * Maps the ticket's milestone to its embedded response.
     *
     * Bigger picture:
     * The list rows and the detail show it. A ticket that counts towards no milestone shows none, and a milestone
     * of no board names no board.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-21
     * @param milestone the milestone the ticket counts towards, or null
     * @return the milestone as the ticket shows it, or null
     */
    public TicketMilestoneResponse toMilestoneResponse(Milestone milestone) {
        // A ticket that counts towards no milestone shows none.
        if (milestone == null) {
            return null;
        }
        UUID boardId = null;
        // The milestone names its board only when it belongs to one.
        if (milestone.getBoard() != null) {
            boardId = milestone.getBoard().getId();
        }
        return TicketMilestoneResponse.builder()
                .id(milestone.getId())
                .name(milestone.getName())
                .status(milestone.getStatus())
                .targetDate(milestone.getTargetDate())
                .boardId(boardId)
                .build();
    }

    /**
     * Purpose:
     * Maps the board a ticket is on to the short board a ticket response shows.
     *
     * Bigger picture:
     * The list rows show it so a reader sees which board a ticket belongs to. A ticket read without its board
     * shows none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param board the ticket's board, or null
     * @return the board as the ticket shows it, or null
     */
    public TicketBoardResponse toBoardResponse(Board board) {
        // A ticket read without its board shows none.
        if (board == null) {
            return null;
        }
        return TicketBoardResponse.builder()
                .id(board.getId())
                .name(board.getName())
                .prefix(board.getPrefix())
                .slug(board.getSlug())
                .icon(board.getIcon())
                .color(board.getColor())
                .build();
    }

    /**
     * Purpose:
     * Maps the sprint a ticket is planned in to the short sprint a ticket response shows.
     *
     * Bigger picture:
     * The list rows and the placement of a parent's sub-tickets show it. A ticket in the backlog has none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param sprint the ticket's sprint, or null
     * @return the sprint as the ticket shows it, or null
     */
    public TicketSprintResponse toSprintResponse(Sprint sprint) {
        // A ticket in the backlog has no sprint.
        if (sprint == null) {
            return null;
        }
        return TicketSprintResponse.builder()
                .id(sprint.getId())
                .name(sprint.getName())
                .status(sprint.getStatus())
                .build();
    }

    /**
     * Purpose:
     * Maps the backlog a ticket waits in to the backlog a ticket response shows.
     *
     * Bigger picture:
     * The cross-board list shows it next to the sprint, so a reader sees whether a ticket is planned. A ticket in a
     * sprint has none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param backlog the ticket's backlog, or null
     * @return the backlog as the ticket shows it, or null
     */
    public TicketBacklogResponse toBacklogResponse(Backlog backlog) {
        // A ticket in a sprint has no backlog.
        if (backlog == null) {
            return null;
        }
        return TicketBacklogResponse.builder()
                .id(backlog.getId())
                .build();
    }

    /**
     * Purpose:
     * Maps the parent of a sub-ticket to the parent a list row shows, with the status and sprint of each of its
     * sub-tickets.
     *
     * Bigger picture:
     * A sub-ticket listed apart from its parent shows how far the parent is. A top-level ticket has no parent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param parentTicket the ticket's parent, or null
     * @return the parent as the row shows it, or null
     */
    public TicketParentResponse toParentResponse(Ticket parentTicket) {
        // A top-level ticket has no parent to show.
        if (parentTicket == null) {
            return null;
        }
        List<TicketSubTicketPlacementResponse> placements = new ArrayList<>();
        // Each sibling shows its status and sprint, so a reader sees how far the parent is.
        for (Ticket subTicket : parentTicket.getSubTickets()) {
            placements.add(TicketSubTicketPlacementResponse.builder()
                    .id(subTicket.getId())
                    .status(subTicket.getStatus())
                    .sprint(toSprintResponse(subTicket.getSprint()))
                    .build());
        }
        return TicketParentResponse.builder()
                .id(parentTicket.getId())
                .key(parentTicket.getKey())
                .title(parentTicket.getTitle())
                .status(parentTicket.getStatus())
                .type(parentTicket.getType())
                .subTickets(placements)
                .build();
    }

    /**
     * Purpose:
     * Finds the summary of the control a ticket implements among the summaries read for the answer.
     *
     * Bigger picture:
     * The list rows and the detail fill their control through it. No link, a control deleted since, or a
     * reader who may not see compliance data gives null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-21
     * @param controlId       the control the ticket implements, or null
     * @param complianceLinks the summaries read for the answer
     * @return the control summary, or null
     */
    public ComplianceRequirementControlResponse toLinkedControl(UUID controlId,
                                                                TicketComplianceLinksInternal complianceLinks) {
        // A ticket that implements no control shows no control.
        if (controlId == null) {
            return null;
        }
        return complianceLinks.controls().get(controlId);
    }

    /**
     * Purpose:
     * Finds the summary of the vulnerability a ticket fixes among the summaries read for the answer.
     *
     * Bigger picture:
     * The list rows and the detail fill their vulnerability through it. No link, a vulnerability deleted
     * since, or a reader who may not see vulnerabilities gives null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-21
     * @param vulnerabilityId the vulnerability the ticket fixes, or null
     * @param complianceLinks the summaries read for the answer
     * @return the vulnerability summary, or null
     */
    public VulnerabilitySummaryResponse toLinkedVulnerability(UUID vulnerabilityId,
                                                              TicketComplianceLinksInternal complianceLinks) {
        // A ticket that fixes no vulnerability shows no vulnerability.
        if (vulnerabilityId == null) {
            return null;
        }
        return complianceLinks.vulnerabilities().get(vulnerabilityId);
    }

    /**
     * The incident details an update writes to; a ticket without them gets new, empty ones.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private TicketIncident findOrStartIncident(Ticket ticket) {
        if (ticket.getIncident() == null) {
            ticket.setIncident(TicketIncident.builder().build());
        }
        return ticket.getIncident();
    }

    private TicketIncident findIncident(Ticket ticket) {
        // A ticket without incident details reads as empty ones, which stay unattached to it.
        if (ticket.getIncident() == null) {
            return TicketIncident.builder().build();
        }
        return ticket.getIncident();
    }

    private Playbook findLivePlaybook(UUID organizationId, UUID playbookId) {
        // A ticket that names no playbook needs no read.
        if (playbookId == null) {
            return null;
        }
        Map<UUID, Playbook> livePlaybooks = playbookQueryService.getEntitiesByIds(organizationId,
                List.of(playbookId));
        return livePlaybooks.get(playbookId);
    }

    private String selectPlaybookKey(Playbook playbook) {
        // No live playbook means no playbook key to show.
        if (playbook == null) {
            return null;
        }
        return playbook.getKey();
    }

    private String selectPlaybookTitle(Playbook playbook) {
        // No live playbook means no playbook title to show.
        if (playbook == null) {
            return null;
        }
        return playbook.getTitle();
    }

    private TicketDrillResponse buildDrillResponse(UUID organizationId, Ticket ticket) {
        TicketDrill drill = ticket.getDrill();
        // Only a DRILL ticket has drill details.
        if (drill == null) {
            return null;
        }
        TicketDrillResponse.TicketDrillResponseBuilder response = TicketDrillResponse.builder()
                .type(drill.getType())
                .runbookId(drill.getRunbookId())
                .playbookId(drill.getPlaybookId())
                .intervalMonths(drill.getIntervalMonths())
                .previousTicketId(drill.getPreviousTicketId())
                .hypothesis(drill.getHypothesis())
                .scope(drill.getScope())
                .allowedFaults(drill.getAllowedFaults())
                .abortConditions(drill.getAbortConditions())
                .rollback(drill.getRollback());
        // A procedure test names the runbook it follows while that runbook is live; a chaos experiment names none.
        if (drill.getRunbookId() != null) {
            Runbook runbook = runbookQueryService.getEntitiesByIds(organizationId, List.of(drill.getRunbookId()))
                    .get(drill.getRunbookId());
            // A runbook deleted since shows no key or title.
            if (runbook != null) {
                response.runbookKey(runbook.getKey()).runbookTitle(runbook.getTitle());
            }
        }
        // A response exercise names the playbook it rehearses while that playbook is live.
        if (drill.getPlaybookId() != null) {
            Playbook playbook = playbookQueryService.getEntitiesByIds(organizationId, List.of(drill.getPlaybookId()))
                    .get(drill.getPlaybookId());
            // A playbook deleted since shows no key or title.
            if (playbook != null) {
                response.playbookKey(playbook.getKey()).playbookTitle(playbook.getTitle());
            }
        }
        // The ticket this drill follows, while it exists.
        Ticket previousTicket = ticketSeriesReader.findPreviousTicket(drill.getPreviousTicketId());
        if (previousTicket != null) {
            response.previousTicketKey(previousTicket.getKey());
        }
        // The drill ticket opened after this one, once it is done.
        Ticket nextTicket = ticketSeriesReader.findNextDrillTicket(ticket.getId());
        if (nextTicket != null) {
            response.nextTicketId(nextTicket.getId()).nextTicketKey(nextTicket.getKey());
        }
        return response.build();
    }

    private UUID findParentTicketId(Ticket ticket) {
        // A top-level ticket has no parent id.
        if (ticket.getParentTicket() == null) {
            return null;
        }
        return ticket.getParentTicket().getId();
    }

    private List<TicketAssigneeResponse> buildAssignees(Ticket ticket) {
        List<TicketAssigneeResponse> assignees = new ArrayList<>();
        // The detail shows who works on the ticket, in stored order.
        for (TicketAssignee assignee : ticket.getAssignees()) {
            assignees.add(ticketEmbeddedMapper.toAssigneeResponse(assignee));
        }
        return assignees;
    }

    private List<TicketReviewerResponse> buildReviewers(Ticket ticket) {
        List<TicketReviewerResponse> reviewers = new ArrayList<>();
        // The detail shows who reviews the ticket, in stored order.
        for (TicketReviewer reviewer : ticket.getReviewers()) {
            reviewers.add(ticketEmbeddedMapper.toReviewerResponse(reviewer));
        }
        return reviewers;
    }

    private List<LabelResponse> buildLabels(Ticket ticket) {
        List<LabelResponse> labels = new ArrayList<>();
        // The detail shows the labels on the ticket, in stored order.
        for (TicketLabel ticketLabel : ticket.getTicketLabels()) {
            labels.add(labelMapper.ticketLabelToLabelResponse(ticketLabel));
        }
        return labels;
    }

    // Every part of a row comes from a mapper method. The sub-tickets are the one exception: they are rows of
    // this same kind, nested to any depth, so the row builder calls itself for them with the same summaries.
    private List<TicketListResponse> buildListRows(List<Ticket> tickets,
                                                   TicketComplianceLinksInternal complianceLinks) {
        List<TicketListResponse> rows = new ArrayList<>();
        // Each ticket becomes one row, with its sub-tickets nested as rows of the same kind.
        for (Ticket ticket : tickets) {
            UUID parentTicketId = null;
            // A sub-ticket names its parent; a top-level ticket has none.
            if (ticket.getParentTicket() != null) {
                parentTicketId = ticket.getParentTicket().getId();
            }
            List<TicketAssigneeResponse> assignees = new ArrayList<>();
            // The row shows who works on the ticket, in stored order.
            for (TicketAssignee assignee : ticket.getAssignees()) {
                assignees.add(ticketEmbeddedMapper.toAssigneeResponse(assignee));
            }
            List<TicketReviewerResponse> reviewers = new ArrayList<>();
            // The row shows who reviews the ticket, in stored order.
            for (TicketReviewer reviewer : ticket.getReviewers()) {
                reviewers.add(ticketEmbeddedMapper.toReviewerResponse(reviewer));
            }
            List<LabelResponse> labels = new ArrayList<>();
            // The row shows the labels on the ticket, in stored order.
            for (TicketLabel ticketLabel : ticket.getTicketLabels()) {
                labels.add(labelMapper.ticketLabelToLabelResponse(ticketLabel));
            }
            TicketListResponse.TicketListResponseBuilder row = TicketListResponse.builder()
                    .id(ticket.getId())
                    .createdAt(ticket.getCreatedAt())
                    .title(ticket.getTitle())
                    .key(ticket.getKey())
                    .displayOrder(ticket.getDisplayOrder())
                    .type(ticket.getType())
                    .status(ticket.getStatus())
                    .priority(ticket.getPriority())
                    .missionRank(ticket.getMissionRank())
                    .percentage(ticket.getPercentage())
                    .weight(ticket.getWeight())
                    .dueDate(ticket.getDueDate())
                    .createdBy(ticketEmbeddedMapper.toCreatedByResponse(ticket.getCreatedBy()))
                    .createdBySystemActor(ticketEmbeddedMapper.toCreatedBySystemActorResponse(
                            ticket.getCreatedBySystemActor()))
                    .assignees(assignees)
                    .reviewers(reviewers)
                    .project(projectMapper.toListResponse(ticket.getProject()))
                    .milestone(toMilestoneResponse(ticket.getMilestone()))
                    .control(toLinkedControl(ticket.getControlId(), complianceLinks))
                    .vulnerability(toLinkedVulnerability(ticket.getVulnerabilityId(), complianceLinks))
                    .board(toBoardResponse(ticket.getBoard()))
                    .parentTicketId(parentTicketId)
                    .subTickets(buildListRows(ticket.getSubTickets(), complianceLinks))
                    .labels(labels)
                    .sprint(toSprintResponse(ticket.getSprint()))
                    .parentTicket(toParentResponse(ticket.getParentTicket()));
            // An EXPIRATION ticket shows what expires and when; any other ticket has neither.
            TicketExpiration expiration = ticket.getExpiration();
            if (expiration != null) {
                row.expirationType(expiration.getType()).expiresAt(expiration.getExpiresAt());
            }
            rows.add(row.build());
        }
        return rows;
    }

    private List<AllTicketListResponse> buildAllTicketRows(List<Ticket> tickets) {
        List<AllTicketListResponse> rows = new ArrayList<>();
        // Each ticket becomes one cross-board row; its sub-tickets carry no compliance links there.
        for (Ticket ticket : tickets) {
            UUID parentTicketId = null;
            // A sub-ticket names its parent; a top-level ticket has none.
            if (ticket.getParentTicket() != null) {
                parentTicketId = ticket.getParentTicket().getId();
            }
            List<TicketAssigneeResponse> assignees = new ArrayList<>();
            // The row shows who works on the ticket, in stored order.
            for (TicketAssignee assignee : ticket.getAssignees()) {
                assignees.add(ticketEmbeddedMapper.toAssigneeResponse(assignee));
            }
            List<TicketReviewerResponse> reviewers = new ArrayList<>();
            // The row shows who reviews the ticket, in stored order.
            for (TicketReviewer reviewer : ticket.getReviewers()) {
                reviewers.add(ticketEmbeddedMapper.toReviewerResponse(reviewer));
            }
            List<LabelResponse> labels = new ArrayList<>();
            // The row shows the labels on the ticket, in stored order.
            for (TicketLabel ticketLabel : ticket.getTicketLabels()) {
                labels.add(labelMapper.ticketLabelToLabelResponse(ticketLabel));
            }
            // The drill register shows the drill type of a DRILL ticket; any other ticket has none.
            TicketDrill drill = ticket.getDrill();
            AllTicketListResponse.AllTicketListResponseBuilder row = AllTicketListResponse.builder()
                    .id(ticket.getId())
                    .createdAt(ticket.getCreatedAt())
                    .title(ticket.getTitle())
                    .key(ticket.getKey())
                    .displayOrder(ticket.getDisplayOrder())
                    .type(ticket.getType())
                    .status(ticket.getStatus())
                    .priority(ticket.getPriority())
                    .missionRank(ticket.getMissionRank())
                    .percentage(ticket.getPercentage())
                    .weight(ticket.getWeight())
                    .dueDate(ticket.getDueDate())
                    .createdBy(ticketEmbeddedMapper.toCreatedByResponse(ticket.getCreatedBy()))
                    .createdBySystemActor(ticketEmbeddedMapper.toCreatedBySystemActorResponse(
                            ticket.getCreatedBySystemActor()))
                    .assignees(assignees)
                    .reviewers(reviewers)
                    .project(projectMapper.toListResponse(ticket.getProject()))
                    .milestone(toMilestoneResponse(ticket.getMilestone()))
                    .board(toBoardResponse(ticket.getBoard()))
                    .parentTicketId(parentTicketId)
                    .subTickets(toListResponsesWithoutLinks(ticket.getSubTickets()))
                    .labels(labels)
                    .sprint(toSprintResponse(ticket.getSprint()))
                    .backlog(toBacklogResponse(ticket.getBacklog()));
            // Only a DRILL ticket has a drill type to show.
            if (drill != null) {
                row.drillType(drill.getType());
            }
            // The expirations register shows what expires and when; any other ticket has neither.
            TicketExpiration expiration = ticket.getExpiration();
            if (expiration != null) {
                row.expirationType(expiration.getType()).expiresAt(expiration.getExpiresAt());
            }
            rows.add(row.build());
        }
        return rows;
    }

    /**
     * The expiration details of an EXPIRATION ticket with its asset and its previous and next tickets named; null
     * for any other ticket. No asset, a deleted one, or a reader who may not see the asset inventory leaves the
     * asset key and name null; a neighbouring ticket deleted since is named by its id alone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private TicketExpirationResponse buildExpirationResponse(Ticket ticket,
                                                             TicketComplianceLinksInternal complianceLinks) {
        TicketExpiration expiration = ticket.getExpiration();
        if (expiration == null) {
            return null;
        }
        TicketExpirationResponse.TicketExpirationResponseBuilder response = TicketExpirationResponse.builder()
                .type(expiration.getType())
                .expiresAt(expiration.getExpiresAt())
                .firstReminderDays(expiration.getFirstReminderDays())
                .renewalMonths(expiration.getRenewalMonths())
                .assetId(expiration.getAssetId())
                .previousTicketId(expiration.getPreviousTicketId());
        // The asset's key and name come from its summary when the reader may see it.
        ComplianceAssetSummaryResponse asset = findExpiringAsset(expiration.getAssetId(), complianceLinks);
        if (asset != null) {
            response.assetKey(asset.key()).assetName(asset.name());
        }
        // The expiration ticket whose renewal opened this one, while it exists.
        Ticket previousTicket = ticketSeriesReader.findPreviousTicket(expiration.getPreviousTicketId());
        if (previousTicket != null) {
            response.previousTicketKey(previousTicket.getKey());
        }
        // The expiration ticket this one's renewal opened, once it is done.
        Ticket nextTicket = ticketSeriesReader.findNextExpirationTicket(ticket.getId());
        if (nextTicket != null) {
            response.nextTicketId(nextTicket.getId()).nextTicketKey(nextTicket.getKey());
        }
        return response.build();
    }

    /**
     * The summary of the asset an expiration ticket names among the summaries read for the answer. No asset, a
     * deleted one, or a reader who may not see the asset inventory gives null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private ComplianceAssetSummaryResponse findExpiringAsset(UUID assetId,
                                                             TicketComplianceLinksInternal complianceLinks) {
        if (assetId == null) {
            return null;
        }
        return complianceLinks.assets().get(assetId);
    }
}
