package com.korur.oba.apps.kaya.lesson.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.kaya.delivery.DeliveryProposalProperties;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.kaya.lesson.constant.LessonConstant;
import com.korur.oba.apps.kaya.lesson.constant.service.LessonServiceLogConstant;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonDecisionRequest;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonDeliveryRequest;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonEvidenceRequest;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonRequest;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonDeliveryCreatedResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonDetailResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonEvidenceCreatedResponse;
import com.korur.oba.apps.kaya.lesson.entity.Lesson;
import com.korur.oba.apps.kaya.lesson.entity.LessonEvidence;
import com.korur.oba.apps.kaya.lesson.enums.LessonEvidenceKind;
import com.korur.oba.apps.kaya.lesson.enums.LessonStatus;
import com.korur.oba.apps.kaya.lesson.helper.LessonDeliveryRateLimiter;
import com.korur.oba.apps.kaya.lesson.mapper.LessonMapper;
import com.korur.oba.apps.kaya.lesson.repository.LessonEvidenceRepository;
import com.korur.oba.apps.kaya.lesson.repository.LessonRepository;
import com.korur.oba.apps.kaya.lesson.service.LessonQueryService;
import com.korur.oba.apps.kaya.lesson.service.LessonService;
import com.korur.oba.apps.kaya.lesson.validator.LessonValidator;
import com.korur.oba.apps.kaya.machine.dto.MachinePrincipal;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.enums.RepositoryStatus;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

