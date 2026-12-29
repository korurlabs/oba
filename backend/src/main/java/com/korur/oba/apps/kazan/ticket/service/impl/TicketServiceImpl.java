package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.kazan.backlog.entity.Backlog;
import com.korur.oba.apps.kazan.backlog.validator.BacklogValidator;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.repository.BoardRepository;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.board.service.BoardMemberQueryService;
import com.korur.oba.apps.kazan.board.service.BoardQueryService;
import com.korur.oba.apps.kazan.board.validator.BoardValidator;
import com.korur.oba.apps.kazan.comment.repository.CommentRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.label.entity.Label;
import com.korur.oba.apps.kazan.label.validator.LabelValidator;
import com.korur.oba.apps.kazan.milestone.entity.Milestone;
import com.korur.oba.apps.kazan.milestone.validator.MilestoneValidator;
import com.korur.oba.apps.kazan.project.entity.Project;
import com.korur.oba.apps.kazan.project.validator.ProjectValidator;
import com.korur.oba.apps.kazan.sprint.entity.Sprint;
import com.korur.oba.apps.kazan.sprint.service.SprintQueryService;
import com.korur.oba.apps.kazan.sprint.service.SprintService;
import com.korur.oba.apps.kazan.sprint.validator.SprintValidator;
import com.korur.oba.apps.kazan.systemactor.entity.SystemActor;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.constant.TicketExceptionLogConstant;
import com.korur.oba.apps.kazan.ticket.constant.service.TicketServiceLogConstant;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketBulkMoveRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketCreateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketExpirationRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketMoveRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketOrderUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketStatusUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketBulkMoveResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDetailResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketLabel;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.event.IncidentOpenedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesRemovedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketsDeletedEvent;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.apps.kazan.ticket.enums.SubTicketMoveMode;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketRelocationAction;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.helper.AgentTicketStageMapper;
import com.korur.oba.apps.kazan.ticket.helper.TicketCreationHelper;
import com.korur.oba.apps.kazan.ticket.helper.TicketHelper;
import com.korur.oba.apps.kazan.ticket.helper.TicketStatusNormalizer;
import com.korur.oba.apps.kazan.ticket.helper.TicketTypeNormalizer;
import com.korur.oba.apps.kazan.ticket.mapper.TicketMapper;
import com.korur.oba.apps.kazan.ticket.repository.TicketAssigneeRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketLabelRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketReviewerRepository;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.apps.kazan.ticket.validator.TicketDrillValidator;
import com.korur.oba.apps.kazan.ticket.validator.TicketExpirationValidator;
import com.korur.oba.apps.kazan.ticket.validator.TicketLinkValidator;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.connect.azure.service.BlobUrlRewriter;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.mention.dto.internal.MentionSyncCommand;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.service.MentionService;

/**
 * Implementation of ticket write operations.
 * <p>
 * Manages ticket lifecycle including creation, updates, movement between
 * sprints and backlog, sub-ticket creation, and assignee/reviewer management.
 */
