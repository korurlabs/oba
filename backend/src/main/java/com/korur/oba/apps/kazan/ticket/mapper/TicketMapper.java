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
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.response.AllTicketListResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.HomeSummaryResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketAssigneeResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketBacklogResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketBoardResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDetailResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDrillResponse;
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
 * tickets of a drill, and whether agents ever ran on it. The mapper reads each of these itself, the
 * compliance and vulnerability summaries once per answer for the ticket and every sub-ticket it nests, so
 * a list costs no query per row and a guest sees no compliance data. Assignees, reviewers and the creator
 * keep their shared embedded mapper, which the chat and daily update responses use as well.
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
            Map.of(), Map.of());

    private final LabelMapper labelMapper;
    private final TicketEmbeddedMapper ticketEmbeddedMapper;
    private final ProjectMapper projectMapper;
    private final BoardMapper boardMapper;
    // Rewrites the blob URLs embedded in a rich-text description into signed URLs.
    private final BlobUrlRewriterMapper blobUrlRewriterMapper;
    // Reads the control and vulnerability summaries a ticket response shows, once per answer.
    private final TicketComplianceLinkReader ticketComplianceLinkReader;
    // Reads the ticket before and after a drill ticket in its series.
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
     * Maps a ticket to its detail response for one reader.
     *
     * Bigger picture:
     * The description is rich-text HTML whose embedded blob URLs are signed before they leave the backend. The
     * control and the vulnerability of the ticket and of its sub-tickets are read once for the reader; one
     * deleted since, or one the reader may not see, is null. An INCIDENT ticket names its live playbook and a
     * DRILL ticket its drill details; a playbook, runbook or neighbouring ticket deleted since is named by its id
     * alone, so the detail still opens. Whether agents ever ran on the ticket links it to its runs in Kaya, also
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
                .assignees(buildAssignees(ticket.getAssignees()))
                .reviewers(buildReviewers(ticket.getReviewers()))
                .project(projectMapper.toListResponse(ticket.getProject()))
                .milestone(buildMilestone(ticket.getMilestone()))
                .control(findControl(ticket.getControlId(), complianceLinks))
                .vulnerability(findVulnerability(ticket.getVulnerabilityId(), complianceLinks))
                .board(buildBoard(ticket.getBoard()))
                .parentTicketId(findParentTicketId(ticket))
                .subTickets(buildListRows(ticket.getSubTickets(), complianceLinks))
                .labels(buildLabels(ticket.getTicketLabels()))
                .sprint(buildSprint(ticket.getSprint()))
                .backlog(buildBacklog(ticket.getBacklog()))
                .drill(drill)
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

    /**
     * The incident details of a ticket; empty details, not attached to the ticket, for one without them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private TicketIncident findIncident(Ticket ticket) {
        if (ticket.getIncident() == null) {
            return TicketIncident.builder().build();
        }
        return ticket.getIncident();
    }

    /**
     * The playbook an incident names while it is a live playbook of the organization; null when none is named
     * and for a playbook deleted since.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-21
     */
    private Playbook findLivePlaybook(UUID organizationId, UUID playbookId) {
        // A ticket that names no playbook needs no read.
        if (playbookId == null) {
            return null;
        }
        Map<UUID, Playbook> livePlaybooks = playbookQueryService.getEntitiesByIds(organizationId,
                List.of(playbookId));
        return livePlaybooks.get(playbookId);
    }

    /**
     * The key of a playbook; null when there is none or it was deleted.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-21
     */
    private String selectPlaybookKey(Playbook playbook) {
        if (playbook == null) {
            return null;
        }
        return playbook.getKey();
    }

    /**
     * The title of a playbook; null when there is none or it was deleted.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     */
    private String selectPlaybookTitle(Playbook playbook) {
        if (playbook == null) {
            return null;
        }
        return playbook.getTitle();
    }

    /**
     * The drill details of a DRILL ticket with its runbook or playbook, its previous and next drill tickets, and
     * the five experiment fields of a chaos experiment; null for any other ticket. A runbook, playbook or ticket
     * that is gone, or one the drill type never names, is null, and so are its key and title.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     */
    private TicketDrillResponse buildDrillResponse(UUID organizationId, Ticket ticket) {
        TicketDrill drill = ticket.getDrill();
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
            if (runbook != null) {
                response.runbookKey(runbook.getKey()).runbookTitle(runbook.getTitle());
            }
        }
        // A response exercise names the playbook it rehearses while that playbook is live.
        if (drill.getPlaybookId() != null) {
            Playbook playbook = playbookQueryService.getEntitiesByIds(organizationId, List.of(drill.getPlaybookId()))
                    .get(drill.getPlaybookId());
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

    /**
     * One list row per ticket, in order, each with the control and vulnerability found among the summaries read
     * for the answer. A ticket's sub-tickets are rows of the same kind, nested under it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private List<TicketListResponse> buildListRows(List<Ticket> tickets,
                                                   TicketComplianceLinksInternal complianceLinks) {
        List<TicketListResponse> rows = new ArrayList<>();
        for (Ticket ticket : tickets) {
            rows.add(TicketListResponse.builder()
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
                    .assignees(buildAssignees(ticket.getAssignees()))
                    .reviewers(buildReviewers(ticket.getReviewers()))
                    .project(projectMapper.toListResponse(ticket.getProject()))
                    .milestone(buildMilestone(ticket.getMilestone()))
                    .control(findControl(ticket.getControlId(), complianceLinks))
                    .vulnerability(findVulnerability(ticket.getVulnerabilityId(), complianceLinks))
                    .board(buildBoard(ticket.getBoard()))
                    .parentTicketId(findParentTicketId(ticket))
                    .subTickets(buildListRows(ticket.getSubTickets(), complianceLinks))
                    .labels(buildLabels(ticket.getTicketLabels()))
                    .sprint(buildSprint(ticket.getSprint()))
                    .parentTicket(buildParent(ticket.getParentTicket()))
                    .build());
        }
        return rows;
    }

    /**
     * One cross-board row per ticket, in order, with its sub-tickets as list rows without compliance links.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private List<AllTicketListResponse> buildAllTicketRows(List<Ticket> tickets) {
        List<AllTicketListResponse> rows = new ArrayList<>();
        for (Ticket ticket : tickets) {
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
                    .assignees(buildAssignees(ticket.getAssignees()))
                    .reviewers(buildReviewers(ticket.getReviewers()))
                    .project(projectMapper.toListResponse(ticket.getProject()))
                    .milestone(buildMilestone(ticket.getMilestone()))
                    .board(buildBoard(ticket.getBoard()))
                    .parentTicketId(findParentTicketId(ticket))
                    .subTickets(buildListRows(ticket.getSubTickets(), NO_COMPLIANCE_LINKS))
                    .labels(buildLabels(ticket.getTicketLabels()))
                    .sprint(buildSprint(ticket.getSprint()))
                    .backlog(buildBacklog(ticket.getBacklog()));
            if (drill != null) {
                row.drillType(drill.getType());
            }
            rows.add(row.build());
        }
        return rows;
    }

    /**
     * The assignees of a ticket, each a person or an agent, in stored order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private List<TicketAssigneeResponse> buildAssignees(List<TicketAssignee> assignees) {
        List<TicketAssigneeResponse> responses = new ArrayList<>();
        for (TicketAssignee assignee : assignees) {
            responses.add(ticketEmbeddedMapper.toAssigneeResponse(assignee));
        }
        return responses;
    }

    /**
     * The reviewers of a ticket, in stored order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private List<TicketReviewerResponse> buildReviewers(List<TicketReviewer> reviewers) {
        List<TicketReviewerResponse> responses = new ArrayList<>();
        for (TicketReviewer reviewer : reviewers) {
            responses.add(ticketEmbeddedMapper.toReviewerResponse(reviewer));
        }
        return responses;
    }

    /**
     * The labels of a ticket, in stored order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private List<LabelResponse> buildLabels(List<TicketLabel> ticketLabels) {
        List<LabelResponse> responses = new ArrayList<>();
        for (TicketLabel ticketLabel : ticketLabels) {
            responses.add(labelMapper.ticketLabelToLabelResponse(ticketLabel));
        }
        return responses;
    }

    /**
     * The milestone a ticket counts towards; null without one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private TicketMilestoneResponse buildMilestone(Milestone milestone) {
        if (milestone == null) {
            return null;
        }
        UUID boardId = null;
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
     * The board a ticket belongs to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private TicketBoardResponse buildBoard(Board board) {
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
     * The sprint a ticket is placed in; null when it is in the backlog.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private TicketSprintResponse buildSprint(Sprint sprint) {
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
     * The backlog a ticket is placed in; null when it is in a sprint.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private TicketBacklogResponse buildBacklog(Backlog backlog) {
        if (backlog == null) {
            return null;
        }
        return TicketBacklogResponse.builder()
                .id(backlog.getId())
                .build();
    }

    /**
     * The parent of a sub-ticket with the status and placement of each of its direct sub-tickets, wherever they
     * are placed; null for a top-level ticket.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private TicketParentResponse buildParent(Ticket parentTicket) {
        if (parentTicket == null) {
            return null;
        }
        List<TicketSubTicketPlacementResponse> placements = new ArrayList<>();
        for (Ticket subTicket : parentTicket.getSubTickets()) {
            placements.add(TicketSubTicketPlacementResponse.builder()
                    .id(subTicket.getId())
                    .status(subTicket.getStatus())
                    .sprint(buildSprint(subTicket.getSprint()))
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
     * The id of a sub-ticket's parent; null for a top-level ticket.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private UUID findParentTicketId(Ticket ticket) {
        if (ticket.getParentTicket() == null) {
            return null;
        }
        return ticket.getParentTicket().getId();
    }

    /**
     * The summary of the control a ticket implements among the summaries read for the answer. No link, a control
     * deleted since, or a reader who may not see compliance data gives null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private ComplianceRequirementControlResponse findControl(UUID controlId,
                                                             TicketComplianceLinksInternal complianceLinks) {
        if (controlId == null) {
            return null;
        }
        return complianceLinks.controls().get(controlId);
    }

    /**
     * The summary of the vulnerability a ticket fixes among the summaries read for the answer. No link, a
     * vulnerability deleted since, or a reader who may not see vulnerabilities gives null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private VulnerabilitySummaryResponse findVulnerability(UUID vulnerabilityId,
                                                           TicketComplianceLinksInternal complianceLinks) {
        if (vulnerabilityId == null) {
            return null;
        }
        return complianceLinks.vulnerabilities().get(vulnerabilityId);
    }
}
