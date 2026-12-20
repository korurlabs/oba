package com.korur.oba.apps.kaya.plan.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.identity.helper.UserDisplayNameHelper;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.kaya.delivery.DeliveryProposalProperties;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.kaya.machine.dto.MachinePrincipal;
import com.korur.oba.apps.kaya.plan.constant.PlanConstant;
import com.korur.oba.apps.kaya.plan.constant.service.PlanServiceLogConstant;
import com.korur.oba.apps.kaya.plan.dto.request.PlanFeedbackDeliveryQueryRequest;
import com.korur.oba.apps.kaya.plan.dto.request.PlanQueryRequest;
import com.korur.oba.apps.kaya.plan.dto.request.PlanSessionPlansQueryRequest;
import com.korur.oba.apps.kaya.plan.dto.response.AgentPlanReviewResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanDetailResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackDeliveryResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFiltersResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanListResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVersionContentResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVersionDiffResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanSessionResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanVersionSummaryResponse;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.entity.PlanFeedback;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.PlanKind;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.apps.kaya.plan.mapper.PlanMapper;
import com.korur.oba.apps.kaya.plan.repository.PlanFeedbackRepository;
import com.korur.oba.apps.kaya.plan.repository.PlanRepository;
import com.korur.oba.apps.kaya.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.kaya.plan.service.PlanQueryService;
import com.korur.oba.apps.kaya.plan.specification.PlanSpecification;
import com.korur.oba.apps.kaya.plan.validator.PlanValidator;
import com.korur.oba.apps.kaya.repository.constant.RepositoryConstant;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.helper.RemoteUrlHelper;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
import com.korur.oba.apps.kaya.version.helper.UnifiedDiff;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.service.AgentTicketReader;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlanQueryServiceImpl implements PlanQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PlanQueryServiceImpl.class);

    private final PlanRepository planRepository;
    private final PlanVersionRepository planVersionRepository;
    private final PlanFeedbackRepository planFeedbackRepository;
    private final SessionQueryService sessionQueryService;
    private final KayaUserQueryService kayaUserQueryService;
    private final RepositoryQueryService repositoryQueryService;
    private final OrganizationAccessQueryService organizationAccessQueryService;
    private final UserAccessHelper userAccessHelper;
    private final DeliveryProposalProperties deliveryProposalProperties;
    private final PlanMapper planMapper;
    private final LoggingService loggingService;
    private final SortResolver sortResolver;
    // Names the ticket of an agent plan, which lives in the ticket app.
    private final AgentTicketReader agentTicketReader;
    private final PlanValidator planValidator;
    // Lets only the configured reviewer agent read an agent's plan for its verdict.
    private final AgentReviewValidator agentReviewValidator;

    @Override
    public Page<PlanListResponse> listPlans(User user, UUID organizationId, PlanQueryRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.LISTING_PLANS, organizationId, request);
        UUID sessionRowId = findReadableSessionRowId(user, organizationId, request.getSessionId());
        Pageable pageable = sortResolver.toPageable(request);
        // The AGENT plans a reader may not see are left out by the query itself, so the page size and
        // the total count stay right.
        Page<Plan> plans = planRepository.findAll(readablePlans(user, organizationId)
                .and(PlanSpecification.filterBy(sessionRowId, request)), pageable);

        // The rows name their repositories, packs, users and tickets, which the mapper reads once for the page.
        List<PlanListResponse> rows = planMapper.toListResponses(plans.getContent());
        return new PageImpl<>(rows, plans.getPageable(), plans.getTotalElements());
    }

    @Override
    public PlanFiltersResponse getFilters(User user, UUID organizationId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.READING_FILTERS, organizationId);
        // The options come from the plans the list shows this reader, so an AGENT plan the reader may not see
        // offers neither its agent nor its repository or pack. A plan row holds no version content, so the
        // organization's plans are read whole.
        List<Plan> plans = planRepository.findAll(readablePlans(user, organizationId));

        // The repositories, packs and users of those plans, named by the mapper.
        return planMapper.toFiltersResponse(plans);
    }

    @Override
    public PlanDetailResponse getPlan(User user, UUID organizationId, UUID planId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.READING_PLAN, planId, organizationId, user.getId());
        // The plan, when the user may read it.
        Plan plan = getReadableEntity(user, organizationId, planId);

        // Its versions and feedback, oldest first.
        List<PlanVersion> versions = planVersionRepository.findByPlanIdOrderByNumberAsc(plan.getId());
        List<PlanFeedback> feedback = planFeedbackRepository.findByPlanIdOrderByCreatedAtAscIdAsc(plan.getId());

        // The plan stays team-visible, but its sessions only to whoever may read them: below ADMIN the
        // reader's own sessions and those of their agents.
        SessionReaderInternal reader = sessionQueryService.getReader(user, organizationId);

        // Whether the reader may approve the latest version, so the page offers Approve exactly when the API
        // accepts it.
        boolean canApprove = canApprove(user, organizationId, plan);

        // The page, with every name the mapper reads and every session the reader may read.
        return planMapper.toDetailResponse(plan, versions, feedback, reader, canApprove);
    }

    /**
     * Resolves the session the plan list is filtered by, among the sessions the user may read. A session
     * of another member answers the same 404 as an unknown id, so the filter tells nobody it exists.
     *
     * @return the session's row id; null when the list is not filtered by a session
     */
    private UUID findReadableSessionRowId(User user, UUID organizationId, String sessionId) {
        // Without a session filter the list is not narrowed to one session.
        if (sessionId == null) {
            return null;
        }
        return sessionQueryService.getReadableEntityBySessionId(user, organizationId, sessionId).getId();
    }

    /**
     * Finds the ticket of an agent plan through {@link AgentTicketReader#findAllByIds}, the read that still
     * names a ticket deleted since.
     *
     * @return the ticket; null for a plan of another kind, which has no ticket, and when the ticket row was removed
     */
    private AgentTicketView findAgentPlanTicket(UUID organizationId, Plan plan) {
        // Only an agent plan has a ticket; the other kinds name none.
        if (plan.getTicketId() == null) {
            return null;
        }
        return agentTicketReader.findAllByIds(organizationId, List.of(plan.getTicketId())).get(plan.getTicketId());
    }

    @Override
    public PlanVersionContentResponse getVersion(User user, UUID organizationId, UUID planId, int number) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.READING_VERSION, number, planId, organizationId);
        Plan plan = getReadableEntity(user, organizationId, planId);
        return planMapper.toVersionContentResponse(getVersionEntity(plan, number));
    }

    @Override
    public PlanVersionDiffResponse getDiff(User user, UUID organizationId, UUID planId, int number) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.READING_DIFF, number, planId, organizationId);
        Plan plan = getReadableEntity(user, organizationId, planId);
        PlanVersion version = getVersionEntity(plan, number);
        if (version.getNumber() == 1) {
            return planMapper.toVersionDiffResponse(version.getNumber(), "");
        }
        PlanVersion previous = getVersionEntity(plan, version.getNumber() - 1);
        String path = plan.getKind() == PlanKind.SPEC ? plan.getPath() : PlanConstant.SESSION_PLAN_DIFF_PATH;
        return planMapper.toVersionDiffResponse(version.getNumber(),
                UnifiedDiff.diff(path, previous.getContent(), version.getContent()));
    }

    @Override
    public AgentPlanReviewResponse getAgentPlanReview(User reviewer, UUID planId, UUID versionId) {
        // Record which agent reads which version of which plan, to trace the verdict that follows to it.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.REVIEWER_AGENT_READING,
                reviewer.getId(), planId, versionId);
        // Only the configured reviewer agent reads an agent's plan for its verdict; any other caller is refused
        // before the plan is read, so it learns nothing of the plan.
        agentReviewValidator.ensureReviewerAgent(reviewer);
        // The reviewer agent acts in its own organization, the one its machine token belongs to.
        UUID organizationId = reviewer.getAgentDetail().getOrganizationId();
        // The plan, within that organization.
        Plan plan = getEntity(organizationId, planId);
        // The reviewer agent reads agents' plans only; a person's plan answers as not found.
        planValidator.ensureAgentPlan(reviewer.getId(), plan);
        // The repository the plan changes, as the reviewer names it on GitHub.
        String repository = findOwnerAndName(organizationId, plan);
        // The reviewer agent's authority over plans reaches no further than the repositories whose pull requests it
        // reviews, so a plan for any other repository is refused before its version is read and waits for an admin.
        agentReviewValidator.ensureRepositoryListed(repository);
        // The version the review fire named, which must be a version of this plan.
        PlanVersion version = planValidator.ensureVersionOfThePlan(reviewer.getId(), plan, versionId);
        // The plan is judged against the ticket it was written for; a ticket removed since names none.
        AgentTicketView ticket = findAgentPlanTicket(organizationId, plan);
        // Show the version with whether it still takes a verdict.
        return planMapper.toAgentPlanReviewResponse(plan, version, isLatestVersion(plan, version), ticket,
                repository);
    }

    /** Whether the version is the plan's latest, the only version a verdict is given on. */
    private static boolean isLatestVersion(Plan plan, PlanVersion version) {
        return version.getNumber() == plan.getLatestVersionNumber();
    }

    /**
     * The repository the plan changes as "owner/name": its stored remote is "host/owner/name" in lower case, and
     * GitHub names a repository without its host and in any case. Without a plan there is no repository, and the
     * answer is null.
     */
    private String findOwnerAndName(UUID organizationId, Plan plan) {
        // A plan removed since, together with its repository, names none.
        if (plan == null) {
            return null;
        }
        String remoteUrl = repositoryQueryService.getEntityById(organizationId, plan.getRepositoryId()).getRemoteUrl();
        return remoteUrl.substring(remoteUrl.indexOf(RepositoryConstant.PATH_SEPARATOR) + 1);
    }

    @Override
    public Plan getEntity(UUID organizationId, UUID planId) {
        // Looked up within the organization, so a plan of another organization answers the same 404
        // as an unknown id.
        return planRepository.findByIdAndOrganizationId(planId, organizationId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.PLAN_NOT_FOUND, planId, organizationId);
            return new NotFoundException(ExceptionDomainKayaError.NOT_PLAN_FOUND,
                    Map.of(PlanConstant.FIELD_PLAN_ID, planId.toString()));
        });
    }

    @Override
    public boolean existsForPack(UUID organizationId, UUID packId) {
        return planRepository.existsByOrganizationIdAndPackId(organizationId, packId);
    }

    @Override
    public Optional<Plan> findAgentPlan(UUID organizationId, UUID ticketId) {
        return planRepository.findByOrganizationIdAndTicketIdAndKind(organizationId, ticketId, PlanKind.AGENT);
    }

    @Override
    public String findAgentPlanRepository(UUID organizationId, UUID planId) {
        // The plan, within the organization; one removed since is none.
        Plan plan = planRepository.findByIdAndOrganizationId(planId, organizationId).orElse(null);
        // The repository it changes, as GitHub names it.
        return findOwnerAndName(organizationId, plan);
    }

    @Override
    public String getPlanPageUrl(UUID planId) {
        return webOrigin() + PlanConstant.PLAN_PAGE_PATH + planId;
    }

    @Override
    public List<PlanVersion> getVersionEntities(UUID planId) {
        return planVersionRepository.findByPlanIdOrderByNumberAsc(planId);
    }

    @Override
    public List<PlanFeedbackResponse> getFeedback(UUID planId) {
        // The plan, which names the organization of its reviewers.
        Optional<Plan> plan = planRepository.findById(planId);

        // Its versions and feedback, oldest first.
        List<PlanVersion> versions = planVersionRepository.findByPlanIdOrderByNumberAsc(planId);
        List<PlanFeedback> feedback = planFeedbackRepository.findByPlanIdOrderByCreatedAtAscIdAsc(planId);

        // The feedback with its version numbers and reviewers, named by the mapper.
        return buildFeedbackResponses(plan, versions, feedback);
    }

    @Override
    public List<PlanFeedbackDeliveryResponse> getPendingFeedback(MachinePrincipal principal,
            PlanFeedbackDeliveryQueryRequest request) {
        boolean sessionsGiven = request.getSessionId() != null && !request.getSessionId().isEmpty();
        boolean remoteGiven = request.getRemoteUrl() != null && !request.getRemoteUrl().isBlank();
        boolean branchGiven = request.getBranch() != null && !request.getBranch().isBlank();
        if (sessionsGiven && !remoteGiven && !branchGiven) {
            return pendingForSessions(principal, request.getSessionId());
        }
        if (!sessionsGiven && remoteGiven && branchGiven) {
            return pendingForBranch(principal, request.getRemoteUrl(), request.getBranch());
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.DELIVERY_QUERY_INVALID, principal.machineId(),
                sessionsGiven ? request.getSessionId().size() : 0, remoteGiven, branchGiven);
        throw new BadRequestException(ExceptionDomainKayaError.PLN_DELIVERY_QUERY_INVALID,
                Map.of(PlanConstant.FIELD_QUERY, PlanConstant.DELIVERY_QUERY_INVALID_MESSAGE));
    }

    @Override
    public List<PlanFeedbackDeliveryResponse> pendingForSessions(MachinePrincipal principal, List<String> sessionIds) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.READING_PENDING_FOR_SESSIONS,
                sessionIds.size(), principal.userId(), principal.organizationId());
        Set<String> wanted = new HashSet<>(sessionIds);
        List<Plan> plans = planRepository.findWithPendingFeedback(principal.organizationId(), principal.userId(), PlanKind.AGENT);
        Map<UUID, Session> sessions = latestSessionsOf(principal.organizationId(), plans);
        List<Plan> matching = plans.stream()
                .filter(plan -> {
                    Session session = sessions.get(plan.getLatestSessionId());
                    return session != null && session.getUserId().equals(principal.userId())
                            && wanted.contains(session.getSessionId());
                })
                .toList();
        return pendingOf(principal, matching, sessions);
    }

    @Override
    public List<PlanVerdictResponse> getSessionPlans(MachinePrincipal principal, PlanSessionPlansQueryRequest query) {
        // Record which session asks for its plans, and for whom.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.SESSION_PLANS_LISTING,
                query.getSessionId(), principal.userId(), principal.organizationId());
        // The plans whose latest version the session wrote, the plan changed last first.
        List<Plan> plansTheSessionWrote = findPlansTheSessionWroteLast(principal, query);
        // The session waits on every plan nobody has decided, and shows the verdict on the plan it changed last.
        List<Plan> plansTheSessionShows = selectUndecidedAndLastChangedPlans(plansTheSessionWrote);
        // Each plan with the page where it is reviewed and where its verdict stands.
        List<PlanVerdictResponse> verdictList = buildVerdictList(plansTheSessionShows);
        // Record how many plans the session got, to explain a session that waits on nothing.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.SESSION_PLANS_LISTED,
                verdictList.size(), query.getSessionId(), principal.userId());
        return verdictList;
    }

    /**
     * The {@link PlanKind#SPEC} and {@link PlanKind#SESSION} plans of the machine's user whose latest version the
     * session wrote, in the fixed order of {@link PlanSessionPlansQueryRequest}: the plan changed last first. A session
     * Kaya has not received yet wrote none, and a session of another user matches none of the user's plans.
     */
    private List<Plan> findPlansTheSessionWroteLast(MachinePrincipal principal, PlanSessionPlansQueryRequest query) {
        Optional<Session> session = sessionQueryService.findEntityBySessionId(principal.organizationId(),
                query.getSessionId());
        // A session Kaya has not received yet has written no plan; the CLI may ask before its first batch lands.
        if (session.isEmpty()) {
            return List.of();
        }
        return planRepository.findWrittenLastBySession(principal.organizationId(), principal.userId(),
                session.get().getId(), PlanKind.AGENT, sortResolver.toSort(query));
    }

    /**
     * The plans still {@link PlanReviewState#OPEN}, and the plan changed last whatever its state, in the order given.
     */
    private List<Plan> selectUndecidedAndLastChangedPlans(List<Plan> plansTheSessionWrote) {
        List<Plan> plansTheSessionShows = new ArrayList<>();
        // Look at every plan, the plan changed last first, so the list keeps that order.
        for (int position = 0; position < plansTheSessionWrote.size(); position++) {
            Plan plan = plansTheSessionWrote.get(position);
            // Keep the plan changed last, whose verdict the session shows, and every plan still waiting for one.
            if (position == 0 || plan.getReviewState() == PlanReviewState.OPEN) {
                plansTheSessionShows.add(plan);
            }
        }
        return plansTheSessionShows;
    }

    /** What the session shows for each plan: the plan, its page, its latest version and its review state. */
    private List<PlanVerdictResponse> buildVerdictList(List<Plan> plansTheSessionShows) {
        List<PlanVerdictResponse> verdictList = new ArrayList<>();
        // Describe every plan in the same order.
        for (Plan plan : plansTheSessionShows) {
            verdictList.add(planMapper.toVerdictResponse(plan, getPlanPageUrl(plan.getId())));
        }
        return verdictList;
    }

    @Override
    public List<PlanFeedbackDeliveryResponse> pendingForBranch(MachinePrincipal principal, String remoteUrl, String branch) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.READING_PENDING_FOR_BRANCH,
                principal.userId(), principal.organizationId());
        // Resolved without the throwing lookup of delivery: a remote the organization does not know,
        // or one Kaya cannot read, has no plans, so the answer is the empty list rather than an error.
        String normalizedRemoteUrl = RemoteUrlHelper.normalize(remoteUrl);
        Optional<RepositoryResponse> repository = normalizedRemoteUrl == null ? Optional.empty()
                : repositoryQueryService.getRepositories(principal.organizationId()).stream()
                        .filter(candidate -> candidate.remoteUrl().equals(normalizedRemoteUrl))
                        .findFirst();
        if (repository.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.PENDING_REPOSITORY_UNKNOWN,
                    principal.organizationId());
            return List.of();
        }
        UUID repositoryId = repository.get().id();
        List<Plan> plans = planRepository.findWithPendingFeedback(principal.organizationId(), principal.userId(), PlanKind.AGENT).stream()
                .filter(plan -> plan.getRepositoryId().equals(repositoryId))
                .toList();
        Map<UUID, Session> sessions = latestSessionsOf(principal.organizationId(), plans);
        // Only an ended latest session hands its feedback to the next session of the branch; a live
        // one receives it itself through its own hooks.
        List<Plan> matching = plans.stream()
                .filter(plan -> {
                    Session session = sessions.get(plan.getLatestSessionId());
                    return session != null && session.isEnded() && session.getUserId().equals(principal.userId())
                            && branch.equals(session.getBranch());
                })
                .toList();
        return pendingOf(principal, matching, sessions);
    }

    /**
     * The plans of the organization the user may see: an AGENT plan only for an ADMIN or OWNER or the owner
     * of an agent that wrote one of its versions, the rule {@link #getReadableEntity} applies to one plan.
     */
    private Specification<Plan> readablePlans(User user, UUID organizationId) {
        boolean readsEveryAgentPlan = isAdmin(user, organizationId);
        Set<UUID> ownedAgentIds = readsEveryAgentPlan ? Set.of() : userAccessHelper.findOwnedAgentIds(user, organizationId);
        return PlanSpecification.readableBy(organizationId, readsEveryAgentPlan, ownedAgentIds);
    }

    /**
     * Resolves a plan the user may see. An AGENT plan is titled and written from a ticket, which may sit
     * on a board the user cannot open, so only an ADMIN or OWNER of the organization or the owner of an
     * agent that wrote one of its versions reads it, the rule the list applies. Every member reads the
     * other kinds, so a refused AGENT plan answers 403 rather than the 404 of a plan of another
     * organization.
     */
    private Plan getReadableEntity(User user, UUID organizationId, UUID planId) {
        Plan plan = getEntity(organizationId, planId);
        if (plan.getKind() == PlanKind.AGENT) {
            userAccessHelper.requireAdminOrAgentOwner(user, organizationId, planRepository.findAgentUserIdsOfPlan(plan.getId()));
        }
        return plan;
    }

    private PlanVersion getVersionEntity(Plan plan, int number) {
        return planVersionRepository.findByPlanIdAndNumber(plan.getId(), number).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.VERSION_NOT_FOUND, number, plan.getId());
            return new NotFoundException(ExceptionDomainKayaError.NOT_PLAN_FOUND,
                    Map.of(PlanConstant.FIELD_PLAN_ID, plan.getId().toString(), PlanConstant.FIELD_VERSION_NUMBER, number));
        });
    }

    /**
     * The approval rule of a plan without the refusal: the user linked to the plan's user, or an
     * ADMIN or OWNER of the organization. An AGENT plan is decided only by an ADMIN or OWNER who is
     * not its agent, and only while its latest version is undecided. It is the rule
     * {@link com.korur.oba.apps.kaya.plan.service.PlanService} applies to an APPROVE, so the page offers
     * Approve exactly when the API accepts it.
     */
    private boolean canApprove(User user, UUID organizationId, Plan plan) {
        boolean agentPlan = plan.getKind() == PlanKind.AGENT;
        if (agentPlan && (user.getId().equals(plan.getUserId()) || plan.getReviewState() != PlanReviewState.OPEN)) {
            return false;
        }
        if (!agentPlan && user.getId().equals(plan.getUserId())) {
            return true;
        }
        return isAdmin(user, organizationId);
    }

    /** Whether the user holds at least ADMIN in the organization, the check of {@link UserAccessHelper#requireAdmin}. */
    private boolean isAdmin(User user, UUID organizationId) {
        return organizationAccessQueryService.verifyTenantAccess(user, organizationId).getRole().isAtLeast(OrganizationMemberRole.ADMIN);
    }

    /**
     * The feedback of a plan as {@link PlanMapper#toFeedbackResponses} names it. The caller resolved the plan
     * before, so a plan missing now was deleted with its organization in between, and that delete took its
     * feedback with it.
     *
     * @return the feedback, oldest first; empty when the plan is gone
     */
    private List<PlanFeedbackResponse> buildFeedbackResponses(Optional<Plan> plan, List<PlanVersion> versions,
            List<PlanFeedback> feedback) {
        // A plan deleted since the caller read it has no feedback left to show.
        if (plan.isEmpty()) {
            return List.of();
        }
        return planMapper.toFeedbackResponses(plan.get(), versions, feedback);
    }

    private Map<UUID, Session> latestSessionsOf(UUID organizationId, List<Plan> plans) {
        return sessionQueryService.findEntitiesByIds(organizationId,
                plans.stream().map(Plan::getLatestSessionId).collect(Collectors.toSet()));
    }

    /**
     * The undelivered feedback of the plans, oldest first and at most 50, with what the CLI needs to
     * phrase it: the plan's kind, path and page, the version numbers and the reviewer's name.
     *
     * Only feedback a person wrote is served: the CLI hands it to the plan's session as instructions,
     * and a session takes instructions from a person, never from an agent. Feedback of a reviewer who
     * is no longer a live user is left out too, since nothing then shows that a person wrote it. Such
     * rows stay pending and are never delivered.
     */
    private List<PlanFeedbackDeliveryResponse> pendingOf(MachinePrincipal principal, List<Plan> plans,
            Map<UUID, Session> sessions) {
        if (plans.isEmpty()) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.PENDING_RESOLVED, 0,
                    principal.userId(), principal.organizationId());
            return List.of();
        }
        Map<UUID, Plan> plansById = plans.stream().collect(Collectors.toMap(Plan::getId, Function.identity()));
        Map<UUID, User> reviewers = kayaUserQueryService.getHumanEntitiesByIds(
                planFeedbackRepository.findReviewerIdsOfPending(plansById.keySet()));
        if (reviewers.isEmpty()) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.PENDING_RESOLVED, 0,
                    principal.userId(), principal.organizationId());
            return List.of();
        }
        List<PlanFeedback> feedback = planFeedbackRepository.findByPlanIdInAndReviewerIdInAndDeliveredAtIsNullOrderByCreatedAtAscIdAsc(
                plansById.keySet(), reviewers.keySet(), Limit.of(PlanConstant.DELIVERY_ITEMS_MAX));
        Map<UUID, Integer> numberByVersion = planVersionRepository.findAllById(
                        feedback.stream().map(PlanFeedback::getVersionId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(PlanVersion::getId, PlanVersion::getNumber));
        String origin = webOrigin();
        List<PlanFeedbackDeliveryResponse> responses = feedback.stream()
                .map(item -> {
                    Plan plan = plansById.get(item.getPlanId());
                    return planMapper.toDeliveryResponse(item, plan, origin + PlanConstant.PLAN_PAGE_PATH + plan.getId(),
                            numberByVersion.get(item.getVersionId()), sessions.get(plan.getLatestSessionId()).getSessionId(),
                            UserDisplayNameHelper.displayNameOf(reviewers.get(item.getReviewerId())));
                })
                .toList();
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.PENDING_RESOLVED, responses.size(),
                principal.userId(), principal.organizationId());
        return responses;
    }

    /** The web app's origin without a trailing slash, so the plan page path joins it once. */
    private String webOrigin() {
        String webUrl = deliveryProposalProperties.webUrl();
        return webUrl.endsWith(PlanConstant.URL_PATH_SEPARATOR)
                ? webUrl.substring(0, webUrl.length() - PlanConstant.URL_PATH_SEPARATOR.length())
                : webUrl;
    }
}