@Service
@RequiredArgsConstructor
public class LessonServiceImpl implements LessonService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(LessonServiceImpl.class);

    private final LessonRepository lessonRepository;
    private final LessonEvidenceRepository lessonEvidenceRepository;
    private final LessonQueryService lessonQueryService;
    private final RepositoryQueryService repositoryQueryService;
    private final OrganizationAccessQueryService organizationAccessQueryService;
    private final UserAccessHelper userAccessHelper;
    private final AgentValidator agentValidator;
    private final LessonValidator lessonValidator;
    private final LessonMapper lessonMapper;
    private final DeliveryProposalProperties deliveryProposalProperties;
    private final LessonDeliveryRateLimiter lessonDeliveryRateLimiter;
    private final LoggingService loggingService;
    private final Clock clock;

    @Override
    @Transactional
    public LessonDetailResponse create(User user, UUID organizationId, LessonRequest request) {
        // An agent adds lessons only through its machine token, where every lesson waits for a person.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_KAYA_LESSON_CREATE);
        // An ADMIN or OWNER approves the lessons of others, so their own needs no second reviewer.
        LessonStatus status = isAdmin(user, organizationId) ? LessonStatus.APPROVED : LessonStatus.PROPOSED;
        Lesson lesson = save(user, organizationId, request, null, status);
        return lessonQueryService.toDetailResponse(user, organizationId, lesson);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void admitCreate(User user) {
        Optional<Duration> wait = lessonDeliveryRateLimiter.tryChargeUserLesson(user.getId());
        if (wait.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.LESSON_CREATE_RATE_LIMITED,
                    user.getId(), LessonConstant.USER_LESSONS_PER_MINUTE);
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED,
                    Map.of(LessonConstant.FIELD_LIMIT, LessonConstant.USER_LESSONS_PER_MINUTE,
                            LessonConstant.FIELD_POLICY, LessonConstant.POLICY_USER_LESSONS_PER_MINUTE),
                    wait.get());
        }
    }

    /**
     * Saves a new lesson in the status its caller decided. Both chains end here, so the repository
     * rule holds for lessons from the web app and from checkouts alike.
     */
    private Lesson save(User user, UUID organizationId, LessonRequest request, String claudeSessionId, LessonStatus status) {
        requireWritableRepository(organizationId, request.repositoryId());
        Lesson lesson = lessonRepository.save(lessonMapper.toEntity(request, organizationId, user.getId(), claudeSessionId,
                status));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.LESSON_CREATED,
                user.getId(), lesson.getId(), organizationId);
        return lesson;
    }

    @Override
    @Transactional
    public LessonDetailResponse update(User user, UUID organizationId, UUID lessonId, LessonRequest request) {
        // Lessons reach every later session, so an agent never rewrites one.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_KAYA_LESSON_UPDATE);
        Lesson lesson = lessonQueryService.getEntity(organizationId, lessonId);
        userAccessHelper.requireAdminOrSelf(user, organizationId, lesson.getUserId());
        // Only a move is checked, so a lesson whose repository was archived stays correctable.
        if (!Objects.equals(lesson.getRepositoryId(), request.repositoryId())) {
            requireWritableRepository(organizationId, request.repositoryId());
        }
        lessonMapper.updateEntity(lesson, request);
        // An ADMIN or OWNER may decide on the lesson, so their edit stands; anyone else's changed text
        // waits for a decision again before sessions get it.
        if (!isAdmin(user, organizationId)) {
            lesson.setStatus(LessonStatus.PROPOSED);
        }
        // Flushed so that the response carries the updatedAt the auditing listener sets on write.
        Lesson saved = lessonRepository.saveAndFlush(lesson);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.LESSON_UPDATED,
                user.getId(), lessonId, organizationId);
        return lessonQueryService.toDetailResponse(user, organizationId, saved);
    }

    @Override
    @Transactional
    public void delete(User user, UUID organizationId, UUID lessonId) {
        // Also refused through the machine token, so an agent cannot remove a lesson people rely on.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_KAYA_LESSON_DELETE);
        Lesson lesson = lessonQueryService.getEntity(organizationId, lessonId);
        userAccessHelper.requireAdminOrSelf(user, organizationId, lesson.getUserId());
        lessonRepository.delete(lesson);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.LESSON_DELETED,
                user.getId(), lessonId, organizationId);
    }

    @Override
    @Transactional
    public LessonDetailResponse decide(User user, UUID organizationId, UUID lessonId, LessonDecisionRequest request) {
        // A decision lets a lesson reach every later session, so only people make it.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_KAYA_LESSON_DECIDE);
        userAccessHelper.requireAdmin(user, organizationId);
        Lesson lesson = lessonQueryService.getEntity(organizationId, lessonId);
        lessonValidator.ensureNotOwnLesson(user, organizationId, lesson, request.decision());
        lessonValidator.ensureDecisionApplies(user, lesson, request.decision());
        lesson.setStatus(request.decision().result());
        lesson.setDecidedByUserId(user.getId());
        // A new decidedAt also restarts the recurrence count, which counts only later evidence.
        lesson.setDecidedAt(Instant.now(clock));
        lesson.setDecisionReason(request.reason());
        // Flushed so that the response carries the updatedAt the auditing listener sets on write; that
        // updatedAt is also what changes the ETag of the delivery.
        Lesson saved = lessonRepository.saveAndFlush(lesson);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.LESSON_DECIDED,
                user.getId(), request.decision(), lessonId, organizationId, saved.getStatus());
        return lessonQueryService.toDetailResponse(user, organizationId, saved);
    }

    @Override
    @Transactional
    public LessonDeliveryCreatedResponse create(MachinePrincipal principal, LessonDeliveryRequest request) {
        User user = lessonQueryService.getActingUser(principal);
        UUID organizationId = principal.organizationId();
        if (request.hasEvidence()) {
            lessonValidator.ensureEvidenceUrlAllowed(user, organizationId, request.url());
        }
        UUID repositoryId = request.repoWide() ? null : requireCheckoutRepository(organizationId, request.remoteUrl());
        // The token may be an agent's, so every lesson from a checkout waits for a person's decision
        // before sessions get it, whoever holds the token.
        Lesson lesson = save(user, organizationId, lessonMapper.toLessonRequest(request, repositoryId),
                request.claudeSessionId(), LessonStatus.PROPOSED);
        if (request.hasEvidence()) {
            LessonEvidence evidence = lessonEvidenceRepository.save(
                    lessonMapper.toEvidence(request, lesson.getId(), user.getId(), LessonEvidenceKind.PROPOSAL));
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.EVIDENCE_ADDED,
                    user.getId(), LessonEvidenceKind.PROPOSAL, evidence.getId(), lesson.getId(), organizationId);
        }
        return lessonMapper.toDeliveryCreatedResponse(lesson.getId(), lessonUrlOf(lesson.getId()));
    }

    @Override
    @Transactional
    public void delete(MachinePrincipal principal, UUID lessonId) {
        delete(lessonQueryService.getActingUser(principal), principal.organizationId(), lessonId);
    }

    @Override
    @Transactional
    public LessonEvidenceCreatedResponse addEvidence(MachinePrincipal principal, UUID lessonId,
            LessonEvidenceRequest request) {
        User user = lessonQueryService.getActingUser(principal);
        UUID organizationId = principal.organizationId();
        // Only a lesson sessions get can recur; any other answers the 404 the machine show gives it.
        Lesson lesson = lessonQueryService.getDeliveredEntity(principal, lessonId);
        lessonValidator.ensureEvidenceUrlAllowed(user, organizationId, request.url());
        LessonEvidence evidence = lessonEvidenceRepository.save(
                lessonMapper.toEvidence(request, lesson.getId(), user.getId(), LessonEvidenceKind.RECURRENCE));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.EVIDENCE_ADDED,
                user.getId(), LessonEvidenceKind.RECURRENCE, evidence.getId(), lessonId, organizationId);
        return lessonMapper.toEvidenceCreatedResponse(evidence.getId());
    }

    /**
     * Without a transaction, for the reasons of {@link #admitCreate(User)}. The token is charged
     * before its user, so the refused lessons of one runaway token never use up the lessons of its
     * user's other machines.
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void admitCreate(MachinePrincipal principal) {
        Optional<Duration> tokenWait = lessonDeliveryRateLimiter.tryChargeProposal(principal.tokenId());
        if (tokenWait.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_PROPOSAL_RATE_LIMITED,
                    principal.machineId(), principal.tokenId(), LessonConstant.DELIVERY_PROPOSALS_PER_MINUTE);
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED,
                    Map.of(LessonConstant.FIELD_LIMIT, LessonConstant.DELIVERY_PROPOSALS_PER_MINUTE,
                            LessonConstant.FIELD_POLICY, LessonConstant.POLICY_TOKEN_LESSONS_PER_MINUTE), tokenWait.get());
        }
        Optional<Duration> userWait = lessonDeliveryRateLimiter.tryChargeUserLesson(principal.userId());
        if (userWait.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_PROPOSAL_USER_RATE_LIMITED,
                    principal.machineId(), principal.userId(), LessonConstant.USER_LESSONS_PER_MINUTE);
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED,
                    Map.of(LessonConstant.FIELD_LIMIT, LessonConstant.USER_LESSONS_PER_MINUTE,
                            LessonConstant.FIELD_POLICY, LessonConstant.POLICY_USER_LESSONS_PER_MINUTE), userWait.get());
        }
    }

    /**
     * The repository a lesson of a checkout belongs to. Without one the lesson could only fall back
     * to the whole organization, which only --repo-wide may ask for.
     */
    private UUID requireCheckoutRepository(UUID organizationId, String remoteUrl) {
        return lessonQueryService.findCheckoutRepository(organizationId, remoteUrl)
                .map(RepositoryResponse::id)
                .orElseThrow(() -> new NotFoundException(ExceptionDomainKayaError.NOT_LESSON_FOUND,
                        Map.of(LessonConstant.FIELD_REMOTE_URL, LessonConstant.REMOTE_URL_UNKNOWN_MESSAGE)));
    }

    private boolean isAdmin(User user, UUID organizationId) {
        return organizationAccessQueryService.verifyTenantAccess(user, organizationId).getRole()
                .isAtLeast(OrganizationMemberRole.ADMIN);
    }

    private String lessonUrlOf(UUID lessonId) {
        String webUrl = deliveryProposalProperties.webUrl();
        String origin = webUrl.endsWith(LessonConstant.URL_PATH_SEPARATOR)
                ? webUrl.substring(0, webUrl.length() - LessonConstant.URL_PATH_SEPARATOR.length())
                : webUrl;
        return origin + LessonConstant.LESSON_PAGE_PATH + lessonId;
    }

    /**
     * A lesson names a repository of its own organization that is not archived, or none. Lessons
     * and archived repositories follow the same rule as proposals: an archived repository takes no
     * new content.
     */
    private void requireWritableRepository(UUID organizationId, UUID repositoryId) {
        if (repositoryId == null) {
            return;
        }
        RepositoryResponse repository = repositoryQueryService.getRepositories(organizationId).stream()
                .filter(candidate -> candidate.id().equals(repositoryId))
                .findFirst()
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.REPOSITORY_NOT_IN_ORGANIZATION,
                            repositoryId, organizationId);
                    return new NotFoundException(ExceptionDomainKayaError.NOT_LESSON_FOUND,
                            Map.of(LessonConstant.FIELD_REPOSITORY_ID, repositoryId.toString()));
                });
        if (repository.status() == RepositoryStatus.ARCHIVED) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.REPOSITORY_ARCHIVED,
                    repositoryId, organizationId);
            throw new ValidationException(ExceptionDomainKayaError.VAL_REPOSITORY_ARCHIVED,
                    Map.of(LessonConstant.FIELD_REPOSITORY_ID, repositoryId.toString()));
        }
    }
}
