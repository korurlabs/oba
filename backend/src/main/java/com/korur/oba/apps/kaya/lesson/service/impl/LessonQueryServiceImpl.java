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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.lesson.constant.LessonConstant;
import com.korur.oba.apps.kaya.lesson.constant.service.LessonServiceLogConstant;
import com.korur.oba.apps.kaya.lesson.dto.derived.LessonDelivery;
import com.korur.oba.apps.kaya.lesson.dto.internal.LessonReaderViewInternal;
import com.korur.oba.apps.kaya.lesson.dto.projection.LessonDeliveryProjection;
import com.korur.oba.apps.kaya.lesson.dto.projection.LessonDeliveryStateProjection;
import com.korur.oba.apps.kaya.lesson.dto.projection.LessonRecurrenceCountProjection;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonDeliveryQueryRequest;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonQueryRequest;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonDeliveryResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonDetailResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonFiltersResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonListResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.embedded.LessonEvidenceResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.embedded.LessonReferenceResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.embedded.LessonSessionResponse;
import com.korur.oba.apps.kaya.lesson.entity.Lesson;
import com.korur.oba.apps.kaya.lesson.entity.LessonEvidence;
import com.korur.oba.apps.kaya.lesson.enums.LessonDecision;
import com.korur.oba.apps.kaya.lesson.enums.LessonEvidenceKind;
import com.korur.oba.apps.kaya.lesson.enums.LessonEvidenceSource;
import com.korur.oba.apps.kaya.lesson.enums.LessonStatus;
import com.korur.oba.apps.kaya.lesson.helper.LessonDeliveryRateLimiter;
import com.korur.oba.apps.kaya.lesson.helper.LessonEtagHelper;
import com.korur.oba.apps.kaya.lesson.mapper.LessonMapper;
import com.korur.oba.apps.kaya.lesson.repository.LessonEvidenceRepository;
import com.korur.oba.apps.kaya.lesson.repository.LessonRepository;
import com.korur.oba.apps.kaya.lesson.service.LessonQueryService;
import com.korur.oba.apps.kaya.lesson.specification.LessonSpecification;
import com.korur.oba.apps.kaya.lesson.validator.LessonValidator;
import com.korur.oba.apps.kaya.machine.dto.MachinePrincipal;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.enums.RepositoryStatus;
import com.korur.oba.apps.kaya.repository.helper.RemoteUrlHelper;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.session.dto.internal.SessionReaderInternal;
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
    private final LessonEvidenceRepository lessonEvidenceRepository;
    private final SessionQueryService sessionQueryService;
    private final KayaUserQueryService kayaUserQueryService;
    private final RepositoryQueryService repositoryQueryService;
    private final UserAccessHelper userAccessHelper;
    private final LessonDeliveryRateLimiter lessonDeliveryRateLimiter;
    private final LessonMapper lessonMapper;
    private final LoggingService loggingService;
    private final SortResolver sortResolver;

    /**
     * A page of the web list, above all one with a search, passes over the lessons of the
     * organization like a read of the CLI, so it ends at the same time limit, in the transaction and
     * in PostgreSQL.
     *
     * Every member sees every lesson, but a lesson's session belongs to the session history of the
     * member who recorded it: below ADMIN, the session and its id are left out unless the caller may
     * read that session, and a filter by a session the caller may not read lists nothing.
     */
    @Override
    @Transactional(readOnly = true, timeout = LessonConstant.DELIVERY_READ_TIMEOUT_SECONDS)
    public Page<LessonListResponse> listLessons(User user, UUID organizationId, LessonQueryRequest request) {
        lessonRepository.limitStatementTime(LessonConstant.DELIVERY_STATEMENT_TIMEOUT);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.LISTING_LESSONS, organizationId, request);

        Pageable pageable = checkedPage(organizationId, request.getPage(), request.getAmount(),
                LessonConstant.LIST_MAX_AMOUNT, sortResolver.toSort(request));
        // Whose sessions the caller may read, decided once for the whole page.
        SessionReaderInternal reader = sessionQueryService.getReader(user, organizationId);
        // The lessons of the page; none when the caller filters by a session they may not read.
        Page<Lesson> lessons = findListedLessons(organizationId, request, pageable, reader);

        // The sessions of the page and the caller's role, read once for the whole page instead of once per lesson.
        List<Lesson> content = lessons.getContent();
        Map<String, Session> sessions = sessionQueryService.findEntitiesBySessionIds(organizationId,
                selectClaudeSessionIds(content));
        boolean admin = reader.readsEverySession();
        Set<UUID> ownedAgentIds = ownedAgentIds(user, organizationId, admin);
        // What the caller sees of each lesson and may do with it; the mapper only copies these decisions.
        Map<UUID, LessonReaderViewInternal> readerViews = buildReaderViews(user, content, sessions, reader, admin,
                ownedAgentIds);
        // How often a later event repeated each lesson, from the lesson's own evidence.
        Map<UUID, Long> recurrences = recurrencesOf(selectLessonIds(content));

        // The mapper reads the repositories and users of the page once and builds one row per lesson.
        List<LessonListResponse> rows = lessonMapper.toListResponses(content, readerViews, recurrences);
        return new PageImpl<>(rows, lessons.getPageable(), lessons.getTotalElements());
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
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED, userWait.get());
        }
        Optional<Duration> organizationWait = lessonDeliveryRateLimiter.tryChargeOrganizationRead(organizationId);
        if (organizationWait.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.READ_ORGANIZATION_RATE_LIMITED,
                    user.getId(), organizationId, LessonConstant.DELIVERY_ORGANIZATION_READS_PER_MINUTE);
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED, organizationWait.get());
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
                userReferences(userIds, kayaUserQueryService.getDisplayNames(organizationId, userIds),
                        kayaUserQueryService.getKinds(userIds)));
    }

    @Override
    public LessonDetailResponse getLesson(User user, UUID organizationId, UUID lessonId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.READING_LESSON, lessonId, organizationId);
        return toDetailResponse(user, organizationId, getEntity(organizationId, lessonId));
    }

    @Override
    public LessonDetailResponse toDetailResponse(User user, UUID organizationId, Lesson lesson) {
        return toDetailResponse(user, organizationId, lesson,
                lessonEvidenceRepository.findTop50ByLessonIdOrderByCreatedAtDescIdDesc(lesson.getId()));
    }

    /**
     * The response of a lesson with the given evidence, so the machine show can leave the evidence out.
     * The session parts follow the reader rule of {@link #listLessons}, and so does the evidence: its
     * session ids, and the HUMAN_CORRECTION items whose excerpt quotes a session, show only for users
     * whose sessions the caller may read.
     */
    private LessonDetailResponse toDetailResponse(User user, UUID organizationId, Lesson lesson,
            List<LessonEvidence> evidence) {
        Map<UUID, String> userNames = kayaUserQueryService.getDisplayNames(organizationId,
                Stream.concat(Stream.of(lesson.getUserId(), lesson.getDecidedByUserId()),
                                evidence.stream().map(LessonEvidence::getUserId))
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet()));
        // Whether each named user is a person or an agent, read in one query for the lesson and its evidence.
        Map<UUID, UserKind> userKinds = kayaUserQueryService.getKinds(userNames.keySet());
        // Whose sessions the caller may read, decided once for the lesson and its evidence.
        SessionReaderInternal reader = sessionQueryService.getReader(user, organizationId);
        boolean admin = reader.readsEverySession();
        // The session that recorded the lesson, when Kaya knows it.
        Session session = findLessonSession(organizationId, lesson);
        // Whether the caller may read that session, decided once for both session fields.
        boolean sessionReadable = isSessionReadable(lesson, session, reader);
        // The evidence the caller may see, with session ids only of users whose sessions they may read.
        List<LessonEvidenceResponse> evidenceResponses = buildVisibleEvidence(evidence, userNames, userKinds, reader);
        return lessonMapper.toDetailResponse(lesson,
                reference(lesson.getRepositoryId(), repositoryNames(organizationId)),
                userReference(lesson.getUserId(), userNames, userKinds),
                readableClaudeSessionId(lesson, sessionReadable),
                readableSession(session, sessionReadable),
                canEdit(user, lesson, admin),
                userReference(lesson.getDecidedByUserId(), userNames, userKinds),
                recurrencesOf(List.of(lesson.getId())).getOrDefault(lesson.getId(), 0L),
                canDecide(user, lesson, admin, ownedAgentIds(user, organizationId, admin)),
                evidenceResponses);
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

        LessonDeliveryStateProjection state = lessonRepository.findDeliveryState(organizationId, repositoryId,
                LessonStatus.APPROVED.name());
        String pagedEtag = LessonEtagHelper.pagedEtagOf(state);
        if (request.getEtag() != null && !LessonEtagHelper.matches(request.getEtag(), pagedEtag)) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_LESSONS_CHANGED,
                    repositoryId, organizationId, page, principal.machineId());
            throw new ConflictException(ExceptionDomainKayaError.VAL_LESSONS_CHANGED);
        }
        // A page at or past the end is empty without a query, which also keeps a page number far past
        // the end from reaching the database as an offset beyond the int range.
        List<LessonDeliveryProjection> rows = pageable.getOffset() >= state.getTotal() ? List.of()
                : lessonRepository.findDeliveryLessons(organizationId, repositoryId, LessonStatus.APPROVED,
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
                LessonEtagHelper.pagedEtagOf(lessonRepository.findDeliveryState(organizationId, repositoryId,
                        LessonStatus.APPROVED.name())))) {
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
        UUID organizationId = principal.organizationId();
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.READING_LESSON, lessonId, organizationId);
        Lesson lesson = getDeliveredEntity(principal, lessonId);
        // The excerpts of the evidence are for reviewers in the web app; a session never reads them.
        return toDetailResponse(getActingUser(principal), organizationId, lesson, List.of());
    }

    @Override
    public Lesson getDeliveredEntity(MachinePrincipal principal, UUID lessonId) {
        Lesson lesson = getEntity(principal.organizationId(), lessonId);
        if (lesson.getStatus() == LessonStatus.APPROVED) {
            return lesson;
        }
        // The same 404 as an unknown id, so a checkout learns nothing of lessons still in review.
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.LESSON_NOT_DELIVERED,
                lessonId, principal.organizationId(), lesson.getStatus(), principal.machineId());
        throw new NotFoundException(ExceptionDomainKayaError.NOT_LESSON_FOUND,
                Map.of(LessonConstant.FIELD_LESSON_ID, lessonId.toString()));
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
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED, tokenWait.get());
        }
        Optional<Duration> userWait = lessonDeliveryRateLimiter.tryChargeUserRead(principal.userId());
        if (userWait.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_USER_RATE_LIMITED,
                    principal.machineId(), principal.userId(), LessonConstant.DELIVERY_USER_READS_PER_MINUTE);
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED, userWait.get());
        }
        Optional<Duration> organizationWait = lessonDeliveryRateLimiter.tryChargeOrganizationRead(principal.organizationId());
        if (organizationWait.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.DELIVERY_ORGANIZATION_RATE_LIMITED,
                    principal.machineId(), principal.organizationId(), LessonConstant.DELIVERY_ORGANIZATION_READS_PER_MINUTE);
            throw new TooManyRequestsException(ExceptionDomainKayaError.SEC_RATE_LIMITED, organizationWait.get());
        }
    }

    /**
     * The lessons of a page of the list. Below ADMIN, a filter by a session that Kaya does not know or
     * that the caller may not read lists no lessons, so the filter tells nothing of another member's
     * sessions; an OWNER or ADMIN filters by any session id.
     */
    private Page<Lesson> findListedLessons(UUID organizationId, LessonQueryRequest request, Pageable pageable,
            SessionReaderInternal reader) {
        String sessionId = request.getSessionId();
        boolean filtersBySession = sessionId != null && !sessionId.isBlank();
        if (filtersBySession && !reader.readsEverySession()) {
            Optional<Session> session = sessionQueryService.findEntityBySessionId(organizationId, sessionId);
            if (session.isEmpty() || !reader.canRead(session.get().getUserId())) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.SESSION_FILTER_NOT_READABLE);
                return Page.empty(pageable);
            }
        }
        Page<Lesson> lessons = lessonRepository.findAll(LessonSpecification.filterBy(organizationId, request), pageable);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.LISTED_LESSONS,
                lessons.getNumberOfElements());
        return lessons;
    }

    /** The Claude Code session ids the page's lessons name, for the one query that reads their sessions. */
    private static Set<String> selectClaudeSessionIds(List<Lesson> lessons) {
        Set<String> claudeSessionIds = new HashSet<>();
        // A lesson written outside a session names none.
        for (Lesson lesson : lessons) {
            if (lesson.getClaudeSessionId() != null) {
                claudeSessionIds.add(lesson.getClaudeSessionId());
            }
        }
        return claudeSessionIds;
    }

    /** The ids of the page's lessons, for the one query that counts their recurrences. */
    private static List<UUID> selectLessonIds(List<Lesson> lessons) {
        List<UUID> lessonIds = new ArrayList<>();
        // Every lesson of the page is counted in the one query.
        for (Lesson lesson : lessons) {
            lessonIds.add(lesson.getId());
        }
        return lessonIds;
    }

    /**
     * What the caller sees of each lesson of the page and may do with it. Whether the session shows is decided
     * once for both session fields, so the id and the session never disagree.
     */
    private static Map<UUID, LessonReaderViewInternal> buildReaderViews(User user, List<Lesson> lessons,
            Map<String, Session> sessions, SessionReaderInternal reader, boolean admin, Set<UUID> ownedAgentIds) {
        Map<UUID, LessonReaderViewInternal> readerViews = new HashMap<>();
        for (Lesson lesson : lessons) {
            // The session that recorded the lesson, shown only where the caller may read it.
            Session session = findListedSession(lesson, sessions);
            boolean sessionReadable = isSessionReadable(lesson, session, reader);
            Session readableSession = null;
            if (sessionReadable) {
                readableSession = session;
            }
            readerViews.put(lesson.getId(), new LessonReaderViewInternal(
                    readableClaudeSessionId(lesson, sessionReadable), readableSession,
                    canEdit(user, lesson, admin), canDecide(user, lesson, admin, ownedAgentIds)));
        }
        return readerViews;
    }

    /** The session that recorded a lesson of the list, or null when none did or Kaya does not know it. */
    private static Session findListedSession(Lesson lesson, Map<String, Session> sessions) {
        if (lesson.getClaudeSessionId() == null) {
            return null;
        }
        return sessions.get(lesson.getClaudeSessionId());
    }

    /** The session that recorded the lesson, or null when none did or Kaya does not know it. */
    private Session findLessonSession(UUID organizationId, Lesson lesson) {
        if (lesson.getClaudeSessionId() == null) {
            return null;
        }
        return sessionQueryService.findEntityBySessionId(organizationId, lesson.getClaudeSessionId()).orElse(null);
    }

    /**
     * Whether the caller may see the session of a lesson. A session Kaya knows is judged by the user it
     * is recorded under; one Kaya does not know by the lesson's author, who recorded the lesson in it.
     */
    private static boolean isSessionReadable(Lesson lesson, Session session, SessionReaderInternal reader) {
        if (session != null) {
            return reader.canRead(session.getUserId());
        }
        return reader.canRead(lesson.getUserId());
    }

    /** The session id of the lesson, or null when it has none or the caller may not read the session. */
    private static String readableClaudeSessionId(Lesson lesson, boolean sessionReadable) {
        if (!sessionReadable) {
            return null;
        }
        return lesson.getClaudeSessionId();
    }

    /** The session of the lesson, or null when Kaya does not know it or the caller may not read it. */
    private LessonSessionResponse readableSession(Session session, boolean sessionReadable) {
        if (session == null || !sessionReadable) {
            return null;
        }
        return lessonMapper.toSessionResponse(session);
    }

    /**
     * The evidence of a lesson as the caller may see it. The session id of an item shows only when the
     * caller may read the sessions of the user who sent it. A HUMAN_CORRECTION item quotes that
     * session in its excerpt, so for such a user it is left out entirely; the other items quote a pull
     * request, a CI run or a plan review, which every member sees, and stay without the session id.
     */
    private List<LessonEvidenceResponse> buildVisibleEvidence(List<LessonEvidence> evidence, Map<UUID, String> userNames,
            Map<UUID, UserKind> userKinds, SessionReaderInternal reader) {
        List<LessonEvidenceResponse> visibleEvidence = new ArrayList<>();
        for (LessonEvidence item : evidence) {
            boolean sessionReadable = reader.canRead(item.getUserId());
            if (!sessionReadable && item.getSource() == LessonEvidenceSource.HUMAN_CORRECTION) {
                continue;
            }
            String claudeSessionId = null;
            if (sessionReadable) {
                claudeSessionId = item.getClaudeSessionId();
            }
            LessonReferenceResponse sender = null;
            if (item.getUserId() != null) {
                sender = lessonMapper.toUserReferenceResponse(item.getUserId(), userNames.get(item.getUserId()),
                        userKinds.get(item.getUserId()));
            }
            visibleEvidence.add(lessonMapper.toEvidenceResponse(item, sender, claudeSessionId));
        }
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LessonServiceLogConstant.EVIDENCE_VISIBLE,
                visibleEvidence.size(), evidence.size());
        return visibleEvidence;
    }

    /**
     * The edit rule of a lesson without the refusal: its author, or an ADMIN or OWNER. It is the
     * rule LessonService applies, so the page offers Edit and Delete exactly when the API accepts them.
     */
    private static boolean canEdit(User user, Lesson lesson, boolean admin) {
        return admin || user.getId().equals(lesson.getUserId());
    }

    /**
     * The decision rule of {@link com.korur.oba.apps.kaya.lesson.service.LessonService#decide} without
     * the refusals: a person who is ADMIN or OWNER, who neither wrote the lesson nor owns the agent
     * that did, while a {@link LessonDecision} applies to its status. The page offers the decision
     * buttons exactly when the API accepts at least one of them.
     */
    private static boolean canDecide(User user, Lesson lesson, boolean admin, Set<UUID> ownedAgentIds) {
        return admin && !AgentValidator.isAgent(user) && !LessonValidator.isOwnLesson(user, lesson, ownedAgentIds)
                && Arrays.stream(LessonDecision.values()).anyMatch(decision -> decision.appliesTo(lesson.getStatus()));
    }

    /**
     * The agents the user owns, which canDecide needs only for a person who is ADMIN or OWNER; anyone
     * else decides nothing, so their agents are not looked up.
     */
    private Set<UUID> ownedAgentIds(User user, UUID organizationId, boolean admin) {
        return admin && !AgentValidator.isAgent(user) ? userAccessHelper.findOwnedAgentIds(user, organizationId) : Set.of();
    }

    /**
     * The RECURRENCE evidence of each lesson recorded after its last decision, or since its creation
     * when nobody decided on it, counted in one query by
     * {@link LessonEvidenceRepository#countSinceDecision}; a lesson without any reads as absent, so
     * callers default it to 0.
     */
    private Map<UUID, Long> recurrencesOf(List<UUID> lessonIds) {
        if (lessonIds.isEmpty()) {
            return Map.of();
        }
        return lessonEvidenceRepository.countSinceDecision(lessonIds, LessonEvidenceKind.RECURRENCE).stream()
                .collect(Collectors.toMap(LessonRecurrenceCountProjection::getLessonId,
                        LessonRecurrenceCountProjection::getRecurrences));
    }

    private Map<UUID, String> repositoryNames(UUID organizationId) {
        return repositoryQueryService.getRepositories(organizationId).stream()
                .collect(Collectors.toMap(RepositoryResponse::id, RepositoryResponse::name, (first, second) -> first));
    }

    private LessonReferenceResponse reference(UUID id, Map<UUID, String> names) {
        return id == null ? null : lessonMapper.toReferenceResponse(id, names.get(id));
    }

    /** A reference to a user of a lesson with its name and kind; null when the lesson names no such user. */
    private LessonReferenceResponse userReference(UUID id, Map<UUID, String> names, Map<UUID, UserKind> kinds) {
        // Without a user the lesson names nobody, such as an undecided lesson's decider.
        if (id == null) {
            return null;
        }
        return lessonMapper.toUserReferenceResponse(id, names.get(id), kinds.get(id));
    }

    /** The users of the filter with their names and kinds, in the order of {@link #references}. */
    private List<LessonReferenceResponse> userReferences(Collection<UUID> ids, Map<UUID, String> names,
            Map<UUID, UserKind> kinds) {
        List<LessonReferenceResponse> userReferences = new ArrayList<>();
        // Name every user with its kind, so the filter can mark the agents.
        for (UUID id : ids) {
            userReferences.add(lessonMapper.toUserReferenceResponse(id, names.get(id), kinds.get(id)));
        }
        // By name, unknown names last, then by id, like the repository filter.
        userReferences.sort(Comparator.comparing(LessonReferenceResponse::name,
                Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)).thenComparing(LessonReferenceResponse::id));
        return userReferences;
    }

    private List<LessonReferenceResponse> references(Collection<UUID> ids, Map<UUID, String> names) {
        return ids.stream()
                .map(id -> reference(id, names))
                .sorted(Comparator.comparing(LessonReferenceResponse::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                        .thenComparing(LessonReferenceResponse::id))
                .toList();
    }
}
