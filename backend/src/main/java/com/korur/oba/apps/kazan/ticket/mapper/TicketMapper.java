package com.korur.oba.apps.kazan.ticket.mapper;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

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
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.project.mapper.ProjectMapper;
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
import com.korur.oba.apps.kazan.vulnerability.dto.response.VulnerabilitySummaryResponse;
import com.korur.oba.connect.azure.service.BlobUrlRewriterMapper;
import com.korur.oba.shrine.identity.mapper.UserMapper;

/**
 * Purpose:
 * Maps ticket entities to DTOs and applies update requests to entities.
 *
 * Bigger picture:
 * Uses {@link LabelMapper} for label collection mapping, {@link TicketEmbeddedMapper} for
 * nested user relation mappings (assignees, reviewers, comments, createdBy,
 * createdBySystemActor), and {@link BlobUrlRewriterMapper} to rewrite blob URLs
 * embedded inside the rich-text description field on the detail response.
 *
 * The requests, the home summary and the list rows are mapped by hand, field by field, so a full
 * update visibly writes every field it is meant to clear and a list reads its compliance links once.
 * MapStruct still generates the detail, which shares the list rows for its sub-tickets.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-21
 */
@Mapper(componentModel = "spring", uses = {
        LabelMapper.class,
        TicketEmbeddedMapper.class,
        UserMapper.class,
        ProjectMapper.class,
        BlobUrlRewriterMapper.class
})
public abstract class TicketMapper {

    // An answer that shows no control or vulnerability, such as the backlog detail and the cross-board list.
    private static final TicketComplianceLinksInternal NO_COMPLIANCE_LINKS = new TicketComplianceLinksInternal(
            Map.of(), Map.of());

    // The parts the hand-built responses are made of. MapStruct generates the subclass Spring creates, so they are
    // injected into fields rather than through a constructor.
    @Autowired
    private LabelMapper labelMapper;

    @Autowired
    private TicketEmbeddedMapper ticketEmbeddedMapper;

    @Autowired
    private ProjectMapper projectMapper;

    @Autowired
    private BoardMapper boardMapper;

