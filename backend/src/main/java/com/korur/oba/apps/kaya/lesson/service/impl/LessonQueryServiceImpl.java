package com.korur.oba.apps.kaya.lesson.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.kaya.lesson.constant.LessonConstant;
import com.korur.oba.apps.kaya.lesson.constant.service.LessonServiceLogConstant;
import com.korur.oba.apps.kaya.lesson.dto.derived.LessonDelivery;
import com.korur.oba.apps.kaya.lesson.dto.projection.LessonDeliveryProjection;
import com.korur.oba.apps.kaya.lesson.dto.projection.LessonDeliveryStateProjection;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonDeliveryQueryRequest;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonQueryRequest;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonDeliveryResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonDetailResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonFiltersResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonListResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.embedded.LessonReferenceResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.embedded.LessonSessionResponse;
import com.korur.oba.apps.kaya.lesson.entity.Lesson;
import com.korur.oba.apps.kaya.lesson.helper.LessonDeliveryRateLimiter;
import com.korur.oba.apps.kaya.lesson.helper.LessonEtagHelper;
import com.korur.oba.apps.kaya.lesson.mapper.LessonMapper;
import com.korur.oba.apps.kaya.lesson.repository.LessonRepository;
import com.korur.oba.apps.kaya.lesson.service.LessonQueryService;
import com.korur.oba.apps.kaya.lesson.specification.LessonSpecification;
import com.korur.oba.apps.kaya.machine.dto.MachinePrincipal;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.enums.RepositoryStatus;
import com.korur.oba.apps.kaya.repository.helper.RemoteUrlHelper;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LessonQueryServiceImpl implements LessonQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(LessonQueryServiceImpl.class);
    // The fixed order of the CLI delivery, whose request is not a query request; the web list takes
    // the same order from LessonQueryRequest. The id is the tie-breaker, so pages stay stable.
    private static final Sort NEWEST_FIRST =
            Sort.by(Sort.Direction.DESC, LessonConstant.FIELD_CREATED_AT).and(Sort.by(Sort.Direction.DESC, LessonConstant.FIELD_ID));

    private final LessonRepository lessonRepository;
    private final SessionQueryService sessionQueryService;
    private final KayaUserQueryService kayaUserQueryService;
    private final RepositoryQueryService repositoryQueryService;
    private final OrganizationAccessQueryService organizationAccessQueryService;
    private final LessonDeliveryRateLimiter lessonDeliveryRateLimiter;
    private final LessonMapper lessonMapper;
    private final LoggingService loggingService;
    private final SortResolver sortResolver;

    /**
     * A page of the web list, above all one with a search, passes over the lessons of the
     * organization like a read of the CLI, so it ends at the same time limit, in the transaction and
     * in PostgreSQL.
     */
    @Override
    @Transactional(readOnly = true, timeout = LessonConstant.DELIVERY_READ_TIMEOUT_SECONDS)
    public Page<LessonListResponse> listLessons(User user, UUID organizationId, LessonQueryRequest request) {
        lessonRepository.limitStatementTime(LessonConstant.DELIVERY_STATEMENT_TIMEOUT);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.LISTING_LESSONS, organizationId, request);

        Pageable pageable = checkedPage(organizationId, request.getPage(), request.getAmount(),
                LessonConstant.LIST_MAX_AMOUNT, sortResolver.toSort(request));
        Page<Lesson> lessons = lessonRepository.findAll(LessonSpecification.filterBy(organizationId, request), pageable);

        // The names, the sessions and the role come once for the whole page instead of once per lesson.
        Map<UUID, String> repositoryNames = repositoryNames(organizationId);
        Map<UUID, String> userNames = kayaUserQueryService.getDisplayNames(organizationId,
                lessons.getContent().stream().map(Lesson::getUserId).collect(Collectors.toSet()));
        Map<String, Session> sessions = sessionQueryService.findEntitiesBySessionIds(organizationId,
                lessons.getContent().stream().map(Lesson::getClaudeSessionId).filter(Objects::nonNull).collect(Collectors.toSet()));
        boolean admin = isAdmin(user, organizationId);

        return lessons.map(lesson -> lessonMapper.toListResponse(lesson,
                reference(lesson.getRepositoryId(), repositoryNames),
                reference(lesson.getUserId(), userNames),
                sessionOf(lesson, sessions),
                canEdit(user, lesson, admin)));
    }

    /**
     * Without a transaction, for the reasons of {@link #admitListForCheckout}. The member is charged
     * before the organization, so the refused reads of one person never use up the reads of their
     * colleagues.
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void admitRead(User user, UUID organizationId) {
        Optional<Duration> userWait = lessonDeliveryRateLimiter.tryChargeUserRead(user.getId());
        if (userWait.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.READ_USER_RATE_LIMITED,
                    user.getId(), organizationId, LessonConstant.DELIVERY_USER_READS_PER_MINUTE);
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED,
                    Map.of(LessonConstant.FIELD_LIMIT, LessonConstant.DELIVERY_USER_READS_PER_MINUTE,
                            LessonConstant.FIELD_POLICY, LessonConstant.POLICY_USER_READS_PER_MINUTE), userWait.get());
        }
        Optional<Duration> organizationWait = lessonDeliveryRateLimiter.tryChargeOrganizationRead(organizationId);
        if (organizationWait.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.READ_ORGANIZATION_RATE_LIMITED,
                    user.getId(), organizationId, LessonConstant.DELIVERY_ORGANIZATION_READS_PER_MINUTE);
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED,
                    Map.of(LessonConstant.FIELD_LIMIT, LessonConstant.DELIVERY_ORGANIZATION_READS_PER_MINUTE,
                            LessonConstant.FIELD_POLICY, LessonConstant.POLICY_ORGANIZATION_READS_PER_MINUTE),
                    organizationWait.get());
        }
    }

    /**
     * The filter options pass over the lessons of the organization for their distinct repositories
     * and authors, so they end at the time limit of a page of the list.
     */
    @Override
    @Transactional(readOnly = true, timeout = LessonConstant.DELIVERY_READ_TIMEOUT_SECONDS)
    public LessonFiltersResponse getFilters(UUID organizationId) {
        lessonRepository.limitStatementTime(LessonConstant.DELIVERY_STATEMENT_TIMEOUT);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.READING_FILTERS, organizationId);
        List<UUID> userIds = lessonRepository.findDistinctUserIds(organizationId);
        return lessonMapper.toFiltersResponse(
                references(lessonRepository.findDistinctRepositoryIds(organizationId), repositoryNames(organizationId)),
                references(userIds, kayaUserQueryService.getDisplayNames(organizationId, userIds)));
    }

    @Override
    public LessonDetailResponse getLesson(User user, UUID organizationId, UUID lessonId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.READING_LESSON, lessonId, organizationId);
        return toDetailResponse(user, organizationId, getEntity(organizationId, lessonId));
    }

    @Override
    public LessonDetailResponse toDetailResponse(User user, UUID organizationId, Lesson lesson) {
        Map<UUID, String> userNames = kayaUserQueryService.getDisplayNames(organizationId, List.of(lesson.getUserId()));
        return lessonMapper.toDetailResponse(lesson,
                reference(lesson.getRepositoryId(), repositoryNames(organizationId)),
                reference(lesson.getUserId(), userNames),
                sessionOf(organizationId, lesson),
                canEdit(user, lesson, isAdmin(user, organizationId)));
    }

    @Override
    public Lesson getEntity(UUID organizationId, UUID lessonId) {
        // Looked up within the organization, so a lesson of another organization answers the same
        // 404 as an unknown id.
        return lessonRepository.findByIdAndOrganizationId(lessonId, organizationId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.LESSON_NOT_FOUND, lessonId, organizationId);
            return new NotFoundException(ExceptionDomainKayaError.NOT_LESSON_FOUND,
                    Map.of(LessonConstant.FIELD_LESSON_ID, lessonId.toString()));
        });
    }

    /**
     * Reads the ETag and the page in two statements of one snapshot. Under READ COMMITTED each
     * statement sees the lessons as they are when it starts, so a change between the two would pair
     * a page with the ETag of another state; REPEATABLE READ keeps the snapshot of the first
     * statement for the whole transaction. A transaction that only reads never fails its
     * serialization check in PostgreSQL, so nothing has to be retried.
     *
     * Both statements pass over every applicable lesson, so the transaction ends at
     * {@link LessonConstant#DELIVERY_READ_TIMEOUT_SECONDS}: a read stuck on a lock or on a slow
     * database then answers 503 instead of holding a pooled connection. Its first statement sets
     * {@link LessonConstant#DELIVERY_STATEMENT_TIMEOUT} in PostgreSQL, which also bounds a statement
     * that starts too close to the end for the JDBC limit.
     */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ,
            timeout = LessonConstant.DELIVERY_READ_TIMEOUT_SECONDS)
    public LessonDelivery listForCheckout(MachinePrincipal principal, LessonDeliveryQueryRequest request) {
        lessonRepository.limitStatementTime(LessonConstant.DELIVERY_STATEMENT_TIMEOUT);
        UUID organizationId = principal.organizationId();
        Instant seenAt = parseSince(principal, request.getSince());
        boolean paged = request.getPage() != null;
        int page = paged ? request.getPage() : LessonConstant.DELIVERY_FIRST_PAGE;
        Pageable pageable = checkedPage(organizationId, page, request.getAmount(), LessonConstant.DELIVERY_MAX_AMOUNT,
                NEWEST_FIRST);
        Optional<RepositoryResponse> repository = findCheckoutRepository(organizationId, request.getRemoteUrl());
        UUID repositoryId = repository.map(RepositoryResponse::id).orElse(null);
        String repositoryName = repository.map(RepositoryResponse::name).orElse(null);
        if (isSearch(request.getSearch())) {
            return searchForCheckout(principal, request, seenAt, pageable, repositoryId, repositoryName);
        }
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.READING_DELIVERY, repositoryId, organizationId);

        LessonDeliveryStateProjection state = lessonRepository.findDeliveryState(organizationId, repositoryId);
        String pagedEtag = LessonEtagHelper.pagedEtagOf(state);
        if (request.getEtag() != null && !LessonEtagHelper.matches(request.getEtag(), pagedEtag)) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_LESSONS_CHANGED,
                    repositoryId, organizationId, page, principal.machineId());
            throw new ConflictException(ExceptionDomainKayaError.VAL_LESSONS_CHANGED);
        }
        // A page at or past the end is empty without a query, which also keeps a page number far past
        // the end from reaching the database as an offset beyond the int range.
        List<LessonDeliveryProjection> rows = pageable.getOffset() >= state.getTotal() ? List.of()
                : lessonRepository.findDeliveryLessons(organizationId, repositoryId,
                        PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        List<LessonDeliveryResponse> lessons = rows.stream()
                .map(lesson -> lessonMapper.toDeliveryResponse(lesson,
                        lesson.getRepositoryId() == null ? null : repositoryName,
                        seenAt != null && lesson.getUpdatedAt().isAfter(seenAt)))
                .toList();
        // A CLI that sends no page stores only this page; one that reads every page stores the whole
        // set. Each answer is named by its own form, so an If-None-Match of one never matches the other.
        String etag = paged ? pagedEtag : LessonEtagHelper.unpagedEtagOf(state);
        return lessonMapper.toDelivery(new PageImpl<>(lessons, pageable, state.getTotal()), etag);
    }

    /**
     * Without a transaction: nothing here reads the database, so a refused request never takes a
     * pooled connection, and it is refused before it asks for a place among the reads that run at
     * once. A request refused by a check is not charged.
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void admitListForCheckout(MachinePrincipal principal, LessonDeliveryQueryRequest request) {
        parseSince(principal, request.getSince());
        int page = request.getPage() != null ? request.getPage() : LessonConstant.DELIVERY_FIRST_PAGE;
        if (!isSearch(request.getSearch())) {
            requireEtagAfterFirstPage(principal, page, request.getEtag());
        }
        chargeRead(principal);
    }

    /**
     * A page of the lessons of the checkout whose title or text holds the search, with their text.
     * It passes over every applicable lesson like a page of the list, within the same time limits. An
     * etag that was sent is still compared, so a client that holds one never mixes two states; the
     * answer itself carries none, so a search is never answered 304 nor stored as the list.
     */
    private LessonDelivery searchForCheckout(MachinePrincipal principal, LessonDeliveryQueryRequest request,
            Instant seenAt, Pageable pageable, UUID repositoryId, String repositoryName) {
        UUID organizationId = principal.organizationId();
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.SEARCHING_DELIVERY, repositoryId, organizationId);
        if (request.getEtag() != null && !LessonEtagHelper.matches(request.getEtag(),
                LessonEtagHelper.pagedEtagOf(lessonRepository.findDeliveryState(organizationId, repositoryId)))) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_LESSONS_CHANGED,
                    repositoryId, organizationId, pageable.getPageNumber() + 1, principal.machineId());
            throw new ConflictException(ExceptionDomainKayaError.VAL_LESSONS_CHANGED);
        }
        Page<LessonDeliveryResponse> lessons = lessonRepository.findAll(
                        LessonSpecification.applicableTo(organizationId, repositoryId)
                                .and(LessonSpecification.searchSpecification(request.getSearch())),
                        pageable)
                .map(lesson -> lessonMapper.toDeliveryResponse(lesson,
                        lesson.getRepositoryId() == null ? null : repositoryName,
                        seenAt != null && lesson.getUpdatedAt().isAfter(seenAt)));
        return lessonMapper.toDelivery(lessons, null);
    }

    private static boolean isSearch(String search) {
        return search != null && !search.isBlank();
    }

    @Override
    public LessonDetailResponse getLesson(MachinePrincipal principal, UUID lessonId) {
        return getLesson(getActingUser(principal), principal.organizationId(), lessonId);
    }

    @Override
    public User getActingUser(MachinePrincipal principal) {
        return kayaUserQueryService.getEntityById(principal.userId());
    }

    @Override
    public Optional<RepositoryResponse> findCheckoutRepository(UUID organizationId, String remoteUrl) {
        // Resolved without the throwing lookup of delivery, and the raw remote is neither logged nor
        // echoed: it may carry an access token.
        String normalizedRemoteUrl = RemoteUrlHelper.normalize(remoteUrl);
        Optional<RepositoryResponse> repository = normalizedRemoteUrl == null ? Optional.empty()
                : repositoryQueryService.getRepositories(organizationId).stream()
                        .filter(candidate -> candidate.remoteUrl().equals(normalizedRemoteUrl))
                        .findFirst();
        if (repository.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_REPOSITORY_UNKNOWN, organizationId);
            return repository;
        }
        if (repository.get().status() == RepositoryStatus.ARCHIVED) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.REPOSITORY_ARCHIVED,
                    repository.get().id(), organizationId);
            throw new ValidationException(ExceptionDomainKayaError.VAL_REPOSITORY_ARCHIVED,
                    Map.of(LessonConstant.FIELD_REPOSITORY_ID, repository.get().id().toString()));
        }
        return repository;
    }

    /**
     * A page of lessons in the given order. The request already checks the page and its size, but the
     * page number is subtracted from here, so it is checked again where it is used: a page below the
     * first can never turn into a negative page index, whatever reaches the service, and a page or a
     * size out of range is refused with the field and message of that request check.
     */
    private Pageable checkedPage(UUID organizationId, int page, int amount, int maxAmount, Sort sort) {
        if (page < LessonConstant.MIN_PAGE) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.PAGE_OUT_OF_RANGE, page, amount, organizationId);
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(LessonConstant.FIELD_PAGE, CommonConstant.PAGE_MIN_MESSAGE));
        }
        if (amount < LessonConstant.MIN_AMOUNT || amount > maxAmount) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.PAGE_OUT_OF_RANGE, page, amount, organizationId);
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(LessonConstant.FIELD_AMOUNT,
                            amount < LessonConstant.MIN_AMOUNT ? CommonConstant.AMOUNT_MIN_MESSAGE : LessonConstant.AMOUNT_MAX_MESSAGE));
        }
        return PageRequest.of(page - 1, amount, sort);
    }

    private Instant parseSince(MachinePrincipal principal, String since) {
        if (since == null || since.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(since);
        } catch (DateTimeParseException exception) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_SINCE_INVALID, principal.machineId());
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(LessonConstant.FIELD_SINCE, LessonConstant.SINCE_INVALID_MESSAGE));
        }
    }

    /**
     * Refuses a page after the first without the ETag of page 1: without it a change between the
     * requests would go unnoticed, and the CLI would store pages of two states of the lessons.
     */
    private void requireEtagAfterFirstPage(MachinePrincipal principal, int page, String etag) {
        if (page > LessonConstant.DELIVERY_FIRST_PAGE && etag == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_ETAG_MISSING,
                    page, principal.machineId());
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(LessonConstant.FIELD_ETAG, LessonConstant.ETAG_REQUIRED_MESSAGE));
        }
    }

    /**
     * Charges one read to the token, then to its user and then to its organization, before the read
     * asks for a place among the reads that run at once, so a refused read costs neither a place nor
     * a pass over the lessons, and a client asks for places no more often than its budgets allow.
     * Each budget is charged only
     * once the one before allows the read, so the refused reads of one runaway token never use up
     * the reads of its user's other machines, and those of one person never use up the reads of
     * their colleagues. The user budget is the one a person cannot multiply by creating
     * organizations.
     */
    private void chargeRead(MachinePrincipal principal) {
        Optional<Duration> tokenWait = lessonDeliveryRateLimiter.tryChargeRead(principal.tokenId());
        if (tokenWait.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_RATE_LIMITED,
                    principal.machineId(), principal.tokenId(), LessonConstant.DELIVERY_READS_PER_MINUTE);
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED,
                    Map.of(LessonConstant.FIELD_LIMIT, LessonConstant.DELIVERY_READS_PER_MINUTE,
                            LessonConstant.FIELD_POLICY, LessonConstant.POLICY_TOKEN_READS_PER_MINUTE), tokenWait.get());
        }
        Optional<Duration> userWait = lessonDeliveryRateLimiter.tryChargeUserRead(principal.userId());
        if (userWait.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_USER_RATE_LIMITED,
                    principal.machineId(), principal.userId(), LessonConstant.DELIVERY_USER_READS_PER_MINUTE);
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED,
                    Map.of(LessonConstant.FIELD_LIMIT, LessonConstant.DELIVERY_USER_READS_PER_MINUTE,
                            LessonConstant.FIELD_POLICY, LessonConstant.POLICY_USER_READS_PER_MINUTE), userWait.get());
        }
        Optional<Duration> organizationWait = lessonDeliveryRateLimiter.tryChargeOrganizationRead(principal.organizationId());
        if (organizationWait.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_ORGANIZATION_RATE_LIMITED,
                    principal.machineId(), principal.organizationId(), LessonConstant.DELIVERY_ORGANIZATION_READS_PER_MINUTE);
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED,
                    Map.of(LessonConstant.FIELD_LIMIT, LessonConstant.DELIVERY_ORGANIZATION_READS_PER_MINUTE,
                            LessonConstant.FIELD_POLICY, LessonConstant.POLICY_ORGANIZATION_READS_PER_MINUTE),
                    organizationWait.get());
        }
    }

    private LessonSessionResponse sessionOf(UUID organizationId, Lesson lesson) {
        if (lesson.getClaudeSessionId() == null) {
            return null;
        }
        return sessionQueryService.findEntityBySessionId(organizationId, lesson.getClaudeSessionId())
                .map(lessonMapper::toSessionResponse)
                .orElse(null);
    }

    private LessonSessionResponse sessionOf(Lesson lesson, Map<String, Session> sessions) {
        return lesson.getClaudeSessionId() == null ? null : lessonMapper.toSessionResponse(sessions.get(lesson.getClaudeSessionId()));
    }

    private boolean isAdmin(User user, UUID organizationId) {
        return organizationAccessQueryService.verifyTenantAccess(user, organizationId).getRole().isAtLeast(OrganizationMemberRole.ADMIN);
    }

    /**
     * The edit rule of a lesson without the refusal: its author, or an ADMIN or OWNER. It is the
     * rule LessonService applies, so the page offers Edit and Delete exactly when the API accepts them.
     */
    private static boolean canEdit(User user, Lesson lesson, boolean admin) {
        return admin || user.getId().equals(lesson.getUserId());
    }

    private Map<UUID, String> repositoryNames(UUID organizationId) {
        return repositoryQueryService.getRepositories(organizationId).stream()
                .collect(Collectors.toMap(RepositoryResponse::id, RepositoryResponse::name, (first, second) -> first));
    }

    private LessonReferenceResponse reference(UUID id, Map<UUID, String> names) {
        return id == null ? null : lessonMapper.toReferenceResponse(id, names.get(id));
    }

    private List<LessonReferenceResponse> references(Collection<UUID> ids, Map<UUID, String> names) {
        return ids.stream()
                .map(id -> reference(id, names))
                .sorted(Comparator.comparing(LessonReferenceResponse::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                        .thenComparing(LessonReferenceResponse::id))
                .toList();
    }
}
