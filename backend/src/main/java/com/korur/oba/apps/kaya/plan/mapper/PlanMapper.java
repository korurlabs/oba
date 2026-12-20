package com.korur.oba.apps.kaya.plan.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.kaya.agentwork.service.AgentChatInputQueryService;
import com.korur.oba.apps.kaya.identity.helper.UserDisplayNameHelper;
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
import com.korur.oba.apps.kaya.plan.helper.PlanHandoffHelper;
import com.korur.oba.apps.kaya.repository.entity.Repository;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.kaya.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Purpose:
 * Maps plans, their versions and their feedback to responses, field by field, so a reader sees every value a
 * client receives.
 *
 * Bigger picture:
 * The plan keeps plain ids of other domains. This mapper names them itself: repositories through
 * {@link RepositoryQueryService}, packs through {@link PackQueryService}, users and reviewers with whether each
 * is a person or an agent through {@link KayaUserQueryService}, an agent plan's ticket through
 * {@link AgentTicketReader}, what people asked of its agent through {@link AgentChatInputQueryService}, and the
 * plan's sessions and feature handoffs through {@link SessionQueryService}, once per page or plan. Only the
 * plan's own versions and feedback come from the caller: the plan query service that reads them uses this
 * mapper, so this mapper cannot read them back through it. Which sessions the reader may read and whether the
 * reader may approve are access decisions that service makes and passes in.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class PlanMapper {

    // Filter options by name, unknown names last, then by id, so the order stays the same between reads.
    private static final Comparator<PlanReferenceResponse> BY_NAME_THEN_ID = Comparator
            .comparing(PlanReferenceResponse::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
            .thenComparing(PlanReferenceResponse::id);

    private final RepositoryQueryService repositoryQueryService;
    private final PackQueryService packQueryService;
    private final KayaUserQueryService kayaUserQueryService;
    // Names the ticket of an agent plan, which lives in the ticket app.
    private final AgentTicketReader agentTicketReader;
    // Reads what people asked of the agent about an agent plan's ticket, kept by agent work.
    private final AgentChatInputQueryService agentChatInputQueryService;
    // Reads the plan's sessions and the handoffs of its feature, as far as the reader may read them.
    private final SessionQueryService sessionQueryService;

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

        // The users of the page with their display names and whether each is a person or an agent; a person who
        // left keeps both, since the plan they wrote stays theirs
        Set<UUID> userIds = selectUserIds(plans);
        Map<UUID, String> userNames = kayaUserQueryService.getDisplayNamesIncludingDeleted(organizationId, userIds);
        Map<UUID, UserKind> userKinds = kayaUserQueryService.getKinds(userIds);

        // The tickets of the page's agent plans, deleted ones included, so each row names its ticket by key and board
        Map<UUID, AgentTicketView> ticketsById = agentTicketReader.findAllByIds(organizationId,
                selectAgentPlanTickets(plans));

        // One row per plan, in the page's order
        return buildListRows(plans, repositoryNames, packNames, userNames, userKinds, ticketsById);
    }

    /**
     * Purpose:
     * Maps one plan to its page: the plan with its repository, pack and user by name, an agent plan's ticket and
     * what people asked of its agent, its versions, its feedback and the handoffs of its feature. A session is
     * named only when the reader may read it.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.kaya.plan.service.impl.PlanQueryServiceImpl#getPlan}, which finds the plan
     * readable first. The versions and feedback come from the plan's own repositories: the plan query service
     * reads them and uses this mapper, so this mapper cannot read them back through it. The reader and whether
     * the reader may approve are the access decisions that service makes. Everything else is read here, once for
     * the plan.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param plan       the plan whose page is shown
     * @param versions   the plan's versions, oldest first
     * @param feedback   the plan's feedback, oldest first
     * @param reader     whose sessions the caller may read
     * @param canApprove whether the caller may approve the plan's latest version
     * @return the plan's page as the caller may see it
     */
    public PlanDetailResponse toDetailResponse(Plan plan, List<PlanVersion> versions, List<PlanFeedback> feedback,
            SessionReaderInternal reader, boolean canApprove) {
        // The repository by name, read by id so the name matches the one the plan was filed under
        Repository repository = repositoryQueryService.getEntityById(plan.getOrganizationId(), plan.getRepositoryId());
        PlanReferenceResponse repositoryReference = PlanReferenceResponse.builder()
                .id(plan.getRepositoryId())
                .name(repository.getName())
                .userKind(null)
                .build();

        // The pack by name; only a spec about a pack names one
        PlanReferenceResponse pack = findPack(plan);

        // The plan's user and its reviewers with their display names and whether each is a person or an agent; a
        // person who left keeps both, since the plan and the feedback stay theirs
        Set<UUID> userIds = selectReviewerIds(feedback);
        userIds.add(plan.getUserId());
        Map<UUID, String> userNames = kayaUserQueryService.getDisplayNamesIncludingDeleted(plan.getOrganizationId(),
                userIds);
        Map<UUID, UserKind> userKinds = kayaUserQueryService.getKinds(userIds);
        PlanReferenceResponse user = PlanReferenceResponse.builder()
                .id(plan.getUserId())
                .name(userNames.get(plan.getUserId()))
                .userKind(userKinds.get(plan.getUserId()))
                .build();

        // An agent plan's ticket, deleted ones included, and what people asked of its agent about it
        AgentTicketView ticket = findTicket(plan);
        List<AgentChatInputRef> chatInputs = findChatInputs(plan);

        // The plan stays visible to the whole team, but its sessions only to whoever may read them
        Map<UUID, Session> readableSessions = findReadableSessions(plan, versions, reader);
        List<SessionHandoffResponse> handoffs = findFeatureHandoffs(plan, reader);

        // Feedback is delivered only to sessions of the plan's user, so the receiving session is named only
        // to a reader of that user's sessions
        boolean showsDeliveredSession = reader.canRead(plan.getUserId());
        Map<UUID, Integer> versionNumbers = selectVersionNumbers(versions);

        return PlanDetailResponse.builder()
                .id(plan.getId())
                .kind(plan.getKind())
                .title(plan.getTitle())
                .path(plan.getPath())
                .ticketId(plan.getTicketId())
                .ticketKey(selectTicketKey(ticket))
                .ticketBoardId(selectTicketBoard(ticket))
                .repository(repositoryReference)
                .pack(pack)
                .user(user)
                .reviewState(plan.getReviewState())
                .latestVersionNumber(plan.getLatestVersionNumber())
                .openFeedbackCount(plan.getOpenFeedbackCount())
                .lastChangedAt(plan.getLastChangedAt())
                .feature(plan.getFeature())
                .latestSession(buildLatestSession(plan, readableSessions))
                .versions(buildVersionSummaries(versions, readableSessions))
                .feedback(buildFeedbackRows(feedback, versionNumbers, userNames, userKinds, showsDeliveredSession))
                .handoffs(buildHandoffs(handoffs))
                .planningHandoffPath(PlanHandoffHelper.selectPlanningHandoffPath(plan, handoffs))
                .canApprove(canApprove)
                .chatInputs(chatInputs)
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

    /**
     * Purpose:
     * Maps feedback a reviewer just gave to the item the plan page shows, with the version it was given on and
     * the reviewer by name and kind.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.kaya.plan.service.impl.PlanServiceImpl#giveFeedback} once the feedback
     * is stored. The reviewer is read here; the version comes from the plan's own repository, which the plan
     * service has just read to check the feedback against it.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param feedback the stored feedback
     * @param version  the version the feedback was given on
     * @return the feedback as the plan page shows it
     */
    public PlanFeedbackResponse toFeedbackResponse(PlanFeedback feedback, PlanVersion version) {
        // The reviewer by display name, and whether a person or an agent gave the feedback
        User reviewer = kayaUserQueryService.getEntityById(feedback.getReviewerId());
        PlanReferenceResponse reviewerReference = PlanReferenceResponse.builder()
                .id(reviewer.getId())
                .name(UserDisplayNameHelper.displayNameOf(reviewer))
                .userKind(reviewer.getKind())
                .build();

        return PlanFeedbackResponse.builder()
                .id(feedback.getId())
                .versionNumber(version.getNumber())
                .reviewer(reviewerReference)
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
     * Purpose:
     * Maps every feedback item of a plan, oldest first, with its version number, the reviewer by name and kind,
     * and the session that received it.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.kaya.plan.service.impl.PlanQueryServiceImpl#getFeedback} for the plan of
     * an agent's ticket, which agent work shows with each version. No reader is involved there, so the receiving
     * session is always named. The reviewers of the whole plan are read in one lookup; the versions and feedback
     * come from the plan's own repositories, which the plan query service reads and this mapper cannot reach
     * without a bean cycle.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param plan     the plan, which names the organization of its reviewers
     * @param versions the plan's versions
     * @param feedback the plan's feedback, oldest first
     * @return one item per feedback, in the same order
     */
    public List<PlanFeedbackResponse> toFeedbackResponses(Plan plan, List<PlanVersion> versions,
            List<PlanFeedback> feedback) {
        // The reviewers with their display names and whether each is a person or an agent, one lookup each; a
        // reviewer who left keeps both, since the feedback stays theirs
        Set<UUID> reviewerIds = selectReviewerIds(feedback);
        Map<UUID, String> reviewerNames = kayaUserQueryService.getDisplayNamesIncludingDeleted(
                plan.getOrganizationId(), reviewerIds);
        Map<UUID, UserKind> reviewerKinds = kayaUserQueryService.getKinds(reviewerIds);

        // The version number of each feedback item
        Map<UUID, Integer> versionNumbers = selectVersionNumbers(versions);

        // One item per feedback, each with the session that received it
        return buildFeedbackRows(feedback, versionNumbers, reviewerNames, reviewerKinds, true);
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

    /**
     * Purpose:
     * Maps the plans the list shows a reader to the options of its filters: their repositories, packs and users,
     * each by name and sorted by it, and each user with whether it is a person or an agent.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.kaya.plan.service.impl.PlanQueryServiceImpl#getFilters} with the plans
     * the reader may see, so a plan the reader may not see offers none of its options. The names are read in one
     * lookup per kind.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param plans the plans of one organization the list shows the reader
     * @return the options, each list sorted by name with unknown names last, then by id
     */
    public PlanFiltersResponse toFiltersResponse(List<Plan> plans) {
        // The organization of the plans; every plan of the list belongs to it
        UUID organizationId = selectOrganizationId(plans);

        // The repositories and packs the plans name, one lookup each
        Set<UUID> repositoryIds = selectRepositoryIds(plans);
        Set<UUID> packIds = selectPackIds(plans);
        Map<UUID, String> repositoryNames = findRepositoryNames(organizationId, repositoryIds);
        Map<UUID, String> packNames = findPackNames(organizationId, packIds);

        // The users of the plans with their display names and whether each is a person or an agent; a person who
        // left stays an option, by name, as long as a plan of theirs is listed
        Set<UUID> userIds = selectUserIds(plans);
        Map<UUID, String> userNames = kayaUserQueryService.getDisplayNamesIncludingDeleted(organizationId, userIds);
        Map<UUID, UserKind> userKinds = kayaUserQueryService.getKinds(userIds);

        // A repository or a pack has no kind; only the users are marked as a person or an agent
        return PlanFiltersResponse.builder()
                .repositories(buildFilterOptions(repositoryIds, repositoryNames, Map.of()))
                .packs(buildFilterOptions(packIds, packNames, Map.of()))
                .users(buildFilterOptions(userIds, userNames, userKinds))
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

    private Set<UUID> selectReviewerIds(List<PlanFeedback> feedback) {
        Set<UUID> reviewerIds = new HashSet<>();
        // A plan has a handful of reviewers, each named once
        for (PlanFeedback item : feedback) {
            reviewerIds.add(item.getReviewerId());
        }
        return reviewerIds;
    }

    private Map<UUID, Integer> selectVersionNumbers(List<PlanVersion> versions) {
        Map<UUID, Integer> versionNumbers = new HashMap<>();
        // Feedback names its version by row id; the page shows the number
        for (PlanVersion version : versions) {
            versionNumbers.put(version.getId(), version.getNumber());
        }
        return versionNumbers;
    }

    private PlanReferenceResponse findPack(Plan plan) {
        // Only a spec about a pack names one; the other plans leave the pack empty
        if (plan.getPackId() == null) {
            return null;
        }
        Pack pack = packQueryService.getEntityById(plan.getOrganizationId(), plan.getPackId());
        return PlanReferenceResponse.builder()
                .id(plan.getPackId())
                .name(pack.getName())
                .userKind(null)
                .build();
    }

    private AgentTicketView findTicket(Plan plan) {
        // Only an agent plan has a ticket; the other kinds name none
        if (plan.getTicketId() == null) {
            return null;
        }
        // The read that still names a ticket deleted since; a ticket row removed since names none
        return agentTicketReader.findAllByIds(plan.getOrganizationId(), List.of(plan.getTicketId()))
                .get(plan.getTicketId());
    }

    private List<AgentChatInputRef> findChatInputs(Plan plan) {
        // Only an agent plan has a ticket; the other kinds have no input
        if (plan.getTicketId() == null) {
            return List.of();
        }
        // The newest inputs of active members, oldest first: the inputs the ticket's next plan run reads
        return agentChatInputQueryService.findNewestChatInputs(plan.getOrganizationId(), plan.getTicketId());
    }

    private Map<UUID, Session> findReadableSessions(Plan plan, List<PlanVersion> versions,
            SessionReaderInternal reader) {
        Set<UUID> sessionRowIds = new HashSet<>();
        // The sessions that wrote a version, and the session that wrote the latest one
        for (PlanVersion version : versions) {
            if (version.getSessionId() != null) {
                sessionRowIds.add(version.getSessionId());
            }
        }
        if (plan.getLatestSessionId() != null) {
            sessionRowIds.add(plan.getLatestSessionId());
        }
        Map<UUID, Session> readableSessions = new HashMap<>();
        // Keep each session the reader may read: below ADMIN their own and those of their agents
        for (Session session : sessionQueryService.findEntitiesByIds(plan.getOrganizationId(), sessionRowIds).values()) {
            if (reader.canRead(session.getUserId())) {
                readableSessions.put(session.getId(), session);
            }
        }
        return readableSessions;
    }

    private List<SessionHandoffResponse> findFeatureHandoffs(Plan plan, SessionReaderInternal reader) {
        // A plan without a feature has no handoffs
        if (plan.getFeature() == null) {
            return List.of();
        }
        // The newest snapshot of each handoff of the feature that a session the reader may read captured
        return sessionQueryService.findFeatureHandoffs(reader, plan.getOrganizationId(), plan.getRepositoryId(),
                plan.getFeature());
    }

    private PlanSessionResponse buildLatestSession(Plan plan, Map<UUID, Session> readableSessions) {
        // A plan whose latest session was deleted names none
        if (plan.getLatestSessionId() == null) {
            return null;
        }
        Session session = readableSessions.get(plan.getLatestSessionId());
        // A session the reader may not read stays unnamed
        if (session == null) {
            return null;
        }
        return PlanSessionResponse.builder()
                .sessionId(session.getSessionId())
                .title(session.getTitle())
                .ended(session.isEnded())
                .branch(session.getBranch())
                .build();
    }

    private List<PlanVersionSummaryResponse> buildVersionSummaries(List<PlanVersion> versions,
            Map<UUID, Session> readableSessions) {
        List<PlanVersionSummaryResponse> summaries = new ArrayList<>();
        // One summary per version, oldest first, without the content
        for (PlanVersion version : versions) {
            // The writing session is named only when it still exists and the reader may read it
            String sessionId = null;
            if (version.getSessionId() != null && readableSessions.containsKey(version.getSessionId())) {
                sessionId = readableSessions.get(version.getSessionId()).getSessionId();
            }
            summaries.add(PlanVersionSummaryResponse.builder()
                    .number(version.getNumber())
                    .source(version.getSource())
                    .sessionId(sessionId)
                    .capturedAt(version.getCapturedAt())
                    .lineCount(version.getLineCount())
                    .build());
        }
        return summaries;
    }

    private List<PlanFeedbackResponse> buildFeedbackRows(List<PlanFeedback> feedback,
            Map<UUID, Integer> versionNumbers, Map<UUID, String> userNames, Map<UUID, UserKind> userKinds,
            boolean showsDeliveredSession) {
        List<PlanFeedbackResponse> rows = new ArrayList<>();
        // One item per feedback, oldest first, with the reviewer by name and kind
        for (PlanFeedback item : feedback) {
            PlanReferenceResponse reviewer = PlanReferenceResponse.builder()
                    .id(item.getReviewerId())
                    .name(userNames.get(item.getReviewerId()))
                    .userKind(userKinds.get(item.getReviewerId()))
                    .build();
            // The receiving session names a session of the plan's user, which not every reader may read
            String deliveredSessionId = null;
            if (showsDeliveredSession) {
                deliveredSessionId = item.getDeliveredSessionId();
            }
            rows.add(PlanFeedbackResponse.builder()
                    .id(item.getId())
                    .versionNumber(versionNumbers.get(item.getVersionId()))
                    .reviewer(reviewer)
                    .decision(item.getDecision())
                    .comment(item.getComment())
                    .lineStart(item.getLineStart())
                    .lineEnd(item.getLineEnd())
                    .quote(item.getQuote())
                    .createdAt(item.getCreatedAt())
                    .deliveredAt(item.getDeliveredAt())
                    .deliveredSessionId(deliveredSessionId)
                    .build());
        }
        return rows;
    }

    private List<PlanHandoffResponse> buildHandoffs(List<SessionHandoffResponse> handoffs) {
        List<PlanHandoffResponse> rows = new ArrayList<>();
        // One row per handoff, with the unit of the spec it implements
        for (SessionHandoffResponse handoff : handoffs) {
            rows.add(PlanHandoffResponse.builder()
                    .path(handoff.path())
                    .status(handoff.status())
                    .unitNumber(PlanHandoffHelper.selectUnitNumber(handoff))
                    .content(handoff.content())
                    .build());
        }
        return rows;
    }

    private List<PlanReferenceResponse> buildFilterOptions(Set<UUID> ids, Map<UUID, String> names,
            Map<UUID, UserKind> kinds) {
        List<PlanReferenceResponse> options = new ArrayList<>();
        // One option per id, by name; an id no longer known keeps its place without a name
        for (UUID id : ids) {
            options.add(PlanReferenceResponse.builder()
                    .id(id)
                    .name(names.get(id))
                    .userKind(kinds.get(id))
                    .build());
        }
        // By name, unknown names last, then by id
        options.sort(BY_NAME_THEN_ID);
        return options;
    }

    private List<PlanListResponse> buildListRows(List<Plan> plans, Map<UUID, String> repositoryNames,
            Map<UUID, String> packNames, Map<UUID, String> userNames, Map<UUID, UserKind> userKinds,
            Map<UUID, AgentTicketView> ticketsById) {
        List<PlanListResponse> rows = new ArrayList<>();
        // One row per plan, with the names and the ticket read for the page
        for (Plan plan : plans) {
            PlanReferenceResponse repository = PlanReferenceResponse.builder()
                    .id(plan.getRepositoryId())
                    .name(repositoryNames.get(plan.getRepositoryId()))
                    .userKind(null)
                    .build();
            // Only a spec about a pack names one
            PlanReferenceResponse pack = null;
            if (plan.getPackId() != null) {
                pack = PlanReferenceResponse.builder()
                        .id(plan.getPackId())
                        .name(packNames.get(plan.getPackId()))
                        .userKind(null)
                        .build();
            }
            // Without a user the plan names nobody
            PlanReferenceResponse user = null;
            if (plan.getUserId() != null) {
                user = PlanReferenceResponse.builder()
                        .id(plan.getUserId())
                        .name(userNames.get(plan.getUserId()))
                        .userKind(userKinds.get(plan.getUserId()))
                        .build();
            }
            // Only an agent plan has a ticket; the map read for the page may refuse a null key
            AgentTicketView ticket = null;
            if (plan.getTicketId() != null) {
                ticket = ticketsById.get(plan.getTicketId());
            }
            // The key and board of the ticket; a ticket row removed since names none
            String ticketKey = null;
            UUID ticketBoardId = null;
            if (ticket != null) {
                ticketKey = ticket.key();
                ticketBoardId = ticket.boardId();
            }
            rows.add(PlanListResponse.builder()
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
                    .build());
        }
        return rows;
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
