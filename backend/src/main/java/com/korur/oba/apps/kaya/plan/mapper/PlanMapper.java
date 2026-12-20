package com.korur.oba.apps.kaya.plan.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.plan.dto.request.AgentPlanReviewDecisionRequest;
import com.korur.oba.apps.kaya.plan.dto.request.PlanFeedbackRequest;
import com.korur.oba.apps.kaya.plan.dto.response.AgentPlanReviewDecisionResponse;
import com.korur.oba.apps.kaya.plan.dto.response.AgentPlanReviewResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanDetailResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackAckResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackDeliveryResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFiltersResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanListResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVersionContentResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVersionDiffResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.AgentPlanReviewTicketResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanHandoffResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanSessionResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanVersionSummaryResponse;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.entity.PlanFeedback;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.AgentPlanReviewDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.repository.entity.Repository;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Maps plans, their versions and their feedback to responses. The plan keeps plain ids of other
 * domains. A row of the plans list names its repository, pack, user and ticket, which this mapper reads
 * through {@link RepositoryQueryService}, {@link PackQueryService}, {@link KayaUserQueryService} and
 * {@link AgentTicketReader} once per page. The other responses get the names and the Claude Code ids of the
 * plan's sessions from the caller.
 *
 * Each field is set by name, so a reader sees every value a client receives.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class PlanMapper {

    private final RepositoryQueryService repositoryQueryService;
    private final PackQueryService packQueryService;
    private final KayaUserQueryService kayaUserQueryService;
    // Names the ticket of an agent plan, which lives in the ticket app.
    private final AgentTicketReader agentTicketReader;

    public PlanReferenceResponse toReferenceResponse(UUID id, String name) {
        // A repository or a pack has no kind; only a user reference says whether it names a person or an agent
        return PlanReferenceResponse.builder()
                .id(id)
                .name(name)
                .userKind(null)
                .build();
    }

    /**
     * A reference to a user or reviewer of a plan, with its {@link UserKind}, so the plan pages can mark agents.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param id       the user
     * @param name     the display name; null when no longer known
     * @param userKind whether the user is a person or an agent; null when no longer known
     * @return the reference
     */
    public PlanReferenceResponse toUserReferenceResponse(UUID id, String name, UserKind userKind) {
        return PlanReferenceResponse.builder()
                .id(id)
                .name(name)
                .userKind(userKind)
                .build();
    }

    /**
     * Purpose:
     * Maps a page of plans to the rows of the plans list, in the page's order. Each row names its repository,
     * pack and user with their display names and, for an agent plan, the key and board of its ticket.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.kaya.plan.service.impl.PlanQueryServiceImpl#listPlans}. The names of the whole
     * page are read in one lookup per kind, however many plans it holds.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param plans the plans of one organization's page, in the order to keep
     * @return one row per plan, in the same order
     */
    public List<PlanListResponse> toListResponses(List<Plan> plans) {
        // The organization of the page; every plan of one page belongs to it
        UUID organizationId = selectOrganizationId(plans);

        // The names of the repositories and packs the page names, one lookup each
        Map<UUID, String> repositoryNames = findRepositoryNames(organizationId, selectRepositoryIds(plans));
        Map<UUID, String> packNames = findPackNames(organizationId, selectPackIds(plans));

        // The users of the page with their display names and whether each is a person or an agent
        Set<UUID> userIds = selectUserIds(plans);
        Map<UUID, String> userNames = kayaUserQueryService.getDisplayNames(organizationId, userIds);
        Map<UUID, UserKind> userKinds = kayaUserQueryService.getKinds(userIds);

        // The tickets of the page's agent plans, deleted ones included, so each row names its ticket by key and board
        Map<UUID, AgentTicketView> ticketsById = agentTicketReader.findAllByIds(organizationId,
                selectAgentPlanTickets(plans));

        // One row per plan, in the page's order
        return buildListRows(plans, repositoryNames, packNames, userNames, userKinds, ticketsById);
    }

    public PlanDetailResponse toDetailResponse(Plan plan, PlanReferenceResponse repository, PlanReferenceResponse pack,
            PlanReferenceResponse user, PlanSessionResponse latestSession, List<PlanVersionSummaryResponse> versions,
            List<PlanFeedbackResponse> feedback, List<PlanHandoffResponse> handoffs, String planningHandoffPath,
            boolean canApprove, AgentTicketView ticket, List<AgentChatInputRef> chatInputs) {
        // The key and board of an agent plan's ticket; other plans, and a ticket row removed since, name none
        String ticketKey = selectTicketKey(ticket);
        UUID ticketBoardId = selectTicketBoard(ticket);

        return PlanDetailResponse.builder()
                .id(plan.getId())
                .kind(plan.getKind())
                .title(plan.getTitle())
                .path(plan.getPath())
                .ticketId(plan.getTicketId())
                .ticketKey(ticketKey)
                .ticketBoardId(ticketBoardId)
                .repository(repository)
                .pack(pack)
                .user(user)
                .reviewState(plan.getReviewState())
                .latestVersionNumber(plan.getLatestVersionNumber())
                .openFeedbackCount(plan.getOpenFeedbackCount())
                .lastChangedAt(plan.getLastChangedAt())
                .feature(plan.getFeature())
                .latestSession(latestSession)
                .versions(versions)
                .feedback(feedback)
                .handoffs(handoffs)
                .planningHandoffPath(planningHandoffPath)
                .canApprove(canApprove)
                .chatInputs(chatInputs)
                .build();
    }

    public PlanSessionResponse toSessionResponse(Session session) {
        return PlanSessionResponse.builder()
                .sessionId(session.getSessionId())
                .title(session.getTitle())
                .ended(session.isEnded())
                .branch(session.getBranch())
                .build();
    }

    public PlanVersionSummaryResponse toVersionSummaryResponse(PlanVersion version, String sessionId) {
        return PlanVersionSummaryResponse.builder()
                .number(version.getNumber())
                .source(version.getSource())
                .sessionId(sessionId)
                .capturedAt(version.getCapturedAt())
                .lineCount(version.getLineCount())
                .build();
    }

    public PlanVersionContentResponse toVersionContentResponse(PlanVersion version) {
        return PlanVersionContentResponse.builder()
                .number(version.getNumber())
                .content(version.getContent())
                .build();
    }

    public PlanVersionDiffResponse toVersionDiffResponse(int number, String diff) {
        return PlanVersionDiffResponse.builder()
                .number(number)
                .diff(diff)
                .build();
    }

    public PlanFeedbackResponse toFeedbackResponse(PlanFeedback feedback, int versionNumber,
            PlanReferenceResponse reviewer) {
        return PlanFeedbackResponse.builder()
                .id(feedback.getId())
                .versionNumber(versionNumber)
                .reviewer(reviewer)
                .decision(feedback.getDecision())
                .comment(feedback.getComment())
                .lineStart(feedback.getLineStart())
                .lineEnd(feedback.getLineEnd())
                .quote(feedback.getQuote())
                .createdAt(feedback.getCreatedAt())
                .deliveredAt(feedback.getDeliveredAt())
                .deliveredSessionId(feedback.getDeliveredSessionId())
                .build();
    }

    /**
     * The feedback for a reader who may not read the plan user's sessions: everything the reviewer wrote and when
     * it was delivered, without the session that received it.
     */
    public PlanFeedbackResponse toFeedbackResponseWithoutDelivery(PlanFeedbackResponse feedback) {
        // The receiving session stays out: it names a session of the plan's user the reader may not read
        return PlanFeedbackResponse.builder()
                .id(feedback.id())
                .versionNumber(feedback.versionNumber())
                .reviewer(feedback.reviewer())
                .decision(feedback.decision())
                .comment(feedback.comment())
                .lineStart(feedback.lineStart())
                .lineEnd(feedback.lineEnd())
                .quote(feedback.quote())
                .createdAt(feedback.createdAt())
                .deliveredAt(feedback.deliveredAt())
                .deliveredSessionId(null)
                .build();
    }

    public PlanFeedback toFeedbackEntity(UUID planId, UUID versionId, UUID reviewerId, PlanFeedbackRequest request) {
        return PlanFeedback.builder()
                .planId(planId)
                .versionId(versionId)
                .reviewerId(reviewerId)
                .decision(request.decision())
                .comment(request.comment())
                .lineStart(request.lineStart())
                .lineEnd(request.lineEnd())
                .quote(request.quote())
                .build();
    }

    public PlanHandoffResponse toHandoffResponse(SessionHandoffResponse handoff, Integer unitNumber) {
        return PlanHandoffResponse.builder()
                .path(handoff.path())
                .status(handoff.status())
                .unitNumber(unitNumber)
                .content(handoff.content())
                .build();
    }

    public PlanFiltersResponse toFiltersResponse(List<PlanReferenceResponse> repositories,
            List<PlanReferenceResponse> packs, List<PlanReferenceResponse> users) {
        return PlanFiltersResponse.builder()
                .repositories(repositories)
                .packs(packs)
                .users(users)
                .build();
    }

    /**
     * The feedback as the CLI injects it into a session. The plan gives the kind, path and latest
     * version; the feedback gives everything the reviewer wrote.
     */
    public PlanFeedbackDeliveryResponse toDeliveryResponse(PlanFeedback feedback, Plan plan, String planUrl,
            int versionNumber, String sessionId, String reviewerName) {
        return PlanFeedbackDeliveryResponse.builder()
                .id(feedback.getId())
                .planId(plan.getId())
                .planUrl(planUrl)
                .kind(plan.getKind())
                .path(plan.getPath())
                .versionNumber(versionNumber)
                .latestVersionNumber(plan.getLatestVersionNumber())
                .sessionId(sessionId)
                .reviewerName(reviewerName)
                .decision(feedback.getDecision())
                .comment(feedback.getComment())
                .lineStart(feedback.getLineStart())
                .lineEnd(feedback.getLineEnd())
                .quote(feedback.getQuote())
                .createdAt(feedback.getCreatedAt())
                .build();
    }

    public PlanFeedbackAckResponse toAckResponse(String sessionId, int acknowledged) {
        return PlanFeedbackAckResponse.builder()
                .sessionId(sessionId)
                .acknowledged(acknowledged)
                .build();
    }

    /** A plan a session wrote, as the session's CLI shows it while the session waits for the verdict. */
    public PlanVerdictResponse toVerdictResponse(Plan plan, String planUrl) {
        return PlanVerdictResponse.builder()
                .planId(plan.getId())
                .kind(plan.getKind())
                .planUrl(planUrl)
                .latestVersionNumber(plan.getLatestVersionNumber())
                .reviewState(plan.getReviewState())
                .build();
    }

    /**
     * The approval the plan's own user gave in the terminal of the session that wrote the plan. It counts
     * as delivered to that session at once: the session gave it, so the CLI never hands it back.
     */
    public PlanFeedback toSessionApprovalEntity(UUID planId, UUID versionId, UUID reviewerId, Instant deliveredAt,
            String deliveredSessionId) {
        return PlanFeedback.builder()
                .planId(planId)
                .versionId(versionId)
                .reviewerId(reviewerId)
                .decision(PlanFeedbackDecision.APPROVE)
                .deliveredAt(deliveredAt)
                .deliveredSessionId(deliveredSessionId)
                .build();
    }

    /**
     * A version of an {@link com.korur.oba.apps.kaya.plan.enums.PlanKind#AGENT} plan as the reviewer agent reads it,
     * with the ticket it was written for and the repository it changes, which the caller resolves.
     */
    public AgentPlanReviewResponse toAgentPlanReviewResponse(Plan plan, PlanVersion version, boolean latest,
            AgentTicketView ticket, String repository) {
        // The ticket the plan was written for; a ticket removed since names none
        AgentPlanReviewTicketResponse reviewTicket = buildReviewTicket(ticket);

        return AgentPlanReviewResponse.builder()
                .planId(plan.getId())
                .versionId(version.getId())
                .latest(latest)
                .reviewState(plan.getReviewState())
                .ticket(reviewTicket)
                .repository(repository)
                .content(version.getContent())
                .build();
    }

    public AgentPlanReviewTicketResponse toAgentPlanReviewTicketResponse(AgentTicketView ticket) {
        return AgentPlanReviewTicketResponse.builder()
                .key(ticket.key())
                .title(ticket.title())
                .description(ticket.description())
                .build();
    }

    /**
     * The reviewer agent's verdict as the feedback a person gives on a version, so the plan's own checks and
     * storage apply to it unchanged. Each {@link AgentPlanReviewDecision} has the
     * {@link com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision} of the same name. A blank comment becomes
     * none, so an approval without words is stored like a person's and a request for changes without words is
     * refused like a person's. The verdict speaks about the whole version, so it names no lines and quotes nothing.
     */
    public PlanFeedbackRequest toFeedbackRequest(AgentPlanReviewDecisionRequest request, int versionNumber) {
        // The person's decision of the same name as the agent's verdict
        PlanFeedbackDecision decision = selectFeedbackDecision(request.decision());

        // A comment as the plan stores it: stripped, and none when it is missing or blank
        String comment = TextUtil.blankToNull(request.comment());

        return PlanFeedbackRequest.builder()
                .versionNumber(versionNumber)
                .decision(decision)
                .comment(comment)
                .lineStart(null)
                .lineEnd(null)
                .quote(null)
                .build();
    }

    /** The reviewer agent's verdict as stored: the feedback on the version, with the verdict the agent gave. */
    public AgentPlanReviewDecisionResponse toAgentPlanReviewDecisionResponse(PlanFeedback feedback,
            AgentPlanReviewDecision decision) {
        return AgentPlanReviewDecisionResponse.builder()
                .planId(feedback.getPlanId())
                .versionId(feedback.getVersionId())
                .decision(decision)
                .feedbackId(feedback.getId())
                .build();
    }

    private UUID selectOrganizationId(List<Plan> plans) {
        // An empty page names no organization; its lookups then have no ids and ask nothing
        if (plans.isEmpty()) {
            return null;
        }
        return plans.getFirst().getOrganizationId();
    }

    private Set<UUID> selectRepositoryIds(List<Plan> plans) {
        Set<UUID> repositoryIds = new HashSet<>();
        // Every plan belongs to a repository; plans of the same repository name it once
        for (Plan plan : plans) {
            repositoryIds.add(plan.getRepositoryId());
        }
        return repositoryIds;
    }

    private Set<UUID> selectPackIds(List<Plan> plans) {
        Set<UUID> packIds = new HashSet<>();
        // Only a spec about a pack names one; the other plans leave the pack empty
        for (Plan plan : plans) {
            if (plan.getPackId() != null) {
                packIds.add(plan.getPackId());
            }
        }
        return packIds;
    }

    private Set<UUID> selectUserIds(List<Plan> plans) {
        Set<UUID> userIds = new HashSet<>();
        // The user of each plan's latest version, each user once
        for (Plan plan : plans) {
            if (plan.getUserId() != null) {
                userIds.add(plan.getUserId());
            }
        }
        return userIds;
    }

    private Set<UUID> selectAgentPlanTickets(List<Plan> plans) {
        Set<UUID> ticketIds = new HashSet<>();
        // Only an agent plan has a ticket; the other kinds leave the ticket id empty
        for (Plan plan : plans) {
            if (plan.getTicketId() != null) {
                ticketIds.add(plan.getTicketId());
            }
        }
        return ticketIds;
    }

    private Map<UUID, String> findRepositoryNames(UUID organizationId, Set<UUID> repositoryIds) {
        Map<UUID, String> repositoryNames = new HashMap<>();
        // The repositories of the organization among the ids, read in one query
        for (Repository repository : repositoryQueryService.getEntitiesByIds(organizationId, repositoryIds)) {
            repositoryNames.put(repository.getId(), repository.getName());
        }
        return repositoryNames;
    }

    private Map<UUID, String> findPackNames(UUID organizationId, Set<UUID> packIds) {
        Map<UUID, String> packNames = new HashMap<>();
        // The packs of the organization among the ids, read in one query
        for (Pack pack : packQueryService.getEntitiesByIds(organizationId, packIds)) {
            packNames.put(pack.getId(), pack.getName());
        }
        return packNames;
    }

    private List<PlanListResponse> buildListRows(List<Plan> plans, Map<UUID, String> repositoryNames,
            Map<UUID, String> packNames, Map<UUID, String> userNames, Map<UUID, UserKind> userKinds,
            Map<UUID, AgentTicketView> ticketsById) {
        List<PlanListResponse> rows = new ArrayList<>();
        // One row per plan, with the names and the ticket read for the page
        for (Plan plan : plans) {
            PlanReferenceResponse repository = buildReference(plan.getRepositoryId(), repositoryNames);
            PlanReferenceResponse pack = buildReference(plan.getPackId(), packNames);
            PlanReferenceResponse user = buildUserReference(plan.getUserId(), userNames, userKinds);
            AgentTicketView ticket = selectPlanTicket(plan, ticketsById);
            rows.add(buildListRow(plan, repository, pack, user, ticket));
        }
        return rows;
    }

    private PlanListResponse buildListRow(Plan plan, PlanReferenceResponse repository, PlanReferenceResponse pack,
            PlanReferenceResponse user, AgentTicketView ticket) {
        // The key and board of an agent plan's ticket; other plans, and a ticket row removed since, name none
        String ticketKey = selectTicketKey(ticket);
        UUID ticketBoardId = selectTicketBoard(ticket);

        return PlanListResponse.builder()
                .id(plan.getId())
                .kind(plan.getKind())
                .title(plan.getTitle())
                .path(plan.getPath())
                .ticketId(plan.getTicketId())
                .ticketKey(ticketKey)
                .ticketBoardId(ticketBoardId)
                .repository(repository)
                .pack(pack)
                .user(user)
                .reviewState(plan.getReviewState())
                .latestVersionNumber(plan.getLatestVersionNumber())
                .openFeedbackCount(plan.getOpenFeedbackCount())
                .lastChangedAt(plan.getLastChangedAt())
                .build();
    }

    private PlanReferenceResponse buildReference(UUID id, Map<UUID, String> names) {
        // A plan without a pack names none
        if (id == null) {
            return null;
        }
        return toReferenceResponse(id, names.get(id));
    }

    private PlanReferenceResponse buildUserReference(UUID id, Map<UUID, String> names, Map<UUID, UserKind> kinds) {
        // Without a user the plan names nobody
        if (id == null) {
            return null;
        }
        return toUserReferenceResponse(id, names.get(id), kinds.get(id));
    }

    private AgentTicketView selectPlanTicket(Plan plan, Map<UUID, AgentTicketView> ticketsById) {
        // A plan without a ticket names none; the map read for the page may refuse a null key
        if (plan.getTicketId() == null) {
            return null;
        }
        return ticketsById.get(plan.getTicketId());
    }

    private String selectTicketKey(AgentTicketView ticket) {
        // A plan without a ticket, or with a ticket row removed since, names no key
        if (ticket == null) {
            return null;
        }
        return ticket.key();
    }

    private UUID selectTicketBoard(AgentTicketView ticket) {
        // A plan without a ticket, or with a ticket row removed since, names no board
        if (ticket == null) {
            return null;
        }
        return ticket.boardId();
    }

    private AgentPlanReviewTicketResponse buildReviewTicket(AgentTicketView ticket) {
        // A ticket removed since the plan was written names none
        if (ticket == null) {
            return null;
        }
        return toAgentPlanReviewTicketResponse(ticket);
    }

    private PlanFeedbackDecision selectFeedbackDecision(AgentPlanReviewDecision decision) {
        // A request without a verdict stays without one, so the plan's own checks refuse it
        if (decision == null) {
            return null;
        }
        // Each verdict decides the version the way a person's decision of the same name does
        return switch (decision) {
            case APPROVE -> PlanFeedbackDecision.APPROVE;
            case REQUEST_CHANGES -> PlanFeedbackDecision.REQUEST_CHANGES;
        };
    }
}