    // Reads the control and vulnerability summaries a ticket response shows, once per answer.
    @Autowired
    private TicketComplianceLinkReader ticketComplianceLinkReader;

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
     * Maps a ticket entity to a detail response DTO.
     * <p>
     * Assignees, reviewers, comments, createdBy and createdBySystemActor are
     * mapped via dedicated mapping methods that resolve the nested entities.
     * The description field is rich-text HTML that may embed blob URLs;
     * BlobUrlRewriterMapper rewrites each embedded blob URL into a SAS-signed
     * URL before the response leaves the backend.
     * <p>
     * Sprint and backlog are mapped by name onto TicketSprintResponse and
     * TicketBacklogResponse, exactly as toAllTicketListResponse does, so the
     * detail response carries the ticket's placement for sub-tickets too --
     * those never appear in the cross-board list.
     * <p>
     * The drill details of a DRILL ticket come in already built, because they name the runbook and the
     * neighbouring drill tickets, which the ticket does not hold.
     * <p>
     * The control and the vulnerability of the ticket and of its sub-tickets come from the
     * summaries read once for the answer; one deleted since, or one the reader may not see,
     * maps to null.
     * <p>
     * The playbook an INCIDENT ticket is worked by comes in already read, as the live playbook
     * of the organization; one deleted since is null and named by its id alone. Its fields
     * share names with the ticket's, so the ticket's are mapped by name here.
     *
     * Whether agents ever ran on the ticket comes in already read from Kaya through
     * {@link com.korur.oba.shrine.agent.service.AgentTicketRunReader#hasRuns}, because the runs live there.
     */
    @Mapping(source = "ticket.id", target = "id")
    @Mapping(source = "ticket.key", target = "key")
    @Mapping(source = "ticket.title", target = "title")
    @Mapping(source = "ticket.createdAt", target = "createdAt")
    @Mapping(source = "ticket.updatedAt", target = "updatedAt")
    @Mapping(source = "ticket.type", target = "type")
    @Mapping(source = "ticket.parentTicket.id", target = "parentTicketId")
    @Mapping(source = "ticket.ticketLabels", target = "labels")
    @Mapping(source = "ticket.description", target = "description", qualifiedByName = "rewriteHtmlBlobUrls")
    @Mapping(source = "ticket.incident.rca", target = "rca")
    @Mapping(source = "ticket.incident.lessonsLearned", target = "lessonsLearned")
    @Mapping(source = "ticket.incident.playbookId", target = "playbookId")
    @Mapping(source = "incidentPlaybook.key", target = "playbookKey")
    @Mapping(source = "incidentPlaybook.title", target = "playbookTitle")
    @Mapping(source = "ticket.controlId", target = "control", qualifiedByName = "toLinkedControl")
    @Mapping(source = "ticket.vulnerabilityId", target = "vulnerability", qualifiedByName = "toLinkedVulnerability")
    @Mapping(source = "drill", target = "drill")
    @Mapping(source = "hasAgentRuns", target = "hasAgentRuns")
    @Mapping(source = "ticket.subTickets", target = "subTickets", qualifiedByName = "toSubTicketRows")
    @Mapping(source = "ticket.version", target = "version")
    public abstract TicketDetailResponse toDetailResponse(Ticket ticket, TicketDrillResponse drill,
                                                          Playbook incidentPlaybook, boolean hasAgentRuns,
                                                          @Context TicketComplianceLinksInternal complianceLinks);

    /**
     * Maps the drill details of a DRILL ticket with its runbook or playbook and its previous and next drill
     * tickets, and the five experiment fields of a chaos experiment. A runbook, playbook or ticket that is gone,
     * or one the drill type never names, is null, and so are its key and title.
     */
    @Mapping(source = "drill.type", target = "type")
    @Mapping(source = "drill.runbookId", target = "runbookId")
    @Mapping(source = "runbook.key", target = "runbookKey")
    @Mapping(source = "runbook.title", target = "runbookTitle")
    @Mapping(source = "drill.playbookId", target = "playbookId")
    @Mapping(source = "playbook.key", target = "playbookKey")
    @Mapping(source = "playbook.title", target = "playbookTitle")
    @Mapping(source = "drill.intervalMonths", target = "intervalMonths")
    @Mapping(source = "drill.previousTicketId", target = "previousTicketId")
    @Mapping(source = "previousTicket.key", target = "previousTicketKey")
    @Mapping(source = "nextTicket.id", target = "nextTicketId")
    @Mapping(source = "nextTicket.key", target = "nextTicketKey")
    @Mapping(source = "drill.hypothesis", target = "hypothesis")
    @Mapping(source = "drill.scope", target = "scope")
    @Mapping(source = "drill.allowedFaults", target = "allowedFaults")
    @Mapping(source = "drill.abortConditions", target = "abortConditions")
    @Mapping(source = "drill.rollback", target = "rollback")
    public abstract TicketDrillResponse toDrillResponse(TicketDrill drill, Runbook runbook, Playbook playbook,
                                                        Ticket previousTicket, Ticket nextTicket);

    /**
     * Purpose:
     * Maps the ticket's milestone to its embedded response.
     *
     * Bigger picture:
     * MapStruct applies it to the milestone property of the generated detail.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-21
     */
    public TicketMilestoneResponse toMilestoneResponse(Milestone milestone) {
        return buildMilestone(milestone);
    }

    /**
     * Purpose:
     * Finds the summary of the control a ticket implements among the summaries read for the answer.
     *
     * Bigger picture:
     * The generated detail fills its control through it. No link, a control deleted since, or a reader who may
     * not see compliance data gives null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-21
     */
    @Named("toLinkedControl")
    public ComplianceRequirementControlResponse toLinkedControl(UUID controlId,
                                                                @Context TicketComplianceLinksInternal complianceLinks) {
        return findControl(controlId, complianceLinks);
    }

    /**
     * Purpose:
     * Finds the summary of the vulnerability a ticket fixes among the summaries read for the answer.
     *
     * Bigger picture:
     * The generated detail fills its vulnerability through it. No link, a vulnerability deleted since, or a
     * reader who may not see vulnerabilities gives null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-21
     */
    @Named("toLinkedVulnerability")
    public VulnerabilitySummaryResponse toLinkedVulnerability(UUID vulnerabilityId,
                                                              @Context TicketComplianceLinksInternal complianceLinks) {
        return findVulnerability(vulnerabilityId, complianceLinks);
    }

    /**
     * Purpose:
     * Maps the sub-tickets of a detail to list rows, each with the control and vulnerability found among the
     * summaries read for the answer.
     *
     * Bigger picture:
     * The generated detail nests its sub-tickets as the same rows the board list shows, so both share one
     * hand-written row builder.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Named("toSubTicketRows")
    protected List<TicketListResponse> toSubTicketRows(List<Ticket> subTickets,
                                                       @Context TicketComplianceLinksInternal complianceLinks) {
        return buildListRows(subTickets, complianceLinks);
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
     * Purpose:
     * One list row per ticket, in order, each with the control and vulnerability found among the summaries read
     * for the answer.
     *
     * Bigger picture:
     * The board list, the backlog detail and the sub-tickets of every answer share these rows; a ticket's
     * sub-tickets are rows of the same kind, nested under it.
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
     * Purpose:
     * One cross-board row per ticket, in order, with its sub-tickets as list rows without compliance links.
     *
     * Bigger picture:
     * Backs {@link #toAllTicketListResponses}, which the cross-board list and the home page's own work use.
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
     * Purpose:
     * The assignees of a ticket, each a person or an agent, in stored order.
     *
     * Bigger picture:
     * Each assignee is built by {@link TicketEmbeddedMapper}, which every ticket response shares.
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
     * Purpose:
     * The reviewers of a ticket, in stored order.
     *
     * Bigger picture:
     * Each reviewer is built by {@link TicketEmbeddedMapper}, which every ticket response shares.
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
     * Purpose:
     * The labels of a ticket, in stored order.
     *
     * Bigger picture:
     * Each label is built by {@link LabelMapper}, the label domain's own mapper.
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
     * Purpose:
     * The milestone a ticket counts towards; null without one.
     *
     * Bigger picture:
     * Shared by the list rows and {@link #toMilestoneResponse}, so every answer shows a milestone alike.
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
     * Purpose:
     * The board a ticket belongs to.
     *
     * Bigger picture:
     * Gives each row the board's name, prefix and look, so a cross-board list can show where a ticket lives.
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
     * Purpose:
     * The sprint a ticket is placed in; null when it is in the backlog.
     *
     * Bigger picture:
     * Shared by the list rows and the placements of a parent's sub-tickets.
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
     * Purpose:
     * The backlog a ticket is placed in; null when it is in a sprint.
     *
     * Bigger picture:
     * The cross-board list shows it next to the sprint, so a reader sees where each ticket waits.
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
     * Purpose:
     * The parent of a sub-ticket with the status and placement of each of its direct sub-tickets; null for a
     * top-level ticket.
     *
     * Bigger picture:
     * A sub-ticket listed apart from its parent shows the parent's title and how far its siblings are,
     * wherever they are placed.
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
     * Purpose:
     * The id of a sub-ticket's parent; null for a top-level ticket.
     *
     * Bigger picture:
     * Lets a client nest a sub-ticket under its parent when both are in the same list.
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
     * Purpose:
     * The summary of the control a ticket implements among the summaries read for the answer.
     *
     * Bigger picture:
     * The summaries come from {@link TicketComplianceLinkReader}; no link, a control deleted since, or a reader
     * who may not see compliance data gives null.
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
     * Purpose:
     * The summary of the vulnerability a ticket fixes among the summaries read for the answer.
     *
     * Bigger picture:
     * The summaries come from {@link TicketComplianceLinkReader}; no link, a vulnerability deleted since, or a
     * reader who may not see vulnerabilities gives null.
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
