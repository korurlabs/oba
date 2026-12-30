package com.korur.oba.apps.skills.plan.mapper;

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
import com.korur.oba.apps.skills.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.skills.agentwork.service.AgentChatInputQueryService;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.identity.helper.UserDisplayNameHelper;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.plan.constant.PlanConstant;
import com.korur.oba.apps.skills.plan.dto.request.AgentPlanReviewDecisionRequest;
import com.korur.oba.apps.skills.plan.dto.request.PlanFeedbackRequest;
import com.korur.oba.apps.skills.plan.dto.response.AgentPlanReviewDecisionResponse;
import com.korur.oba.apps.skills.plan.dto.response.AgentPlanReviewResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanDetailResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackAckResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackDeliveryResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFiltersResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanListResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVersionContentResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVersionDiffResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.AgentPlanReviewTicketResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanHandoffResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanSessionResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanVersionSummaryResponse;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.entity.PlanFeedback;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;
import com.korur.oba.apps.skills.plan.enums.AgentPlanReviewDecision;
import com.korur.oba.apps.skills.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.helper.PlanHandoffHelper;
import com.korur.oba.apps.skills.plan.helper.PlanPageUrlHelper;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.skills.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.apps.skills.version.helper.UnifiedDiff;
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
 * is a person or an agent through {@link SkillsUserQueryService}, an agent plan's ticket through
 * {@link AgentTicketReader}, what people asked of its agent through {@link AgentChatInputQueryService}, and the
 * plan's sessions and feature handoffs through {@link SessionQueryService}, once per page or plan. It builds the
 * link to a plan's page with {@link PlanPageUrlHelper} from {@link DeliveryProposalProperties}. Only the plan's
 * own rows come from the caller: the plans, versions and feedback the plan services read from the plan's
 * repositories, since the plan query service that reads them uses this mapper, so this mapper cannot read them
 * back through it. Which sessions the reader may read and whether the reader may approve are access decisions
 * that service makes and passes in.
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
    private final SkillsUserQueryService skillsUserQueryService;
    // Names the ticket of an agent plan, which lives in the ticket app.
    private final AgentTicketReader agentTicketReader;
    // Reads what people asked of the agent about an agent plan's ticket, kept by agent work.
    private final AgentChatInputQueryService agentChatInputQueryService;
    // Reads the plan's sessions and the handoffs of its feature, as far as the reader may read them.
    private final SessionQueryService sessionQueryService;
    // The web app's origin, under which every plan has its page.
    private final DeliveryProposalProperties deliveryProposalProperties;

    /**
     * Purpose:
     * Maps a page of plans to the rows of the plans list, in the page's order. Each row names its repository,
     * pack and user with their display names and, for an agent plan, the key and board of its ticket.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.skills.plan.service.impl.PlanQueryServiceImpl#listPlans}. The names of the whole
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
        Map<UUID, String> userNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, userIds);
        Map<UUID, UserKind> userKinds = skillsUserQueryService.getKinds(organizationId, userIds);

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
     * {@link com.korur.oba.apps.skills.plan.service.impl.PlanQueryServiceImpl#getPlan}, which finds the plan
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
        Map<UUID, String> userNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(plan.getOrganizationId(),
                userIds);
        Map<UUID, UserKind> userKinds = skillsUserQueryService.getKinds(plan.getOrganizationId(), userIds);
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

    /**
     * Purpose:
     * Maps one version of a plan to its number and full content, as the plan page shows it when a reader opens
     * that version.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.plan.service.impl.PlanQueryServiceImpl#getVersion} after it found
     * the plan readable. The version carries everything shown, so nothing is read here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param version the version the reader opened
     * @return the version's number and content
     */
    public PlanVersionContentResponse toVersionContentResponse(PlanVersion version) {
        return PlanVersionContentResponse.builder()
                .number(version.getNumber())
                .content(version.getContent())
                .build();
    }

    /**
     * Purpose:
     * Maps the first version of a plan to its diff, which is empty: no version came before it.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.plan.service.impl.PlanQueryServiceImpl#getDiff} after it found the
     * plan readable and read the version. The plan page shows the first version's content instead of a change.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param version the plan's first version
     * @return the version's number with an empty diff
     */
    public PlanVersionDiffResponse toFirstVersionDiffResponse(PlanVersion version) {
        // The first version has no version before it, so it changes nothing yet
        return PlanVersionDiffResponse.builder()
                .number(version.getNumber())
                .diff(PlanConstant.FIRST_VERSION_DIFF)
                .build();
    }

    /**
     * Purpose:
     * Maps a version of a plan to the unified diff against the version before it, so the plan page shows what
     * changed between the two.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.plan.service.impl.PlanQueryServiceImpl#getDiff} after it found the
     * plan readable. Both versions are rows of the plan's own version repository, which that service reads and
     * which this mapper cannot read back through it, since that service uses this mapper. The diff is worked out
     * here with {@link UnifiedDiff}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param plan            the plan, whose kind decides the path the diff names
     * @param version         the version whose change is shown, any but the first
     * @param previousVersion the version just before it
     * @return the version's number with its diff; an empty diff when the two contents are equal
     */
    public PlanVersionDiffResponse toVersionDiffResponse(Plan plan, PlanVersion version,
            PlanVersion previousVersion) {
        // A spec's diff names the spec's file; a session or agent plan has no file and names the session plan file
        String path = selectDiffPath(plan);

        // The lines that changed from the version before to this one
        String diff = UnifiedDiff.diff(path, previousVersion.getContent(), version.getContent());

        return PlanVersionDiffResponse.builder()
                .number(version.getNumber())
                .diff(diff)
                .build();
    }

    /**
     * Purpose:
     * Maps feedback a reviewer just gave to the item the plan page shows, with the version it was given on and
     * the reviewer by name and kind.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.plan.service.impl.PlanServiceImpl#giveFeedback} once the feedback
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
        User reviewer = skillsUserQueryService.getEntityById(feedback.getReviewerId());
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
     * Called by {@link com.korur.oba.apps.skills.plan.service.impl.PlanQueryServiceImpl#getFeedback} for the plan of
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
        Map<UUID, String> reviewerNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(
                plan.getOrganizationId(), reviewerIds);
        Map<UUID, UserKind> reviewerKinds = skillsUserQueryService.getKinds(plan.getOrganizationId(), reviewerIds);

        // The version number of each feedback item
        Map<UUID, Integer> versionNumbers = selectVersionNumbers(versions);

        // One item per feedback, each with the session that received it
        return buildFeedbackRows(feedback, versionNumbers, reviewerNames, reviewerKinds, true);
    }

    /**
     * Purpose:
     * Maps the feedback a reviewer gives on a version of a plan to the feedback row to store, with everything the
     * request carried.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.plan.service.impl.PlanServiceImpl} when a person gives feedback and
     * when the reviewer agent gives its verdict, inside the transaction that stores it. The plan and the version
     * are rows of the plan's own repositories that service read and checked the request against, and the reviewer
     * is the caller it acts for, so their ids come from it. Nothing is read here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param planId     the plan the feedback is about
     * @param versionId  the version the feedback is given on
     * @param reviewerId the person or agent giving the feedback
     * @param request    what the reviewer wrote
     * @return the feedback to store, not yet delivered
     */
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
     * Called by {@link com.korur.oba.apps.skills.plan.service.impl.PlanQueryServiceImpl#getFilters} with the plans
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
        Map<UUID, String> userNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, userIds);
        Map<UUID, UserKind> userKinds = skillsUserQueryService.getKinds(organizationId, userIds);

        // A repository or a pack has no kind; only the users are marked as a person or an agent
        return PlanFiltersResponse.builder()
                .repositories(buildFilterOptions(repositoryIds, repositoryNames, Map.of()))
                .packs(buildFilterOptions(packIds, packNames, Map.of()))
                .users(buildFilterOptions(userIds, userNames, userKinds))
                .build();
    }

    /**
     * Purpose:
     * Maps the undelivered feedback a session's CLI asked for to what the CLI hands the session: per item the
     * plan's kind, path, page and latest version, the version the feedback was given on, the session that receives
     * it, the reviewer by name and everything the reviewer wrote.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.skills.plan.service.impl.PlanQueryServiceImpl#getPendingFeedback}, which already
     * picked the plans whose latest session receives the feedback and the feedback of people only. The plans,
     * the feedback and its versions are rows of the plan's own repositories that service read, and this mapper
     * cannot read them back through it, since that service uses this mapper. The receiving sessions and the
     * reviewers are read here, one lookup each for the whole delivery, and each plan's page link is built here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param feedback the undelivered feedback, oldest first
     * @param plans    the plans of one organization the feedback is about
     * @param versions the versions the feedback was given on
     * @return one delivery per feedback item, in the same order
     */
    public List<PlanFeedbackDeliveryResponse> toDeliveryResponses(List<PlanFeedback> feedback, List<Plan> plans,
            List<PlanVersion> versions) {
        // The organization of the plans; every plan of one delivery belongs to the machine's organization
        UUID organizationId = selectOrganizationId(plans);

        // The plans by id, so each item finds the plan it was given on
        Map<UUID, Plan> plansById = selectPlansById(plans);

        // The version number of each feedback item
        Map<UUID, Integer> versionNumbers = selectVersionNumbers(versions);

        // The latest session of each plan, the session the CLI hands its feedback to, read in one lookup
        Map<UUID, Session> latestSessions = sessionQueryService.findEntitiesByIds(organizationId,
                selectLatestSessionIds(plans));

        // The reviewers, read in one lookup; only people's feedback is delivered, so each is a person
        Map<UUID, User> reviewers = skillsUserQueryService.getHumanEntitiesByIds(selectReviewerIds(feedback));

        // One delivery per item, in the order given, each with its plan's page and its reviewer by name
        return buildDeliveryRows(feedback, plansById, versionNumbers, latestSessions, reviewers);
    }

    /**
     * Purpose:
     * Maps how many feedback items a session's CLI acknowledged to the answer of its acknowledgement.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.plan.controller.PlanDeliveryController} once the acknowledgement is
     * stored. The session id is the one the CLI sent and the count is how many items that acknowledgement marked
     * delivered just now; neither is stored as one row to read, so both come from the caller.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param sessionId    the session that acknowledged the items
     * @param acknowledged how many items were marked delivered
     * @return the acknowledgement's answer
     */
    public PlanFeedbackAckResponse toAckResponse(String sessionId, int acknowledged) {
        return PlanFeedbackAckResponse.builder()
                .sessionId(sessionId)
                .acknowledged(acknowledged)
                .build();
    }

    /**
     * Purpose:
     * Maps a plan a session wrote to what the session's CLI shows while the session waits for the verdict: the
     * plan, its page, its latest version and its review state.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.plan.service.impl.PlanQueryServiceImpl#getSessionPlans} and by
     * {@link com.korur.oba.apps.skills.plan.service.impl.PlanServiceImpl} after the plan's user approved it in the
     * session. The link to the plan's page is built here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param plan the plan the session wrote
     * @return the plan as the session shows it
     */
    public PlanVerdictResponse toVerdictResponse(Plan plan) {
        // The plan's page in the web app, where people review it
        String planUrl = PlanPageUrlHelper.buildPlanPageUrl(deliveryProposalProperties.webUrl(), plan.getId());

        return PlanVerdictResponse.builder()
                .planId(plan.getId())
                .kind(plan.getKind())
                .planUrl(planUrl)
                .latestVersionNumber(plan.getLatestVersionNumber())
                .reviewState(plan.getReviewState())
                .build();
    }

    /**
     * Purpose:
     * Maps the approval the plan's own user gave in the terminal of the session that wrote the plan to the
     * feedback row to store. It counts as delivered to that session at once: the session gave it, so the CLI
     * never hands it back.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.plan.service.impl.PlanServiceImpl} inside the transaction that
     * stores the approval. The plan and the approved version are rows of the plan's own repositories that service
     * read and checked, the reviewer is the plan's user it acts for, and the delivery time and session exist only
     * at that moment: the approval is given now, by that session. Nothing is read here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param planId             the plan approved
     * @param versionId          the version approved
     * @param reviewerId         the plan's user, who approved it
     * @param deliveredAt        when the approval was given
     * @param deliveredSessionId the session that gave it
     * @return the approval to store, already delivered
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
     * Purpose:
     * Maps a version of an {@link PlanKind#AGENT} plan to what the reviewer agent reads for its verdict: the
     * version, whether it is the plan's latest, the ticket it was written for, the repository it changes and its
     * content.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.plan.service.impl.PlanQueryServiceImpl#getAgentPlanReview}. The
     * version is a row of the plan's own version repository that service read and checked against the plan. The
     * repository is named here through {@link RepositoryQueryService#getOwnerAndName}, as GitHub names it, the same
     * name the reviewer agent's repository list uses. The ticket is read here, deleted ones included, and whether the
     * version is the latest is worked out here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param plan    the agent plan
     * @param version the version the review fire named
     * @return the version as the reviewer agent reads it
     */
    public AgentPlanReviewResponse toAgentPlanReviewResponse(Plan plan, PlanVersion version) {
        // Whether the version is the plan's latest, the only version a verdict is given on
        boolean latest = isLatestVersion(plan, version);

        // The repository the plan changes, as "owner/name" the way GitHub and the reviewer agent's list name it
        String repository = repositoryQueryService.getOwnerAndName(plan.getOrganizationId(), plan.getRepositoryId());

        // The ticket the plan was written for, deleted ones included; a ticket row removed since names none
        AgentTicketView ticket = findTicket(plan);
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

    /**
     * Purpose:
     * Maps the ticket of an agent plan to the key, title and description the reviewer agent judges the plan
     * against.
     *
     * Bigger picture:
     * Part of {@link #toAgentPlanReviewResponse}, which reads the ticket. The ticket carries everything shown, so
     * nothing is read here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param ticket the ticket the plan was written for
     * @return the ticket as the reviewer agent reads it
     */
    public AgentPlanReviewTicketResponse toAgentPlanReviewTicketResponse(AgentTicketView ticket) {
        return AgentPlanReviewTicketResponse.builder()
                .key(ticket.key())
                .title(ticket.title())
                .description(ticket.description())
                .build();
    }

    /**
     * Purpose:
     * Maps the reviewer agent's verdict to the feedback a person gives on a version, so the plan's own checks and
     * storage apply to it unchanged. Each {@link AgentPlanReviewDecision} has the {@link PlanFeedbackDecision} of
     * the same name. A blank comment becomes none, so an approval without words is stored like a person's and a
     * request for changes without words is refused like a person's. The verdict speaks about the whole version,
     * so it names no lines and quotes nothing.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.plan.service.impl.PlanServiceImpl} before it checks and stores the
     * verdict. The version is the plan's latest, a row of the plan's own version repository that service read to
     * check the verdict against, and the feedback names it by number.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param request the reviewer agent's verdict
     * @param version the version the verdict is given on
     * @return the verdict as a person's feedback on that version
     */
    public PlanFeedbackRequest toFeedbackRequest(AgentPlanReviewDecisionRequest request, PlanVersion version) {
        // The person's decision of the same name as the agent's verdict
        PlanFeedbackDecision decision = selectFeedbackDecision(request.decision());

        // A comment as the plan stores it: stripped, and none when it is missing or blank
        String comment = TextUtil.blankToNull(request.comment());

        return PlanFeedbackRequest.builder()
                .versionNumber(version.getNumber())
                .decision(decision)
                .comment(comment)
                .lineStart(null)
                .lineEnd(null)
                .quote(null)
                .build();
    }

    /**
     * Purpose:
     * Maps the reviewer agent's stored verdict to the answer of its post: the plan, the version, the verdict the
     * agent gave and the stored feedback.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.plan.service.impl.PlanServiceImpl} once the verdict is stored as
     * feedback. The verdict is the one the agent's request carried, which exists only in that request: the stored
     * feedback keeps it as the {@link PlanFeedbackDecision} of the same name. Nothing is read here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param feedback the stored feedback
     * @param decision the verdict the agent gave
     * @return the answer of the verdict's post
     */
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

    private boolean isLatestVersion(Plan plan, PlanVersion version) {
        // The plan keeps the number of its latest version, the only version a verdict is given on
        return version.getNumber() == plan.getLatestVersionNumber();
    }

    private String selectDiffPath(Plan plan) {
        // A spec is a file in the repository, so its diff names that file
        if (plan.getKind() == PlanKind.SPEC) {
            return plan.getPath();
        }
        // A session or agent plan has no file of its own, so its diff names the session plan file
        return PlanConstant.SESSION_PLAN_DIFF_PATH;
    }

    private Map<UUID, Plan> selectPlansById(List<Plan> plans) {
        Map<UUID, Plan> plansById = new HashMap<>();
        // Every plan by its id, so each feedback item finds the plan it is about
        for (Plan plan : plans) {
            plansById.put(plan.getId(), plan);
        }
        return plansById;
    }

    private Set<UUID> selectLatestSessionIds(List<Plan> plans) {
        Set<UUID> latestSessionIds = new HashSet<>();
        // The session that wrote each plan's latest version, which receives the plan's feedback; a plan whose
        // latest session was deleted names none
        for (Plan plan : plans) {
            if (plan.getLatestSessionId() != null) {
                latestSessionIds.add(plan.getLatestSessionId());
            }
        }
        return latestSessionIds;
    }

    private List<PlanFeedbackDeliveryResponse> buildDeliveryRows(List<PlanFeedback> feedback,
            Map<UUID, Plan> plansById, Map<UUID, Integer> versionNumbers, Map<UUID, Session> latestSessions,
            Map<UUID, User> reviewers) {
        List<PlanFeedbackDeliveryResponse> rows = new ArrayList<>();
        // One delivery per feedback item, oldest first, as the CLI hands them to the session
        for (PlanFeedback item : feedback) {
            Plan plan = plansById.get(item.getPlanId());
            // The session the item is handed to: the one that wrote the plan's latest version
            Session latestSession = latestSessions.get(plan.getLatestSessionId());
            rows.add(PlanFeedbackDeliveryResponse.builder()
                    .id(item.getId())
                    .planId(plan.getId())
                    .planUrl(PlanPageUrlHelper.buildPlanPageUrl(deliveryProposalProperties.webUrl(), plan.getId()))
                    .kind(plan.getKind())
                    .path(plan.getPath())
                    .versionNumber(versionNumbers.get(item.getVersionId()))
                    .latestVersionNumber(plan.getLatestVersionNumber())
                    .sessionId(latestSession.getSessionId())
                    .reviewerName(UserDisplayNameHelper.displayNameOf(reviewers.get(item.getReviewerId())))
                    .decision(item.getDecision())
                    .comment(item.getComment())
                    .lineStart(item.getLineStart())
                    .lineEnd(item.getLineEnd())
                    .quote(item.getQuote())
                    .createdAt(item.getCreatedAt())
                    .build());
        }
        return rows;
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
