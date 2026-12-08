package com.korur.oba.apps.kazan.ticket.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.BeanMapping;
import org.mapstruct.Context;
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;
import org.mapstruct.NullValuePropertyMappingStrategy;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.dto.response.BoardListResponse;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.label.mapper.LabelMapper;
import com.korur.oba.apps.kazan.milestone.entity.Milestone;
import com.korur.oba.apps.kazan.project.mapper.ProjectMapper;
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketComplianceLinksInternal;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketCreateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.response.AllTicketListResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.HomeSummaryResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDetailResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketListResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketMilestoneResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketParentResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketSubTicketPlacementResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.vulnerability.dto.response.VulnerabilitySummaryResponse;
import com.korur.oba.connect.azure.service.BlobUrlRewriterMapper;
import com.korur.oba.shrine.identity.mapper.UserMapper;

/**
 * Maps ticket entities to DTOs and applies update requests to entities.
 * <p>
 * Uses LabelMapper for label collection mapping, TicketEmbeddedMapper for
 * nested user relation mappings (assignees, reviewers, comments, createdBy,
 * createdBySystemActor), and BlobUrlRewriterMapper to rewrite blob URLs
 * embedded inside the rich-text description field on the detail response.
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
     * Maps a ticket creation request to a new entity.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "board", ignore = true)
    @Mapping(target = "displayOrder", ignore = true)
    @Mapping(target = "sprint", ignore = true)
    @Mapping(target = "backlog", ignore = true)
    @Mapping(target = "parentTicket", ignore = true)
    @Mapping(target = "subTickets", ignore = true)
    @Mapping(target = "assignees", ignore = true)
    @Mapping(target = "reviewers", ignore = true)
    @Mapping(target = "project", ignore = true)
    @Mapping(target = "milestone", ignore = true)
    @Mapping(target = "comments", ignore = true)
    @Mapping(target = "ticketLabels", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdBySystemActor", ignore = true)
    @Mapping(target = "percentage", ignore = true)
    @Mapping(target = "completedAt", ignore = true)
    @Mapping(target = "vulnerabilityId", ignore = true)
    @Mapping(target = "riskId", ignore = true)
    Ticket toEntity(TicketCreateRequest request);

    /**
     * Maps a ticket entity to a list response DTO. Sprint and parentTicket are mapped by
     * name, so a sub-ticket listed apart from its parent carries the parent's title and
     * the placement of the parent's sub-tickets.
     * <p>
     * The vulnerability the ticket fixes and the risk it treats come from the summaries
     * read once for the whole answer, sub-tickets included, so a list costs no query per
     * row. A linked vulnerability or risk deleted since has no summary and maps to null.
     */
    @Mapping(source = "parentTicket.id", target = "parentTicketId")
    @Mapping(source = "ticketLabels", target = "labels")
    @Mapping(source = "vulnerabilityId", target = "vulnerability", qualifiedByName = "toLinkedVulnerability")
    @Mapping(source = "riskId", target = "risk", qualifiedByName = "toLinkedRisk")
    TicketListResponse toListResponse(Ticket ticket, @Context TicketComplianceLinksInternal complianceLinks);

    /**
     * Maps a ticket entity to a list response DTO without its vulnerability and risk,
     * for the answers that do not show them: the backlog detail and the sub-tickets of
     * the cross-board list.
     */
    @Named("toListResponseWithoutLinks")
    @Mapping(source = "parentTicket.id", target = "parentTicketId")
    @Mapping(source = "ticketLabels", target = "labels")
    @Mapping(target = "subTickets", qualifiedByName = "toListResponseWithoutLinks")
    @Mapping(target = "vulnerability", ignore = true)
    @Mapping(target = "risk", ignore = true)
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
    @Mapping(target = "subTickets", qualifiedByName = "toListResponseWithoutLinks")
    AllTicketListResponse toAllTicketListResponse(Ticket ticket);

    /**
     * Maps the open work counts to the home page summary.
     */
    @Mapping(source = "openIncidents", target = "openIncidents")
    @Mapping(source = "openSprintTickets", target = "openSprintTickets")
    HomeSummaryResponse toHomeSummaryResponse(long openIncidents, long openSprintTickets);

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
     * The vulnerability and risk of the ticket and of its sub-tickets come from the
     * summaries read once for the answer; one deleted since maps to null.
     */
    @Mapping(source = "parentTicket.id", target = "parentTicketId")
    @Mapping(source = "ticketLabels", target = "labels")
    @Mapping(source = "description", target = "description", qualifiedByName = "rewriteHtmlBlobUrls")
    @Mapping(source = "vulnerabilityId", target = "vulnerability", qualifiedByName = "toLinkedVulnerability")
    @Mapping(source = "riskId", target = "risk", qualifiedByName = "toLinkedRisk")
    TicketDetailResponse toDetailResponse(Ticket ticket, @Context TicketComplianceLinksInternal complianceLinks);

    /**
     * Updates an existing ticket entity from an update request.
     * <p>
     * Relational fields (sprint, backlog, project, milestone) referenced by ID in the request
     * are ignored here and must be resolved manually in the service layer.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "key", ignore = true)
    @Mapping(target = "board", ignore = true)
    @Mapping(target = "displayOrder", ignore = true)
    @Mapping(target = "sprint", ignore = true)
    @Mapping(target = "backlog", ignore = true)
    @Mapping(target = "parentTicket", ignore = true)
    @Mapping(target = "subTickets", ignore = true)
    @Mapping(target = "assignees", ignore = true)
    @Mapping(target = "reviewers", ignore = true)
    @Mapping(target = "project", ignore = true)
    @Mapping(target = "milestone", ignore = true)
    @Mapping(target = "comments", ignore = true)
    @Mapping(target = "ticketLabels", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "createdBySystemActor", ignore = true)
    @Mapping(target = "completedAt", ignore = true)
    @Mapping(target = "vulnerabilityId", ignore = true)
    @Mapping(target = "riskId", ignore = true)
    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE)
    void updateEntity(@MappingTarget Ticket ticket, TicketUpdateRequest request);

    /**
     * Maps the ticket's milestone to its embedded response.
     * MapStruct applies it to the milestone property of every ticket response.
     */
    @Mapping(source = "board.id", target = "boardId")
    TicketMilestoneResponse toMilestoneResponse(Milestone milestone);

    /**
     * Finds the summary of the vulnerability a ticket fixes among the summaries read for
     * the answer. No link, or a vulnerability deleted since, gives null.
     */
    @Named("toLinkedVulnerability")
    default VulnerabilitySummaryResponse toLinkedVulnerability(UUID vulnerabilityId,
                                                               @Context TicketComplianceLinksInternal complianceLinks) {
        // A ticket that fixes no vulnerability shows none.
        if (vulnerabilityId == null) {
            return null;
        }
        // A live vulnerability has a summary; a deleted one has none and shows as no link.
        return complianceLinks.vulnerabilities().get(vulnerabilityId);
    }

    /**
     * Finds the summary of the risk a ticket treats among the summaries read for the
     * answer. No link, or a risk deleted since, gives null.
     */
    @Named("toLinkedRisk")
    default ComplianceRiskSummaryResponse toLinkedRisk(UUID riskId,
                                                       @Context TicketComplianceLinksInternal complianceLinks) {
        // A ticket that treats no risk shows none.
        if (riskId == null) {
            return null;
        }
        // A live risk has a summary; a deleted one has none and shows as no link.
        return complianceLinks.risks().get(riskId);
    }
}