@Service
@RequiredArgsConstructor
public class TicketServiceImpl implements TicketService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketServiceImpl.class);

    // Start order, as the home page picks a board's sprint, so a board with two ACTIVE sprints gives the same one.
    private static final Comparator<Sprint> SPRINT_BY_START = Comparator
            .comparing(Sprint::getStartDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Sprint::getId);

    private final TicketRepository ticketRepository;
    private final TicketAssigneeRepository ticketAssigneeRepository;
    private final TicketReviewerRepository ticketReviewerRepository;
    private final TicketLabelRepository ticketLabelRepository;
    private final CommentRepository commentRepository;

    private final BoardRepository boardRepository;
    private final BoardAccessService boardAccessService;
    private final BoardMemberQueryService boardMemberQueryService;
    private final BoardQueryService boardQueryService;
    private final BoardValidator boardValidator;
    private final AppAccessValidator appAccessValidator;
    private final AgentValidator agentValidator;
    private final SprintService sprintService;
    private final SprintQueryService sprintQueryService;
    private final SprintValidator sprintValidator;
    private final BacklogValidator backlogValidator;
    private final ProjectValidator projectValidator;
    private final TicketValidator ticketValidator;
    private final LabelValidator labelValidator;
    private final MilestoneValidator milestoneValidator;
    // Checks that the control a ticket links to is a control of its organization.
    private final TicketLinkValidator ticketLinkValidator;

    private final TicketMapper ticketMapper;
    private final TicketQueryService ticketQueryService;
    private final TicketDrillValidator ticketDrillValidator;
    private final TicketExpirationValidator ticketExpirationValidator;
    private final TicketHelper ticketHelper;
    private final TicketCreationHelper ticketCreationHelper;
    private final TicketStatusNormalizer ticketStatusNormalizer;
    private final TicketTypeNormalizer ticketTypeNormalizer;

    private final UserQueryService userQueryService;
    // Unsigns the blob URLs a description is read with, so it is stored without expiring tokens.
    private final BlobUrlRewriter blobUrlRewriter;
    private final LoggingService loggingService;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher applicationEventPublisher;
    // Keeps the stored mentions of a ticket equal to its description.
    private final MentionService mentionService;

    @Override
    @Transactional
    public TicketDetailResponse createTicket(User user, UUID organizationId, UUID boardId, TicketCreateRequest request) {
        // Validate board exists and user has contribute access.
        Board board = boardAccessService.verifyBoardAccess(
                organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

        // DONE stays a person's decision, so an agent never creates a closed ticket.
        if (request.status() == TicketStatus.DONE) {
            agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_TICKET_DONE);
        }

        // Only a DRILL ticket carries drill details, and it needs its drill type.
        ticketDrillValidator.ensureDrillDetailsMatchType(request.type(), request.drill(), null);
        // The drill type decides whether the drill names a runbook or states an experiment.
        ticketDrillValidator.ensureDrillFieldsMatchType(request.drill());
        // A procedure test follows a live runbook of this organization.
        ticketDrillValidator.ensureRunbookUsable(organizationId, request.drill());
        // A response exercise, or a chaos experiment's response under test, works a live playbook of it.
        ticketDrillValidator.ensurePlaybookUsable(organizationId, request.drill());
        // Only an EXPIRATION ticket carries expiration details, and it is reminded from them.
        ticketExpirationValidator.ensureExpirationDetailsMatchType(request.type(), request.expiration());
        // The asset that expires is an active inventory asset of this organization.
        ticketExpirationValidator.ensureAssetUsable(organizationId, request.expiration());
        // Only an incident is worked by a playbook named on the ticket, and it must be a live playbook of it.
        ticketLinkValidator.ensureIncidentPlaybookAllowed(request.type(), request.playbookId());
        ticketLinkValidator.ensurePlaybookLinkable(organizationId, request.playbookId());

        // Auto-generate the ticket key from board prefix + atomic counter.
        long nextNumber = boardRepository.incrementAndGetTicketCounter(boardId);
        String ticketKey = board.getPrefix() + "-" + nextNumber;

        // Map request to entity and set computed/relational fields.
        Ticket ticket = ticketMapper.toEntity(request);
        // An image uploaded while writing the description is inserted with a signed URL; the stored
        // description keeps it unsigned, since a read signs it anew and the token expires.
        ticket.setDescription(blobUrlRewriter.stripHtmlBlobUrlSignatures(request.description()));
        ticket.setKey(ticketKey);
        ticket.setCreatedBy(user);
        ticket.setBoard(board);
        ticket.setDisplayOrder(ticketRepository.maxDisplayOrderByBoard_Id(boardId) + 1);

        UUID sprintId = request.sprintId();
        UUID backlogId = request.backlogId();

        // Resolve optional parent ticket for sub-ticket relationships. A sub-ticket is placed
        // where its parent is, so the parent's placement replaces both requested ones.
        if (request.parentTicketId() != null) {
            Ticket parentTicket = ticketValidator.ensureTicketExists(boardId, request.parentTicketId());
            ticket.setParentTicket(parentTicket);

            if (parentTicket.getSprint() != null) {
                sprintId = parentTicket.getSprint().getId();
                backlogId = null;
            } else if (parentTicket.getBacklog() != null) {
                backlogId = parentTicket.getBacklog().getId();
                sprintId = null;
            }
        }

        // Validate at least one placement is provided.
        ticketValidator.ensureTicketHasCorrectPlacement(sprintId, backlogId);

        // Resolve optional sprint assignment. The sprint must belong to the board's organization.
        if (sprintId != null) {
            Sprint sprint = sprintValidator.ensureSprintExistsInOrganization(organizationId, sprintId);
            ticket.setSprint(sprint);
            sprintService.linkSprintToBoardIfNeeded(sprint, board);
        }

        // Resolve optional backlog assignment.
        if (backlogId != null) {
            Backlog backlog = backlogValidator.ensureBacklogExistsByBoard(backlogId, boardId);
            ticket.setBacklog(backlog);
        }

        // Resolve optional project assignment from a board of the same organization.
        if (request.projectId() != null) {
            Project project = projectValidator.ensureProjectInOrganization(organizationId, request.projectId());
            ticket.setProject(project);
        }

        // Resolve optional milestone assignment.
        if (request.milestoneId() != null) {
            ticket.setMilestone(resolveLinkableMilestone(user, organizationId, request.milestoneId(), board));
        }

        // Link the control whose work the ticket carries out, once it is known as a control of the organization.
        ticketLinkValidator.ensureControlLinkable(organizationId, request.controlId());
        ticket.setControlId(request.controlId());

        // Link the vulnerability the ticket fixes, once it is known as a live vulnerability of the organization.
        ticketLinkValidator.ensureVulnerabilityLinkable(organizationId, request.vulnerabilityId());
        ticket.setVulnerabilityId(request.vulnerabilityId());

        // Name the playbook the incident is worked by, checked above.
        setIncidentPlaybook(ticket, request.playbookId());

        // Attach labels from the provided label IDs via TicketLabel join entities. Each label
        // must be on a board of the same organization.
        if (request.labelIds() != null && !request.labelIds().isEmpty()) {
            for (UUID labelId : request.labelIds()) {
                Label label = labelValidator.ensureLabelInOrganization(organizationId, labelId);
                TicketLabel ticketLabel = TicketLabel.builder()
                        .ticket(ticket)
                        .label(label)
                        .build();
                ticket.getTicketLabels().add(ticketLabel);
            }
        }

        // A top-level backlog ticket may only be TODO. The status is required on create, so a
        // different one is refused rather than reset without a word.
        ticketValidator.ensureBacklogTicketStatusAllowed(ticket);
        ticketStatusNormalizer.normalizeBacklogStatus(ticket);

        // An incident created as DONE must already document its cause.
        if (ticket.getType() == TicketType.INCIDENT) {
            ticketValidator.ensureIncidentCanBeClosed(ticket, null);
        }

        // TASK is a deprecated alias that is stored as FEATURE.
        ticketTypeNormalizer.normalizeType(ticket);

        // Create assignees from the provided user IDs, each an active member of the
        // board's organization who may open Kazan there.
        if (request.assigneeIds() != null && !request.assigneeIds().isEmpty()) {
            for (UUID assigneeId : request.assigneeIds()) {
                boardValidator.ensureUserIsOrganizationMember(organizationId, assigneeId);
            }
            // Assigning an agent starts its run, and only a person assigns an agent through the ticket endpoints.
            agentValidator.ensureCallerNamesNoAgent(user, request.assigneeIds(),
                    AgentConstant.ACTION_TICKET_AGENT_ASSIGNEE);
            appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.KAZAN, request.assigneeIds());
            for (UUID assigneeId : request.assigneeIds()) {
                User assigneeUser = userQueryService.getUserEntityById(assigneeId);
                TicketAssignee assignee = TicketAssignee.builder()
                        .ticket(ticket)
                        .user(assigneeUser)
                        .build();
                ticket.getAssignees().add(assignee);
            }
        }

        // Create reviewers from the provided user IDs, each an active member of the
        // board's organization who may open Kazan there.
        if (request.reviewerIds() != null && !request.reviewerIds().isEmpty()) {
            for (UUID reviewerId : request.reviewerIds()) {
                boardValidator.ensureUserIsOrganizationMember(organizationId, reviewerId);
            }
            // An agent reviewer would never review: no run starts for a review yet.
            agentValidator.ensureNoAgentAmong(request.reviewerIds(), AgentConstant.ACTION_TICKET_REVIEWER);
            appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.KAZAN, request.reviewerIds());
            for (UUID reviewerId : request.reviewerIds()) {
                User reviewerUser = userQueryService.getUserEntityById(reviewerId);
                TicketReviewer reviewer = TicketReviewer.builder()
                        .ticket(ticket)
                        .user(reviewerUser)
                        .build();
                ticket.getReviewers().add(reviewer);
            }
        }

        // A DRILL ticket carries its drill details; the control it exercises is the ticket's control.
        setCreatedDrill(ticket, request.drill());
        // A drill created as DONE must already say how it ended.
        ticketDrillValidator.ensureDrillCanBeClosed(ticket, null);

        // An EXPIRATION ticket carries what expires, when, and how early its people are reminded.
        setCreatedExpiration(ticket, request.expiration());

        // The persist cascades to the labels, assignees and reviewers added above, so
        // each gets its id now. A child added after it would only be persisted at the
        // flush after the response is mapped, and the response would carry a null id.
        ticket = ticketRepository.save(ticket);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.TICKET_CREATED, ticket.getId());

        // Store whom and what the description mentions. The creator is its author, so an agent's ticket is
        // synced too.
        mentionService.syncMentions(new MentionSyncCommand(organizationId, MentionEntityType.TICKET, ticket.getId(),
                user.getId(), ticket.getDescription(), List.of(), Set.of()));

        if (request.assigneeIds() != null && !request.assigneeIds().isEmpty()) {
            publishAssigneesAdded(ticket, organizationId, user, request.assigneeIds());
        }

        if (isUrgentOpenIncident(ticket.getType(), ticket.getStatus(), ticket.getPriority())) {
            publishIncidentOpened(ticket, organizationId, user.getId());
        }

        return ticketQueryService.toDetailResponse(ticket, user.getId());
    }

    @Override
    @Transactional
    public TicketDetailResponse updateTicket(User user, UUID organizationId, UUID boardId, UUID ticketId,
            TicketUpdateRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, TicketServiceLogConstant.TICKET_UPDATING, ticketId,
                request.version());

        // Validate board exists and user has contribute access.
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

        // The ticket must be on the board, and still be the version the client read, so no change saved
        // meanwhile is overwritten.
        Ticket ticket = ticketValidator.ensureTicketExists(boardId, ticketId);
        ticketValidator.ensureVersion(ticket, request.version());

        // The urgency, status and people before the update decide which alerts and events it raises, so a resend
        // of the same ticket raises none.
        boolean wasUrgentOpenIncident = isUrgentOpenIncident(
                ticket.getType(), ticket.getStatus(), ticket.getPriority());
        TicketPriority previousPriority = ticket.getPriority();
        TicketStatus previousStatus = ticket.getStatus();
        List<UUID> currentAssigneeIds = findAssigneeUserIds(ticket);
        List<UUID> currentReviewerIds = findReviewerUserIds(ticket);
        List<UUID> currentLabelIds = findLabelIds(ticket);

        // Reads sign the blob URLs in the description, so a client sends signed ones back. The comparison and
        // the stored description use the unsigned form, which does not expire.
        String description = blobUrlRewriter.stripHtmlBlobUrlSignatures(request.description());

        // A person approves a plan against the title and description, and the build run works from
        // that text, so an agent leaves both as they are. Sending them back unchanged still passes.
        if (changesText(request.title(), ticket.getTitle())
                || changesText(description, ticket.getDescription())) {
            agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_TICKET_TEXT_EDIT);
        }
        // A drill's scenario and success criteria are part of that text: the agent never moves its own goal.
        if (changesDrillText(request.drill(), ticket.getDrill())) {
            agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_TICKET_TEXT_EDIT);
        }

        // A drill, incident or expiration keeps its type, and no other ticket becomes one, so their details are
        // never dropped or missing and reminders never start or stop by a type change.
        ticketValidator.ensureTicketKindUnchanged(ticket.getType(), request.type());

        // A full update sends the drill details of a DRILL ticket every time and none for another type; the drill
        // type decides whether they name a runbook or state an experiment. A runbook or playbook is checked only
        // when it changes, like every other link. The checks and lookups run before the entity changes, so no
        // query flushes a half-applied type.
        ticketDrillValidator.ensureDrillDetailsMatchType(request.type(), request.drill(), null);
        ticketDrillValidator.ensureDrillFieldsMatchType(request.drill());
        ticketDrillValidator.ensureChangedRunbookUsable(organizationId, request.drill(), ticket.getDrill());
        ticketDrillValidator.ensureChangedPlaybookUsable(organizationId, request.drill(), ticket.getDrill());

        // A full update sends the expiration details of an EXPIRATION ticket every time and none for another type.
        // The asset is checked only when it changes, like every other link.
        ticketExpirationValidator.ensureExpirationDetailsMatchType(request.type(), request.expiration());
        ticketExpirationValidator.ensureChangedAssetUsable(organizationId, request.expiration(),
                ticket.getExpiration());

        // Only an incident is worked by a playbook named on the ticket.
        ticketLinkValidator.ensureIncidentPlaybookAllowed(request.type(), request.playbookId());

        // Write every plain field as sent, so a null optional field is cleared, and the description unsigned.
        ticketMapper.updateEntity(ticket, request);
        ticket.setDescription(description);

        // TASK is a deprecated alias that is stored as FEATURE. It is replaced before anything
        // flushes the ticket, because the database type enum has no TASK value.
        ticketTypeNormalizer.normalizeType(ticket);

        // Only a DRILL ticket takes drill details, since the database checks that a DRILL ticket has them and
        // every other ticket has none.
        applyUpdatedDrill(ticket, request);

        // Only an EXPIRATION ticket takes expiration details; the sent ones replace the stored ones whole.
        applyUpdatedExpiration(ticket, request);

        // An incident's playbook is set or cleared as sent; a new one must be a playbook of the organization.
        applyIncidentPlaybook(organizationId, ticket, request.playbookId());

        // The assignees, reviewers and labels follow the sent lists. Only the ones the update adds are checked,
        // so a user who has since left the organization or lost Kazan can stay on the ticket.
        List<UUID> removedAssigneeIds = selectIdsMissingFrom(currentAssigneeIds, request.assigneeIds());
        List<UUID> addedAssigneeIds = selectIdsMissingFrom(request.assigneeIds(), currentAssigneeIds);
        ensureOrganizationMembers(organizationId, addedAssigneeIds);
        // Assigning an agent starts its run, and only a person assigns an agent through the ticket endpoints.
        // An agent already on the ticket may stay when an agent sends the full list back.
        agentValidator.ensureCallerNamesNoAgent(user, addedAssigneeIds, AgentConstant.ACTION_TICKET_AGENT_ASSIGNEE);
        appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.KAZAN, addedAssigneeIds);
        replaceAssignees(ticket, removedAssigneeIds, addedAssigneeIds);

        List<UUID> removedReviewerIds = selectIdsMissingFrom(currentReviewerIds, request.reviewerIds());
        List<UUID> addedReviewerIds = selectIdsMissingFrom(request.reviewerIds(), currentReviewerIds);
        ensureOrganizationMembers(organizationId, addedReviewerIds);
        // An agent reviewer would never review: no run starts for a review yet.
        agentValidator.ensureNoAgentAmong(addedReviewerIds, AgentConstant.ACTION_TICKET_REVIEWER);
        appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.KAZAN, addedReviewerIds);
        replaceReviewers(ticket, removedReviewerIds, addedReviewerIds);

        List<UUID> removedLabelIds = selectIdsMissingFrom(currentLabelIds, request.labelIds());
        List<UUID> addedLabelIds = selectIdsMissingFrom(request.labelIds(), currentLabelIds);
        replaceLabels(organizationId, ticket, removedLabelIds, addedLabelIds);

        // Each link is set or cleared as sent, and checked only when it changes.
        applyProject(organizationId, ticket, request.projectId());
        applyMilestone(user, organizationId, ticket, request.milestoneId());
        applyControlLink(organizationId, ticket, request.controlId());
        applyVulnerabilityLink(organizationId, ticket, request.vulnerabilityId());

        // A sub-ticket is planned on its own, so a new parent, or none, changes the placement of neither the
        // ticket nor its sub-tickets.
        applyParent(boardId, ticket, request.parentTicketId());

        // The status goes through the same rules as a status change alone, after the parent is set, since the
        // backlog rule depends on it.
        applyStatusChange(ticket, request.status(), user);

        // Top-level backlog tickets may only be TODO, so a backlog sub-ticket that loses its parent is reset.
        ticketStatusNormalizer.normalizeBacklogStatus(ticket);

        ticket = ticketRepository.save(ticket);
        // The answer carries the raised version, which Hibernate sets only when it flushes, so a client can send
        // its next full update with it.
        ticketRepository.flush();

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.TICKET_UPDATED, ticket.getId());

        // Make the stored mentions follow the saved description.
        syncUpdatedDescriptionMentions(user, organizationId, ticket);

        // Removals and a move to DONE end an agent's run before an added agent queues one, so
        // replacing one agent by another in a single update does not meet the first agent's run.
        if (!removedAssigneeIds.isEmpty()) {
            applicationEventPublisher.publishEvent(new TicketAssigneesRemovedEvent(
                    organizationId, ticket.getId(), removedAssigneeIds, user.getId()));
        }
        if (previousStatus != TicketStatus.DONE && ticket.getStatus() == TicketStatus.DONE) {
            applicationEventPublisher.publishEvent(new TicketMovedToDoneEvent(
                    organizationId, ticket.getId(), user.getId()));
        }
        if (!addedAssigneeIds.isEmpty()) {
            publishAssigneesAdded(ticket, organizationId, user, addedAssigneeIds);
        }

        // The board members are alerted when the update makes the ticket an urgent open incident
        // (by its type, a raised priority or a reopen) or raises an urgent one from P2 to P1. Any
        // other edit of an incident they were already alerted to stays quiet.
        if (isUrgentOpenIncident(ticket.getType(), ticket.getStatus(), ticket.getPriority())
                && (!wasUrgentOpenIncident || ticket.getPriority().compareTo(previousPriority) > 0)) {
            publishIncidentOpened(ticket, organizationId, user.getId());
        }

        return ticketQueryService.toDetailResponse(ticket, user.getId());
    }

    @Override
    @Transactional
    public TicketDetailResponse updateTicketStatus(User user, UUID organizationId, UUID boardId, UUID ticketId,
            TicketStatusUpdateRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, TicketServiceLogConstant.TICKET_STATUS_UPDATING, ticketId,
                request.status());

        // Only a contributor of the board changes a ticket's status.
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

        // Lock the ticket's row first, as agent work does, so the version loaded below is current and no agent
        // write moves it before the commit. No version is checked, so a drag never fails on an unrelated edit.
        ticketRepository.lockByIdAndOrganizationId(ticketId, organizationId);

        // The ticket must be on the board.
        Ticket ticket = ticketValidator.ensureTicketExists(boardId, ticketId);

        // The status and urgency before the change decide which events it raises.
        TicketStatus previousStatus = ticket.getStatus();
        boolean wasUrgentOpenIncident = isUrgentOpenIncident(
                ticket.getType(), ticket.getStatus(), ticket.getPriority());

        // The status rules of a full update apply: DONE is a person's decision, a top-level backlog ticket stays
        // TODO, an incident closes only with its review and a drill only with its outcome.
        applyStatusChange(ticket, request.status(), user);

        ticket = ticketRepository.save(ticket);
        // The answer carries the raised version, which Hibernate sets only when it flushes.
        ticketRepository.flush();

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TicketServiceLogConstant.TICKET_STATUS_UPDATED,
                ticket.getId(), previousStatus, ticket.getStatus());

        // A move to DONE ends an agent's run on the ticket.
        publishMovedToDoneWhenClosed(ticket, organizationId, user, previousStatus);

        // Reopening an urgent incident alerts the board members again, as a full update does.
        boolean isUrgentOpenIncident = isUrgentOpenIncident(ticket.getType(), ticket.getStatus(),
                ticket.getPriority());
        publishIncidentOpenedWhenReopened(ticket, organizationId, user, wasUrgentOpenIncident, isUrgentOpenIncident);

        return ticketQueryService.toDetailResponse(ticket, user.getId());
    }

    @Override
    @Transactional
    public void deleteTicket(User user, UUID organizationId, UUID boardId, UUID ticketId) {
        // An agent never removes work, so a steered run cannot erase a ticket.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_TICKET_DELETE);

        // Validate board exists and user has contribute access.
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

        // Validate ticket exists and delete.
        Ticket ticket = ticketValidator.ensureTicketExists(boardId, ticketId);
        List<UUID> deletedTicketIds = new ArrayList<>();
        collectTicketAndSubTicketIds(ticket, deletedTicketIds);
        ticketRepository.delete(ticket);
        applicationEventPublisher.publishEvent(new TicketsDeletedEvent(organizationId, deletedTicketIds, user.getId()));

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.TICKET_DELETED, ticketId);
    }

    @Override
    @Transactional
    public boolean moveForAgentRun(UUID ticketId, UUID agentUserId, Set<AgentTicketStage> fromStages,
                                   AgentTicketStage targetStage) {
        // Record which ticket the agent's run asks to move and where to, so a ticket that did not move can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TicketServiceLogConstant.TICKET_MOVING_FOR_AGENT_RUN,
                ticketId, agentUserId, fromStages, targetStage);
        // The run moves the ticket only from the statuses it expects; a ticket a person moved meanwhile is left alone.
        Ticket ticket = findTicketInOneOfTheStatuses(ticketId, AgentTicketStageMapper.toStatuses(fromStages));
        // The run's stage stands for one ticket status; only a merged pull request asks for DONE.
        TicketStatus targetStatus = AgentTicketStageMapper.toStatus(targetStage);
        // Give the ticket that status where the board's rules allow it, and save it when its status changed.
        boolean moved = moveTicketWhenTheRunMayMoveIt(ticket, agentUserId, targetStatus);
        // Record whether the ticket moved, to explain a board that did or did not change after the run.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TicketServiceLogConstant.TICKET_MOVED_FOR_AGENT_RUN,
                ticketId, agentUserId, targetStatus, moved);
        return moved;
    }

    @Override
    @Transactional
    public boolean closeResolvedIncident(UUID organizationId, UUID ticketId, String rca, String lessonsLearned) {
        // Record which incident oba found solved.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, TicketServiceLogConstant.RESOLVED_INCIDENT_CLOSING,
                ticketId);
        // Lock the ticket's row, as a person's status change does, so no concurrent write moves it before the commit;
        // a ticket of another organization is not found.
        Optional<UUID> lockedTicketId = ticketRepository.lockByIdAndOrganizationId(ticketId, organizationId);
        // The ticket while it is still open; one that is gone or was closed meanwhile is left alone.
        Ticket openTicket = findOpenTicket(lockedTicketId);
        // A top-level backlog ticket may only be TODO, so it is done only once it sits in a sprint; a sprint ticket or
        // a sub-ticket is closed where it is.
        boolean isTopLevelBacklogTicket = isTopLevelBacklogTicket(openTicket);
        // A top-level backlog ticket is closed in an ACTIVE sprint of its board, the one that started first.
        List<Sprint> activeSprints = findActiveSprintsForBacklogTicket(openTicket, isTopLevelBacklogTicket);
        Sprint sprintToCloseIn = selectSprintThatStartedFirst(activeSprints);
        // Close the ticket where the board's rules allow, with a review that says why it closed.
        boolean closed = closeWithReview(organizationId, openTicket, isTopLevelBacklogTicket, sprintToCloseIn, rca,
                lessonsLearned);
        // Record whether the ticket closed, to explain a finding that stays open.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, TicketServiceLogConstant.RESOLVED_INCIDENT_CLOSED,
                ticketId, closed);
        return closed;
    }

    /**
     * Purpose:
     * Reads the locked ticket while it is still open.
     *
     * Bigger picture:
     * The lock found no ticket when it is deleted or belongs to another organization, a ticket already DONE has
     * nothing left to close, and a ticket that carries no incident is not one oba reported; all are left alone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param lockedTicketId the ticket the lock found, empty when none
     * @return the open ticket, or null when there is none to close
     */
    private Ticket findOpenTicket(Optional<UUID> lockedTicketId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.RESOLVED_INCIDENT_STEP_STARTING, "findOpenTicket");
        Ticket openTicket = null;
        // Only a ticket the lock found is read.
        if (lockedTicketId.isPresent()) {
            openTicket = ticketRepository.findById(lockedTicketId.get()).orElse(null);
        }
        // A ticket already DONE has nothing left to close, and one without an incident is not oba's to close.
        if (openTicket != null
                && (openTicket.getStatus() == TicketStatus.DONE || openTicket.getIncident() == null)) {
            openTicket = null;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.RESOLVED_INCIDENT_STEP_FINISHED, "findOpenTicket");
        return openTicket;
    }

    /**
     * Purpose:
     * Whether the open ticket sits in the backlog without a parent ticket.
     *
     * Bigger picture:
     * A top-level backlog ticket may only be TODO, so it needs an ACTIVE sprint to be closed in; a sprint ticket or a
     * sub-ticket is closed where it is. No open ticket is no backlog ticket either.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param openTicket the ticket to close, or null when there is none
     * @return true when the ticket is open, in no sprint and has no parent ticket
     */
    private boolean isTopLevelBacklogTicket(Ticket openTicket) {
        // No open ticket means nothing to place in a sprint.
        if (openTicket == null) {
            return false;
        }
        return openTicket.getSprint() == null && openTicket.getParentTicket() == null;
    }

    /**
     * Purpose:
     * Reads the ACTIVE sprints of the board of a top-level backlog ticket.
     *
     * Bigger picture:
     * A top-level backlog ticket may only be TODO, so it is done only once it sits in a sprint. A sprint ticket or a
     * sub-ticket is closed where it is and needs none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param openTicket              the ticket to close, or null when there is none
     * @param isTopLevelBacklogTicket whether the ticket sits in the backlog without a parent ticket
     * @return the ACTIVE sprints of its board, empty when the ticket needs none or the board runs none
     */
    private List<Sprint> findActiveSprintsForBacklogTicket(Ticket openTicket, boolean isTopLevelBacklogTicket) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.RESOLVED_INCIDENT_STEP_STARTING, "findActiveSprintsForBacklogTicket");
        List<Sprint> activeSprints = List.of();
        // Only a top-level backlog ticket needs a sprint to be closed in.
        if (isTopLevelBacklogTicket) {
            activeSprints = sprintQueryService.getActiveSprintsByBoardIds(List.of(openTicket.getBoard().getId()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.RESOLVED_INCIDENT_STEP_FINISHED, "findActiveSprintsForBacklogTicket");
        return activeSprints;
    }

    /**
     * Purpose:
     * Closes the open ticket with a review that says why, in its sprint or in the given ACTIVE sprint.
     *
     * Bigger picture:
     * An incident is DONE only with its RCA and lessons learned, so the texts of the resolution fill the ones still
     * blank and a person's own text stays. A top-level backlog ticket without an ACTIVE sprint to move into stays
     * open and unchanged, which the validator logs at WARN for a person to close it. What follows a DONE ticket (an
     * agent run's cancellation) runs as after a person's close, with no actor, since oba closed it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId  the organization of the ticket's board
     * @param openTicket              the ticket to close, or null when there is none
     * @param isTopLevelBacklogTicket whether the ticket sits in the backlog without a parent ticket
     * @param sprintToCloseIn         the ACTIVE sprint a top-level backlog ticket moves into, or null
     * @param rca                     the root cause analysis to write when the ticket has none
     * @param lessonsLearned          the lessons learned to write when the ticket has none
     * @return true when the ticket moved to DONE
     */
    private boolean closeWithReview(UUID organizationId, Ticket openTicket, boolean isTopLevelBacklogTicket,
                                    Sprint sprintToCloseIn, String rca, String lessonsLearned) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.RESOLVED_INCIDENT_STEP_STARTING, "closeWithReview");
        // Without an open ticket there is nothing to close.
        if (openTicket == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    TicketServiceLogConstant.RESOLVED_INCIDENT_STEP_FINISHED, "closeWithReview");
            return false;
        }
        // A backlog ticket without an ACTIVE sprint to move into stays open, for a person to close.
        if (isTopLevelBacklogTicket && !ticketValidator.isBoardRunningAnActiveSprintToCloseIn(sprintToCloseIn,
                openTicket)) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    TicketServiceLogConstant.RESOLVED_INCIDENT_STEP_FINISHED, "closeWithReview");
            return false;
        }
        // A backlog ticket joins the sprint first, without its sub-tickets, as a person's move into a sprint does.
        if (isTopLevelBacklogTicket) {
            ticketHelper.moveTickets(List.of(openTicket), SubTicketMoveMode.NONE, null,
                    TicketRelocationAction.MOVE_TO_SPRINT, null, sprintToCloseIn, null, openTicket.getBoard().getId());
        }
        TicketIncident incident = openTicket.getIncident();
        // The review says why the incident closed, unless a person already wrote it.
        if (incident.getRca() == null || incident.getRca().isBlank()) {
            incident.setRca(rca);
        }
        if (incident.getLessonsLearned() == null || incident.getLessonsLearned().isBlank()) {
            incident.setLessonsLearned(lessonsLearned);
        }
        openTicket.setStatus(TicketStatus.DONE);
        ticketRepository.save(openTicket);
        // What follows a DONE ticket runs as after a person's close; no person or agent closed it.
        applicationEventPublisher.publishEvent(new TicketMovedToDoneEvent(organizationId, openTicket.getId(), null));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.RESOLVED_INCIDENT_STEP_FINISHED, "closeWithReview");
        return true;
    }

    /**
     * The ticket an agent's run moves, while it still has one of the statuses the run may move it from; null when
     * the ticket is gone or a person moved it to another status meanwhile.
     */
    private Ticket findTicketInOneOfTheStatuses(UUID ticketId, Set<TicketStatus> fromStatuses) {
        Ticket ticket = ticketRepository.findById(ticketId).orElse(null);
        // A ticket that is gone, or that a person moved out of these statuses, is not the run's to move.
        if (ticket == null || !fromStatuses.contains(ticket.getStatus())) {
            return null;
        }
        return ticket;
    }

    /**
     * Gives the ticket the status of the run's stage and saves it, unless the board's rules keep it where it is: an
     * incident closes only with its review, and a top-level backlog ticket is done only inside a sprint. A rule
     * that keeps the ticket is logged by the validator, not thrown: the caller records the merge in this
     * transaction, and a throw would roll that record back.
     *
     * @return true when the ticket moved and was saved
     */
    private boolean moveTicketWhenTheRunMayMoveIt(Ticket ticket, UUID agentUserId, TicketStatus targetStatus) {
        // A ticket that is gone or that a person moved meanwhile stays as it is.
        if (ticket == null) {
            return false;
        }
        TicketStatus previousStatus = ticket.getStatus();
        // An incident closes only with its RCA and lessons learned, as a person's close does.
        if (isIncidentClosedWithoutReview(ticket, targetStatus, agentUserId)) {
            return false;
        }
        // A drill closes only with its outcome, which a person records after judging the drill.
        if (isDrillClosedWithoutOutcome(ticket, targetStatus)) {
            return false;
        }
        // A backlog ticket may only be TODO, so a top-level backlog ticket the run finishes first joins a sprint.
        boolean leftInTheBacklog = moveIntoActiveSprintWhenFinishedFromBacklog(ticket, targetStatus, agentUserId);
        // A board without an ACTIVE sprint keeps the ticket in the backlog, for a person to close.
        if (leftInTheBacklog) {
            return false;
        }
        ticket.setStatus(targetStatus);
        // A top-level backlog ticket stays TODO, whatever the run does.
        ticketStatusNormalizer.normalizeBacklogStatus(ticket);
        // A move that leaves the status as it was writes nothing.
        if (ticket.getStatus() == previousStatus) {
            return false;
        }
        ticketRepository.save(ticket);
        // What follows a ticket's DONE (an open run's cancellation, a DRILL ticket's completion) runs as after a
        // person's move.
        if (ticket.getStatus() == TicketStatus.DONE) {
            applicationEventPublisher.publishEvent(new TicketMovedToDoneEvent(
                    ticket.getBoard().getOrganizationId(), ticket.getId(), agentUserId));
        }
        return true;
    }

    /**
     * Whether the run would close an incident whose RCA or lessons learned is still blank, a close
     * {@link TicketValidator#ensureIncidentCanBeClosed} refuses to a person too.
     */
    private boolean isIncidentClosedWithoutReview(Ticket ticket, TicketStatus targetStatus, UUID agentUserId) {
        // Only a move to DONE closes a ticket, and only an incident needs its review to close; any other move goes on.
        if (targetStatus != TicketStatus.DONE || ticket.getType() != TicketType.INCIDENT) {
            return false;
        }
        return !ticketValidator.isIncidentReviewWritten(ticket, agentUserId);
    }

    /**
     * Whether the run would close a drill whose outcome is not recorded, a close
     * {@link TicketDrillValidator#ensureDrillCanBeClosed} refuses to a person too.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private boolean isDrillClosedWithoutOutcome(Ticket ticket, TicketStatus targetStatus) {
        // Only a move to DONE closes a ticket, and only a drill needs an outcome to close; any other move goes on.
        if (targetStatus != TicketStatus.DONE || ticket.getType() != TicketType.DRILL) {
            return false;
        }
        return !ticketDrillValidator.isDrillOutcomeRecorded(ticket);
    }

    /**
     * Moves a top-level backlog ticket the run finishes, without its sub-tickets, into the ACTIVE sprint of its
     * board through {@link TicketHelper#moveTickets}, as a person's move into a sprint does. A backlog ticket may
     * only be TODO, so it is done only once it sits in the sprint the team counts finished work in. No sprint is
     * created for a board that runs none.
     *
     * @return true when the ticket stays in the backlog because its board runs no ACTIVE sprint
     */
    private boolean moveIntoActiveSprintWhenFinishedFromBacklog(Ticket ticket, TicketStatus targetStatus,
                                                                UUID agentUserId) {
        // A sprint ticket or a sub-ticket is done where it is, and any other move needs no sprint.
        if (targetStatus != TicketStatus.DONE || ticket.getSprint() != null || ticket.getParentTicket() != null) {
            return false;
        }
        UUID boardId = ticket.getBoard().getId();
        List<Sprint> activeSprints = sprintQueryService.getActiveSprintsByBoardIds(List.of(boardId));
        Sprint startedFirst = selectSprintThatStartedFirst(activeSprints);
        // Without an ACTIVE sprint the ticket stays in the backlog.
        if (!ticketValidator.isBoardRunningAnActiveSprint(startedFirst, ticket, agentUserId)) {
            return true;
        }
        // The sprint was found through the board's own links, so it needs no new link to the board.
        ticketHelper.moveTickets(List.of(ticket), SubTicketMoveMode.NONE, null,
                TicketRelocationAction.MOVE_TO_SPRINT, null, startedFirst, null, boardId);
        return false;
    }

    /**
     * The ACTIVE sprint that started first, undated ones last, the one the board's home page shows; null when the
     * board runs none.
     */
    private Sprint selectSprintThatStartedFirst(List<Sprint> activeSprints) {
        Sprint startedFirst = null;
        // Look at every ACTIVE sprint of the board.
        for (Sprint sprint : activeSprints) {
            // Keep a sprint that started before the one kept so far; on a tie the one listed first stays.
            if (startedFirst == null || SPRINT_BY_START.compare(sprint, startedFirst) < 0) {
                startedFirst = sprint;
            }
        }
        return startedFirst;
    }

    /**
     * Collects the ticket's id and those of its live sub-tickets at every depth, which its delete takes
     * along.
     */
    private static void collectTicketAndSubTicketIds(Ticket ticket, List<UUID> ids) {
        ids.add(ticket.getId());
        for (Ticket subTicket : ticket.getSubTickets()) {
            collectTicketAndSubTicketIds(subTicket, ids);
        }
    }

    @Override
    @Transactional
    public TicketDetailResponse moveTicket(User user, UUID organizationId, UUID boardId, UUID ticketId,
            TicketMoveRequest request) {
        // Validate board exists and user has contribute access.
        Board board = boardAccessService.verifyBoardAccess(
                organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

        // Validate ticket exists.
        Ticket ticket = ticketValidator.ensureTicketExists(boardId, ticketId);

        ticketValidator.ensureTicketHasCorrectPlacement(request.sprintId(), request.backlogId());

        // The move takes along the sub-tickets the mode picks, keeps every parent, and applies
        // the backlog status rule. It runs first because it validates the sub-ticket selection
        // before it writes, so a refused move leaves the sprint link and the order untouched.
        if (request.sprintId() != null) {
            Sprint sprint = sprintValidator.ensureSprintExistsInOrganization(organizationId, request.sprintId());
            ticketHelper.moveTickets(
                    List.of(ticket), request.subTicketMode(), request.subTicketIds(),
                    TicketRelocationAction.MOVE_TO_SPRINT, null, sprint, null, boardId);
            sprintService.linkSprintToBoardIfNeeded(sprint, board);
        } else {
            Backlog backlog = backlogValidator.ensureBacklogExistsByBoard(request.backlogId(), boardId);
            ticketHelper.moveTickets(
                    List.of(ticket), request.subTicketMode(), request.subTicketIds(),
                    TicketRelocationAction.MOVE_TO_BACKLOG, null, null, backlog, boardId);
        }

        // A drop between two rows sends the order of that slot. The board-wide shift runs after
        // the relocation, which is flushed first so that its full-row updates cannot later
        // overwrite the shifted orders. The bulk update bypasses the loaded tickets, so the
        // persistence context is then cleared and the ticket read again: the response shows the
        // stored orders of its sub-tickets, and no stale loaded ticket can be written back. An
        // order equal to the current one is skipped rather than rejected, because a client with
        // a stale list may send it.
        if (request.order() != null && request.order() != ticket.getDisplayOrder()) {
            entityManager.flush();
            applyDisplayOrder(boardId, ticket, request.order());
            entityManager.flush();
            entityManager.clear();
            ticket = ticketValidator.ensureTicketExists(boardId, ticketId);
        }

        // A move raises the version, which Hibernate sets only when it flushes, so the answer carries the version
        // the client sends on its next save.
        ticketRepository.flush();

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.TICKET_MOVED, ticketId, ticket.getId());

        return ticketQueryService.toDetailResponse(ticket, user.getId());
    }

    @Override
    @Transactional
    public TicketDetailResponse updateOrder(User user, UUID organizationId, UUID boardId, UUID ticketId,
            TicketOrderUpdateRequest request) {
        // Validate board exists and user has contribute access.
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

        // Validate ticket exists and update display order with sibling shifting.
        Ticket ticket = ticketValidator.ensureTicketExists(boardId, ticketId);
        int oldOrder = ticket.getDisplayOrder();
        int newOrder = request.order();

        // Ensure the ticket order is correct.
        ticketValidator.ensureTicketOrderIsCorrect(oldOrder, newOrder);

        applyDisplayOrder(boardId, ticket, newOrder);
        ticket = ticketRepository.save(ticket);
        // The answer carries the raised version, which Hibernate sets only when it flushes.
        ticketRepository.flush();

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.TICKET_UPDATED, ticket.getId());

        return ticketQueryService.toDetailResponse(ticket, user.getId());
    }

    @Override
    @Transactional
    public TicketDetailResponse createTicketDirect(
            User user,
            Board board,
            Backlog backlog,
            String title,
            String description,
            String key,
            TicketType type,
            TicketPriority priority) {

        // A suggestion carries no drill details, so it cannot become a DRILL ticket.
        ticketDrillValidator.ensureDrillDetailsMatchType(type, null, null);
        // Nor does it carry expiration details, so it cannot become an EXPIRATION ticket.
        ticketExpirationValidator.ensureExpirationDetailsMatchType(type, null);

        Ticket ticket = ticketCreationHelper.saveTodoBacklogTicket(board, backlog, title, description, key, type,
                priority, created -> created.setCreatedBy(user));

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.TICKET_CREATED_FROM_SUGGESTION, ticket.getId());

        if (isUrgentOpenIncident(ticket.getType(), ticket.getStatus(), ticket.getPriority())) {
            publishIncidentOpened(ticket, board.getOrganizationId(), user.getId());
        }

        return ticketQueryService.toDetailResponse(ticket, user.getId());
    }

    @Override
    @Transactional
    public IncidentOutcome reportIncident(
            SystemActor actor,
            UUID organizationId,
            UUID boardId,
            UUID playbookId,
            IncidentReport report,
            boolean ticketCreationAllowed) {

        // No verifyBoardAccess: a system actor is no board member, and the security chain
        // has already granted it the right to report. The board and its backlog are checked
        // before the lock, so a misconfigured board fails without holding a row lock.
        // The reporter's organization is bound to its credential; a board of another
        // organization is a missing one, so an alert never lands outside that organization.
        boardValidator.ensureBoardInOrganization(organizationId, boardId);
        Backlog backlog = backlogValidator.ensureBacklogExistsByBoardId(boardId);

        // Serializes concurrent reports for this board, so the open-ticket lookup and the
        // insert below cannot interleave and create two tickets for one incident.
        Board board = boardQueryService.lockForUpdate(boardId);

        // One open ticket per incident: a repeated report must leave the board alone.
        Optional<Ticket> openTicket = ticketRepository
                .findFirstByBoard_IdAndIncident_IncidentKeyAndStatusNotOrderByCreatedAtDesc(
                        boardId, report.key(), TicketStatus.DONE);
        if (openTicket.isPresent()) {
            // The incident key can hold personal data, such as a Mac's serial number, so the line names the open
            // ticket instead, which is enough to find the incident.
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    TicketServiceLogConstant.INCIDENT_TICKET_ALREADY_OPEN,
                    boardId, openTicket.get().getKey());
            return IncidentOutcome.IGNORED;
        }

        // The caller decides how many tickets one notification may open.
        if (!ticketCreationAllowed) {
            return IncidentOutcome.IGNORED;
        }

        // Auto-generate the ticket key from board prefix + atomic counter.
        String ticketKey = ticketCreationHelper.claimNextTicketKey(board);

        Ticket ticket = ticketCreationHelper.saveTodoBacklogTicket(board, backlog, report.title(),
                report.description(), ticketKey, TicketType.INCIDENT, TicketPriority.P1,
                created -> {
                    created.setCreatedBySystemActor(actor);
                    // The route's playbook is a live playbook of the organization: the route checked it
                    // when it was saved, and the playbook cannot be deleted while a route names it.
                    created.setIncident(TicketIncident.builder()
                            .incidentKey(report.key())
                            .playbookId(playbookId)
                            .build());
                });

        // No agent starts here: a person assigns one, and only that assignment starts a run.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.INCIDENT_TICKET_CREATED, ticket.getKey(), boardId, actor.getType(),
                playbookId);

        // A monitoring source is no user, so no board member is left out as the actor.
        publishIncidentOpened(ticket, organizationId, null);

        return IncidentOutcome.CREATED;
    }

    /**
     * Moves a ticket to the status a write asks for, with the rules every status change follows. The same status
     * sent back changes nothing and checks nothing, since a full update resends it on every save. DONE stays a
     * person's decision, a top-level backlog ticket may only be TODO, and an incident closes only with its root
     * cause analysis and lessons learned. The caller sets the parent and the incident review first and saves the
     * ticket.
     */
    private void applyStatusChange(Ticket ticket, TicketStatus targetStatus, User actor) {
        TicketStatus previousStatus = ticket.getStatus();
        // An unchanged status fires no check.
        if (targetStatus == previousStatus) {
            return;
        }
        // DONE stays a person's decision. A ticket already DONE can still be edited by an agent.
        if (targetStatus == TicketStatus.DONE) {
            agentValidator.ensureCallerIsNotAgent(actor, AgentConstant.ACTION_TICKET_DONE);
        }
        ticket.setStatus(targetStatus);
        // Top-level backlog tickets may only be TODO.
        ticketValidator.ensureBacklogTicketStatusAllowed(ticket);
        // Closing an incident needs its RCA and lessons learned.
        if (ticket.getType() == TicketType.INCIDENT) {
            ticketValidator.ensureIncidentCanBeClosed(ticket, previousStatus);
        }
        // Closing a drill needs its outcome.
        ticketDrillValidator.ensureDrillCanBeClosed(ticket, previousStatus);
    }

    /**
     * Alerts the board members when a status change makes a ticket an urgent open incident that it was not
     * before, so a reopened urgent incident is announced again. Any other status change stays quiet.
     */
    private void publishIncidentOpenedWhenReopened(Ticket ticket, UUID organizationId, User actor,
            boolean wasUrgentOpenIncident, boolean isUrgentOpenIncident) {
        if (wasUrgentOpenIncident || !isUrgentOpenIncident) {
            return;
        }
        Board board = ticket.getBoard();
        applicationEventPublisher.publishEvent(new IncidentOpenedEvent(
                organizationId,
                board.getId(),
                board.getName(),
                ticket.getId(),
                ticket.getKey(),
                ticket.getTitle(),
                ticket.getPriority(),
                actor.getId()));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.INCIDENT_OPENED_PUBLISHED,
                ticket.getKey(), board.getId(), ticket.getPriority());
    }

    /**
     * Announces that a ticket reached DONE, so an agent's run on it ends after the commit. A ticket that was DONE
     * already, or is not DONE now, announces nothing.
     */
    private void publishMovedToDoneWhenClosed(Ticket ticket, UUID organizationId, User actor,
            TicketStatus previousStatus) {
        if (previousStatus == TicketStatus.DONE || ticket.getStatus() != TicketStatus.DONE) {
            return;
        }
        applicationEventPublisher.publishEvent(new TicketMovedToDoneEvent(organizationId, ticket.getId(),
                actor.getId()));
    }

    /**
     * The users assigned to a ticket, in the order they are stored.
     */
    private static List<UUID> findAssigneeUserIds(Ticket ticket) {
        List<UUID> userIds = new ArrayList<>();
        for (TicketAssignee assignee : ticket.getAssignees()) {
            userIds.add(assignee.getUser().getId());
        }
        return userIds;
    }

    /**
     * The users reviewing a ticket, in the order they are stored.
     */
    private static List<UUID> findReviewerUserIds(Ticket ticket) {
        List<UUID> userIds = new ArrayList<>();
        for (TicketReviewer reviewer : ticket.getReviewers()) {
            userIds.add(reviewer.getUser().getId());
        }
        return userIds;
    }

    /**
     * The labels on a ticket, in the order they are stored.
     */
    private static List<UUID> findLabelIds(Ticket ticket) {
        List<UUID> labelIds = new ArrayList<>();
        for (TicketLabel ticketLabel : ticket.getTicketLabels()) {
            labelIds.add(ticketLabel.getLabel().getId());
        }
        return labelIds;
    }

    /**
     * The ids of the first list that the second does not hold, each once and in the order of the first. Read
     * one way it gives the entries an update removes, read the other way the ones it adds.
     */
    private static List<UUID> selectIdsMissingFrom(List<UUID> ids, List<UUID> others) {
        List<UUID> missing = new ArrayList<>();
        for (UUID id : ids) {
            if (!others.contains(id) && !missing.contains(id)) {
                missing.add(id);
            }
        }
        return missing;
    }

    /**
     * Refuses a user who is not an active member of the organization, for the people an update adds.
     */
    private void ensureOrganizationMembers(UUID organizationId, List<UUID> userIds) {
        for (UUID userId : userIds) {
            boardValidator.ensureUserIsOrganizationMember(organizationId, userId);
        }
    }

    /**
     * Takes the removed assignees off the ticket and puts the added ones on it; an assignee in neither list keeps
     * the row it has, so a resend of the same list writes nothing.
     */
    private void replaceAssignees(Ticket ticket, List<UUID> removedUserIds, List<UUID> addedUserIds) {
        List<TicketAssignee> removedAssignees = new ArrayList<>();
        for (TicketAssignee assignee : ticket.getAssignees()) {
            if (removedUserIds.contains(assignee.getUser().getId())) {
                removedAssignees.add(assignee);
            }
        }
        ticket.getAssignees().removeAll(removedAssignees);
        for (UUID userId : addedUserIds) {
            User assigneeUser = userQueryService.getUserEntityById(userId);
            ticket.getAssignees().add(TicketAssignee.builder()
                    .ticket(ticket)
                    .user(assigneeUser)
                    .build());
        }
    }

    /**
     * Takes the removed reviewers off the ticket and puts the added ones on it; a reviewer in neither list keeps
     * the row it has, so a resend of the same list writes nothing.
     */
    private void replaceReviewers(Ticket ticket, List<UUID> removedUserIds, List<UUID> addedUserIds) {
        List<TicketReviewer> removedReviewers = new ArrayList<>();
        for (TicketReviewer reviewer : ticket.getReviewers()) {
            if (removedUserIds.contains(reviewer.getUser().getId())) {
                removedReviewers.add(reviewer);
            }
        }
        ticket.getReviewers().removeAll(removedReviewers);
        for (UUID userId : addedUserIds) {
            User reviewerUser = userQueryService.getUserEntityById(userId);
            ticket.getReviewers().add(TicketReviewer.builder()
                    .ticket(ticket)
                    .user(reviewerUser)
                    .build());
        }
    }

    /**
     * Takes the removed labels off the ticket and puts the added ones on it, each a label of the organization; a
     * label in neither list keeps the row it has, so a resend of the same list writes nothing.
     */
    private void replaceLabels(UUID organizationId, Ticket ticket, List<UUID> removedLabelIds,
            List<UUID> addedLabelIds) {
        List<TicketLabel> removedTicketLabels = new ArrayList<>();
        for (TicketLabel ticketLabel : ticket.getTicketLabels()) {
            if (removedLabelIds.contains(ticketLabel.getLabel().getId())) {
                removedTicketLabels.add(ticketLabel);
            }
        }
        ticket.getTicketLabels().removeAll(removedTicketLabels);
        for (UUID labelId : addedLabelIds) {
            Label label = labelValidator.ensureLabelInOrganization(organizationId, labelId);
            ticket.getTicketLabels().add(TicketLabel.builder()
                    .ticket(ticket)
                    .label(label)
                    .build());
        }
    }

    /**
     * Sets the project an update sends, or none for null. Only a project that changes is checked to be one of
     * the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    private void applyProject(UUID organizationId, Ticket ticket, UUID projectId) {
        UUID storedProjectId = null;
        if (ticket.getProject() != null) {
            storedProjectId = ticket.getProject().getId();
        }
        // The stored project stays as it is.
        if (Objects.equals(projectId, storedProjectId)) {
            return;
        }
        if (projectId == null) {
            ticket.setProject(null);
            return;
        }
        ticket.setProject(projectValidator.ensureProjectInOrganization(organizationId, projectId));
    }

    /**
     * Sets the milestone an update sends, or none for null. Only a milestone that changes is checked: one on a
     * board the user is not a member of is reported as not found, so its existence does not leak, and it must
     * live on a board related to the ticket's board.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    private void applyMilestone(User user, UUID organizationId, Ticket ticket, UUID milestoneId) {
        UUID storedMilestoneId = null;
        if (ticket.getMilestone() != null) {
            storedMilestoneId = ticket.getMilestone().getId();
        }
        // The stored milestone stays as it is.
        if (Objects.equals(milestoneId, storedMilestoneId)) {
            return;
        }
        if (milestoneId == null) {
            ticket.setMilestone(null);
            return;
        }
        Milestone milestone = milestoneValidator.ensureMilestoneExistsOnBoards(
                milestoneId, boardMemberQueryService.getMemberBoardIds(user.getId(), organizationId));
        milestoneValidator.ensureMilestoneLinkableToBoard(milestone, ticket.getBoard());
        ticket.setMilestone(milestone);
    }

    /**
     * Sets the parent an update sends, or makes the ticket a top-level ticket for null. Only a parent that
     * changes is looked up, and it must be a ticket of the same board.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    private void applyParent(UUID boardId, Ticket ticket, UUID parentTicketId) {
        UUID storedParentTicketId = null;
        if (ticket.getParentTicket() != null) {
            storedParentTicketId = ticket.getParentTicket().getId();
        }
        // The stored parent stays as it is.
        if (Objects.equals(parentTicketId, storedParentTicketId)) {
            return;
        }
        if (parentTicketId == null) {
            ticketHelper.unparent(ticket);
            return;
        }
        Ticket parentTicket = ticketValidator.ensureTicketExists(boardId, parentTicketId);
        ticketHelper.assignParent(ticket, parentTicket);
    }

    /**
     * Sets the drill details of a new DRILL ticket; a ticket of another type gets none.
     */
    private void setCreatedDrill(Ticket ticket, TicketDrillRequest drill) {
        if (drill == null) {
            return;
        }
        ticket.setDrill(ticketMapper.toDrill(drill));
    }

    /**
     * Applies the drill details an update sends to a DRILL ticket. The update keeps every ticket of its kind, so a
     * DRILL ticket already holds drill details and any other ticket holds none. The sent details replace the stored
     * ones as a whole, so a field they leave out is cleared; an update without drill details keeps the stored ones.
     */
    private void applyUpdatedDrill(Ticket ticket, TicketUpdateRequest request) {
        // Another type carries no drill details, and an update without them keeps the stored ones.
        if (ticket.getType() != TicketType.DRILL || request.drill() == null) {
            return;
        }
        ticketMapper.updateDrill(ticket.getDrill(), request.drill());
    }

    private void setCreatedExpiration(Ticket ticket, TicketExpirationRequest expiration) {
        // A ticket of another type sends no expiration details and gets none.
        if (expiration == null) {
            return;
        }
        ticket.setExpiration(ticketMapper.toExpiration(expiration));
    }

    private void applyUpdatedExpiration(Ticket ticket, TicketUpdateRequest request) {
        // Another type carries no expiration details.
        if (ticket.getType() != TicketType.EXPIRATION) {
            return;
        }
        ticketMapper.updateExpiration(ticket.getExpiration(), request.expiration());
    }

    /**
     * Names the playbook a new ticket is worked by; a ticket that names none gets no incident details for it.
     */
    private static void setIncidentPlaybook(Ticket ticket, UUID playbookId) {
        // A ticket without a playbook keeps its incident details as mapped.
        if (playbookId == null) {
            return;
        }
        // The mapper leaves the incident details out when the request carries no incident text.
        if (ticket.getIncident() == null) {
            ticket.setIncident(TicketIncident.builder().build());
        }
        ticket.getIncident().setPlaybookId(playbookId);
    }

    /**
     * Sets the playbook a full update names on an INCIDENT ticket, or none for null. Another ticket holds no
     * playbook and is left alone. Only a playbook that changes is checked to be a live playbook of the
     * organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    private void applyIncidentPlaybook(UUID organizationId, Ticket ticket, UUID playbookId) {
        // Another type is worked by no playbook; a drill names its own in its drill details.
        if (ticket.getType() != TicketType.INCIDENT) {
            return;
        }
        UUID storedPlaybookId = null;
        if (ticket.getIncident() != null) {
            storedPlaybookId = ticket.getIncident().getPlaybookId();
        }
        // The stored playbook stays as it is.
        if (Objects.equals(playbookId, storedPlaybookId)) {
            return;
        }
        ticketLinkValidator.ensurePlaybookLinkable(organizationId, playbookId);
        // The incident details are null while none of their fields is written.
        if (ticket.getIncident() == null) {
            ticket.setIncident(TicketIncident.builder().build());
        }
        ticket.getIncident().setPlaybookId(playbookId);
    }

    /**
     * Tells whether a ticket is an open incident urgent enough to alert its board members on
     * their phones: an {@link TicketType#INCIDENT} of priority {@link TicketPriority#P1} or
     * {@link TicketPriority#P2} that is not {@link TicketStatus#DONE}. A P3 incident waits for
     * the board like any other ticket.
     */
    private boolean isUrgentOpenIncident(TicketType type, TicketStatus status, TicketPriority priority) {
        return type == TicketType.INCIDENT
                && status != TicketStatus.DONE
                && (priority == TicketPriority.P1 || priority == TicketPriority.P2);
    }

    /**
     * Tells whether a full update sets a text field to another value; null clears it, and the same text sent
     * back changes nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    private static boolean changesText(String requested, String current) {
        return !Objects.equals(requested, current);
    }

    /**
     * Whether an update changes the scenario or the success criteria of a drill. Drill details sent for a ticket
     * that has none, or left out for one that has them, are refused by the drill rules, not here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private static boolean changesDrillText(TicketDrillRequest requested, TicketDrill current) {
        if (requested == null || current == null) {
            return false;
        }
        return !Objects.equals(requested.scenario(), current.getScenario())
                || !Objects.equals(requested.successCriteria(), current.getSuccessCriteria());
    }

    /**
     * Makes the stored mentions of an updated ticket equal to its description, unless an agent saved it.
     * An agent may not change the description, so its save must not remove mentions of targets it cannot
     * read or notify people in its name.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private void syncUpdatedDescriptionMentions(User user, UUID organizationId, Ticket ticket) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.TICKET_MENTIONS_SYNCING, ticket.getId());

        // The description is unchanged, so the stored mentions stay as they are.
        if (AgentValidator.isAgent(user)) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    TicketServiceLogConstant.TICKET_MENTIONS_SYNC_HANDLED, ticket.getId(), false);
            return;
        }

        mentionService.syncMentions(new MentionSyncCommand(organizationId, MentionEntityType.TICKET, ticket.getId(),
                user.getId(), ticket.getDescription(), List.of(), Set.of()));

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.TICKET_MENTIONS_SYNC_HANDLED, ticket.getId(), true);
    }

    /**
     * Announces the assignees a change added, so an agent among them starts on the ticket after the
     * commit when a person made the change. A user named twice is announced once. The agents among them
     * are told from the users the change just put on the ticket, so telling them reads nothing more.
     */
    private void publishAssigneesAdded(Ticket ticket, UUID organizationId, User actor, List<UUID> addedUserIds) {
        List<UUID> distinctIds = new ArrayList<>();
        for (UUID userId : addedUserIds) {
            if (!distinctIds.contains(userId)) {
                distinctIds.add(userId);
            }
        }
        Set<UUID> agentAssigneeIds = ticket.getAssignees().stream()
                .map(TicketAssignee::getUser)
                .filter(AgentValidator::isAgent)
                .map(User::getId)
                .collect(Collectors.toSet());
        List<UUID> addedAgentIds = distinctIds.stream()
                .filter(agentAssigneeIds::contains)
                .toList();
        applicationEventPublisher.publishEvent(new TicketAssigneesAddedEvent(organizationId, ticket.getId(),
                ticket.getKey(), ticket.getTitle(), distinctIds, addedAgentIds, actor.getId(), actor.getKind()));
    }

    /**
     * Publishes the urgent incident for the alert that goes out after the commit. The board name
     * is read here, inside the transaction that holds the board.
     */
    private void publishIncidentOpened(Ticket ticket, UUID organizationId, UUID actorId) {
        Board board = ticket.getBoard();
        applicationEventPublisher.publishEvent(new IncidentOpenedEvent(
                organizationId,
                board.getId(),
                board.getName(),
                ticket.getId(),
                ticket.getKey(),
                ticket.getTitle(),
                ticket.getPriority(),
                actorId));

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.INCIDENT_OPENED_PUBLISHED,
                ticket.getKey(), board.getId(), ticket.getPriority());
    }

    @Override
    @Transactional
    public TicketBulkMoveResponse bulkMoveTickets(User user, UUID organizationId, UUID boardId, TicketBulkMoveRequest request) {
        // Validate board exists.
        Board board = boardAccessService.verifyBoardAccess(
                organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

        // DELETE action is not allowed for bulk move.
        ticketValidator.ensureBulkMoveActionValid(request.action());

        // Load tickets by IDs — tickets may originate from different related boards
        // (visible via the includeAllBoards filter on the frontend).
        List<Ticket> tickets = ticketRepository.findAllById(request.ticketIds());
        ticketValidator.ensureAllTicketsFound(tickets, request.ticketIds());

        // Validate the user has contribute access to every distinct source board.
        tickets.stream()
                .map(t -> t.getBoard().getId())
                .distinct()
                .forEach(sourceBoardId -> boardAccessService.verifyBoardAccess(
                        organizationId, sourceBoardId, user.getId(), BoardMemberRole.MEMBER));

        // Resolve the target board if cross-board relocation is requested.
        Board targetBoard = null;
        if (request.targetBoardId() != null) {
            targetBoard = boardAccessService.verifyBoardAccess(
                    organizationId, request.targetBoardId(), user.getId(), BoardMemberRole.MEMBER);
        }

        // Effective board is the destination for all tickets.
        Board effectiveBoard = targetBoard != null ? targetBoard : board;
        UUID effectiveBoardId = effectiveBoard.getId();

        // When tickets originate from multiple boards, ensure targetBoard is set
        // so that the move applies cross-board field updates for tickets
        // not already on the effective board.
        boolean hasCrossBoardTickets = tickets.stream()
                .anyMatch(t -> !t.getBoard().getId().equals(effectiveBoardId));
        if (hasCrossBoardTickets && targetBoard == null) {
            targetBoard = board;
        }

        // Resolve targets based on the action.
        Backlog targetBacklog = null;
        Sprint targetSprint = null;

        switch (request.action()) {
            case MOVE_TO_BACKLOG -> targetBacklog = backlogValidator.ensureBacklogExistsByBoardId(effectiveBoardId);
            case MOVE_TO_SPRINT -> {
                ticketValidator.ensureTargetSprintProvided(request.targetSprintId(), boardId);
                targetSprint = sprintValidator.ensureSprintExists(request.targetSprintId());
                sprintValidator.ensureSprintBelongsToBoard(targetSprint, effectiveBoardId);
            }
            default -> { /* covered by DELETE guard above */ }
        }

        // The direct sub-tickets the caller leaves behind become top-level tickets on their own
        // board before the move, which then no longer finds them in the subtree it carries.
        if (Boolean.TRUE.equals(request.detachSubTickets())) {
            ticketHelper.detachSubTicketsFromBoardChanges(tickets, targetBoard);
        }

        List<String> milestoneClearedTicketKeys = ticketHelper.moveTickets(
                tickets, request.subTicketMode(), request.subTicketIds(),
                request.action(), targetBoard, targetSprint, targetBacklog, boardId);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.TICKETS_BULK_MOVED,
                tickets.size(), boardId);

        return new TicketBulkMoveResponse(tickets.size(), milestoneClearedTicketKeys);
    }

    @Override
    @Transactional
    public void syncTicketPercentage(User user, UUID organizationId, UUID ticketId, int percentage) {
        Ticket ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> {
                    // Log for observability before propagating the not-found error.
                    loggingService.error(
                            LOG_PREFIX,
                            LogLayer.SERVICE,
                            TicketExceptionLogConstant.TICKET_NOT_FOUND,
                            ticketId);
                    return new NotFoundException(
                            ExceptionDomainKazanError.NOT_TICKET_FOUND,
                            Map.of(TicketConstant.FIELD_TICKET_ID, ticketId));
                });

        // Same contribute rule as a ticket update, checked here so no caller can bypass it.
        boardAccessService.verifyBoardAccess(
                organizationId, ticket.getBoard().getId(), user.getId(), BoardMemberRole.MEMBER);

        ticket.setPercentage(percentage);
        ticketRepository.save(ticket);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.TICKET_PERCENTAGE_SYNCED, ticketId, percentage);
    }

    @Override
    @Transactional
    public void restoreTicket(User user, UUID organizationId, UUID boardId, UUID ticketId) {
        // Validate board exists and user has contribute access.
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);

        // Find ticket including deleted records.
        Ticket ticket = ticketRepository.findByIdWithDeleted(ticketId)
                .orElseThrow(() -> new NotFoundException(
                        ExceptionDomainKazanError.NOT_TICKET_FOUND,
                        Map.of(TicketConstant.FIELD_TICKET_ID, ticketId)));

        // Validate the ticket is actually deleted.
        ticketValidator.ensureTicketIsDeleted(ticket);

        // Validate ticket belongs to the specified board.
        if (!ticket.getBoard().getId().equals(boardId)) {
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_TICKET_BOARD_MISMATCH,
                    Map.of(TicketConstant.FIELD_TICKET_ID, ticketId,
                            TicketConstant.FIELD_BOARD_ID, boardId));
        }

        // Restore the ticket and all its cascade-deleted children recursively.
        restoreTicketWithChildren(ticketId);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.TICKET_RESTORED, ticketId);
    }

    /**
     * Restores a ticket and all its cascade-deleted children:
     * comments, assignees, reviewers, ticket-labels, and sub-tickets recursively.
     */
    private void restoreTicketWithChildren(UUID ticketId) {
        // Restore the ticket itself.
        ticketRepository.restoreById(ticketId);

        // Restore all cascade-deleted children.
        int restoredComments = commentRepository.restoreAllByTicketId(ticketId);
        int restoredAssignees = ticketAssigneeRepository.restoreAllByTicketId(ticketId);
        int restoredReviewers = ticketReviewerRepository.restoreAllByTicketId(ticketId);
        int restoredLabels = ticketLabelRepository.restoreAllByTicketId(ticketId);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketServiceLogConstant.TICKET_CHILDREN_RESTORED,
                ticketId, restoredComments, restoredAssignees, restoredReviewers, restoredLabels);

        // Restore sub-tickets recursively.
        List<Ticket> deletedSubTickets = ticketRepository.findDeletedByParentTicketId(ticketId);
        if (!deletedSubTickets.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    TicketServiceLogConstant.TICKET_SUB_TICKETS_RESTORED,
                    deletedSubTickets.size(), ticketId);

            for (Ticket subTicket : deletedSubTickets) {
                restoreTicketWithChildren(subTicket.getId());
            }
        }
    }

    /**
     * Sets the control link a full update sends, or none for null. Only a control that changes is checked to be
     * a control of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    private void applyControlLink(UUID organizationId, Ticket ticket, UUID controlId) {
        // The stored control stays as it is.
        if (Objects.equals(controlId, ticket.getControlId())) {
            return;
        }
        // Refuse a control that is unknown, deleted or of another organization before it is stored; none
        // passes.
        ticketLinkValidator.ensureControlLinkable(organizationId, controlId);
        ticket.setControlId(controlId);
    }

    /**
     * Sets the vulnerability link a full update sends, or none for null. Only a vulnerability that changes is
     * checked to be a live vulnerability of the organization. Several tickets may fix the same vulnerability.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    private void applyVulnerabilityLink(UUID organizationId, Ticket ticket, UUID vulnerabilityId) {
        // The stored vulnerability stays as it is.
        if (Objects.equals(vulnerabilityId, ticket.getVulnerabilityId())) {
            return;
        }
        // Refuse a vulnerability that is unknown, deleted or of another organization before it is stored; none
        // passes.
        ticketLinkValidator.ensureVulnerabilityLinkable(organizationId, vulnerabilityId);
        ticket.setVulnerabilityId(vulnerabilityId);
    }

    /**
     * Loads a milestone for attachment to a ticket on ticketBoard. A milestone on
     * a board the user is not a member of is reported as not found, so its
     * existence does not leak; it must also live on a board related to ticketBoard.
     */
    private Milestone resolveLinkableMilestone(User user, UUID organizationId, UUID milestoneId, Board ticketBoard) {
        Milestone milestone = milestoneValidator.ensureMilestoneExistsOnBoards(
                milestoneId, boardMemberQueryService.getMemberBoardIds(user.getId(), organizationId));
        milestoneValidator.ensureMilestoneLinkableToBoard(milestone, ticketBoard);
        return milestone;
    }

    /**
     * Gives the ticket newOrder and shifts the board's tickets between its old and new order by
     * one, so every other ticket keeps its relative position and no two tickets share a slot.
     * The shift is board-wide because sprint and backlog lists of a board share one order.
     *
     * The caller saves the ticket: {@link #updateOrder} saves it directly, {@link #moveTicket}
     * flushes it after the relocation and reads it again. The caller also ensures newOrder differs
     * from the current order.
     */
    private void applyDisplayOrder(UUID boardId, Ticket ticket, int newOrder) {
        int oldOrder = ticket.getDisplayOrder();
        if (newOrder < oldOrder) {
            ticketRepository.shiftDisplayOrderUp(boardId, newOrder, oldOrder, ticket.getId());
        } else {
            ticketRepository.shiftDisplayOrderDown(boardId, oldOrder, newOrder, ticket.getId());
        }
        ticket.setDisplayOrder(newOrder);
    }
}
