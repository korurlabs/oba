package com.korur.oba.apps.kazan.ticket.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.Context;
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.dto.response.BoardListResponse;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.label.mapper.LabelMapper;
import com.korur.oba.apps.kazan.milestone.entity.Milestone;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.project.mapper.ProjectMapper;
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketComplianceLinksInternal;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketCreateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.response.AllTicketListResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.HomeSummaryResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDetailResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDrillResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketListResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketMilestoneResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketParentResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketSubTicketPlacementResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.vulnerability.dto.response.VulnerabilitySummaryResponse;
import com.korur.oba.connect.azure.service.BlobUrlRewriterMapper;
import com.korur.oba.shrine.identity.mapper.UserMapper;

/**
 * Purpose:
 * Maps ticket entities to DTOs and applies update requests to entities.
 *
 * Bigger picture:
 * Uses LabelMapper for label collection mapping, TicketEmbeddedMapper for
 * nested user relation mappings (assignees, reviewers, comments, createdBy,
 * createdBySystemActor), and BlobUrlRewriterMapper to rewrite blob URLs
 * embedded inside the rich-text description field on the detail response.
 *
 * The requests and the home summary are mapped by hand, field by field, so a full update
 * visibly writes every field it is meant to clear.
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
}, injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface TicketMapper {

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
    default Ticket toEntity(TicketCreateRequest request) {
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
    default void updateEntity(Ticket ticket, TicketUpdateRequest request) {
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
    default TicketDrill toDrill(TicketDrillRequest request) {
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
    default void updateDrill(TicketDrill drill, TicketDrillRequest request) {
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
     * Maps a ticket entity to a list response DTO. Sprint and parentTicket are mapped by
     * name, so a sub-ticket listed apart from its parent carries the parent's title and
     * the placement of the parent's sub-tickets.
     * <p>
     * The control the ticket implements comes from the summaries read once for the whole
     * answer, sub-tickets included, so a list costs no query per row. A control deleted
     * since, or one the reader may not see, maps to null. The vulnerability the ticket
     * fixes is filled the same way.
     */
    @Mapping(source = "parentTicket.id", target = "parentTicketId")
    @Mapping(source = "ticketLabels", target = "labels")
    @Mapping(source = "controlId", target = "control", qualifiedByName = "toLinkedControl")
    @Mapping(source = "vulnerabilityId", target = "vulnerability", qualifiedByName = "toLinkedVulnerability")
    TicketListResponse toListResponse(Ticket ticket, @Context TicketComplianceLinksInternal complianceLinks);

    /**
     * Maps a ticket entity to a list response DTO without its control and vulnerability,
     * for the answers that do not show them: the backlog detail and the sub-tickets of the
     * cross-board list.
     */
    @Named("toListResponseWithoutLinks")
    @Mapping(source = "parentTicket.id", target = "parentTicketId")
    @Mapping(source = "ticketLabels", target = "labels")
    @Mapping(target = "subTickets", qualifiedByName = "toListResponseWithoutLinks")
    @Mapping(target = "control", ignore = true)
    @Mapping(target = "vulnerability", ignore = true)
    TicketListResponse toListResponseWithoutLinks(Ticket ticket);

    /**
     * Maps the parent of a listed sub-ticket, with the status and placement of each of
     * its direct sub-tickets.
     */
    TicketParentResponse toParentResponse(Ticket parentTicket);

    /**
     * Maps a sub-ticket to its status and placement.
     */
    TicketSubTicketPlacementResponse toSubTicketPlacementResponse(Ticket subTicket);

    /**
     * Maps a ticket entity to an all-ticket list response DTO including sprint and backlog.
     */
    @Mapping(source = "parentTicket.id", target = "parentTicketId")
    @Mapping(source = "ticketLabels", target = "labels")
    @Mapping(source = "drill.type", target = "drillType")
    @Mapping(target = "subTickets", qualifiedByName = "toListResponseWithoutLinks")
    AllTicketListResponse toAllTicketListResponse(Ticket ticket);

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
    default HomeSummaryResponse toHomeSummaryResponse(long openIncidents, long openSprintTickets) {
        return HomeSummaryResponse.builder()
                .openIncidents(openIncidents)
                .openSprintTickets(openSprintTickets)
                .build();
    }

    /**
     * Maps a board to the entry of the home page's focus board select.
     */
    BoardListResponse toHomeBoardResponse(Board board);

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
    @Mapping(source = "ticket.version", target = "version")
    TicketDetailResponse toDetailResponse(Ticket ticket, TicketDrillResponse drill, Playbook incidentPlaybook,
                                          boolean hasAgentRuns,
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
    TicketDrillResponse toDrillResponse(TicketDrill drill, Runbook runbook, Playbook playbook,
                                        Ticket previousTicket, Ticket nextTicket);

    /**
     * Maps the ticket's milestone to its embedded response.
     * MapStruct applies it to the milestone property of every ticket response.
     */
    @Mapping(source = "board.id", target = "boardId")
    TicketMilestoneResponse toMilestoneResponse(Milestone milestone);

    /**
     * Finds the summary of the control a ticket implements among the summaries read for
     * the answer. No link, a control deleted since, or a reader who may not see compliance
     * data gives null.
     */
    @Named("toLinkedControl")
    default ComplianceRequirementControlResponse toLinkedControl(UUID controlId,
                                                                 @Context TicketComplianceLinksInternal complianceLinks) {
        // A ticket that implements no control shows none.
        if (controlId == null) {
            return null;
        }
        // A readable control has a summary; any other shows as no link.
        return complianceLinks.controls().get(controlId);
    }

    /**
     * Finds the summary of the vulnerability a ticket fixes among the summaries read for
     * the answer. No link, a vulnerability deleted since, or a reader who may not see
     * vulnerabilities gives null.
     */
    @Named("toLinkedVulnerability")
    default VulnerabilitySummaryResponse toLinkedVulnerability(UUID vulnerabilityId,
                                                               @Context TicketComplianceLinksInternal complianceLinks) {
        // A ticket that fixes no vulnerability shows none.
        if (vulnerabilityId == null) {
            return null;
        }
        // A readable vulnerability has a summary; any other shows as no link.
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
}
