package com.korur.oba.apps.skills.lesson.mapper;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.lesson.constant.LessonConstant;
import com.korur.oba.apps.skills.lesson.dto.derived.LessonDelivery;
import com.korur.oba.apps.skills.lesson.dto.internal.LessonEvidenceViewInternal;
import com.korur.oba.apps.skills.lesson.dto.internal.LessonReaderViewInternal;
import com.korur.oba.apps.skills.lesson.dto.projection.LessonDeliveryProjection;
import com.korur.oba.apps.skills.lesson.dto.request.LessonDeliveryRequest;
import com.korur.oba.apps.skills.lesson.dto.request.LessonEvidenceRequest;
import com.korur.oba.apps.skills.lesson.dto.request.LessonRequest;
import com.korur.oba.apps.skills.lesson.dto.response.LessonDeliveryCreatedResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonDeliveryResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonDetailResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonEvidenceCreatedResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonFiltersResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonListResponse;
import com.korur.oba.apps.skills.lesson.dto.response.embedded.LessonEvidenceResponse;
import com.korur.oba.apps.skills.lesson.dto.response.embedded.LessonReferenceResponse;
import com.korur.oba.apps.skills.lesson.dto.response.embedded.LessonSessionResponse;
import com.korur.oba.apps.skills.lesson.entity.Lesson;
import com.korur.oba.apps.skills.lesson.entity.LessonEvidence;
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceKind;
import com.korur.oba.apps.skills.lesson.enums.LessonStatus;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Purpose:
 * Maps lessons to responses and requests to lessons, field by field, so a reader sees every value a client
 * receives.
 *
 * Bigger picture:
 * A lesson keeps plain ids of other domains. This mapper names them itself: repositories through
 * {@link RepositoryQueryService}, and authors, reviewers and evidence senders with whether each is a person or
 * an agent through {@link SkillsUserQueryService}, once per page or lesson, the repositories of delivered lessons
 * included. The lesson's session, its recurrence count, its evidence and what the signed-in user may do with it
 * always come from the caller, for the reasons given on {@link #toListResponses}.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class LessonMapper {

    // Filter options by name, unknown names last, then by id, so the order stays the same between reads.
    private static final Comparator<LessonReferenceResponse> BY_NAME_THEN_ID = Comparator
            .comparing(LessonReferenceResponse::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
            .thenComparing(LessonReferenceResponse::id);

    private final RepositoryQueryService repositoryQueryService;
    private final SkillsUserQueryService skillsUserQueryService;
    private final DeliveryProposalProperties deliveryProposalProperties;

    /**
     * Purpose:
     * Maps a page of lessons to the rows of the lesson list, in the page's order. Each row names its
     * repository, its author and its reviewer, with whether each is a person or an agent, and shows the
     * session, the recurrence count and what the reader may do with the lesson.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.skills.lesson.service.impl.LessonQueryServiceImpl#listLessons}. The repositories
     * and users of the whole page are read in one lookup per kind, however many lessons it holds. What depends
     * on the reader comes from the caller: the session reader rule needs each lesson's session to decide
     * whether the reader may see it, so the caller reads the sessions and decides, together with the edit and
     * decide rules. The recurrence counts come from the caller's read of the lesson domain's own evidence
     * table, because a mapper reads no repository and the lesson query service that reads them uses this
     * mapper.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param lessons     the lessons of one organization's page, in the order to keep
     * @param readerViews what the reader sees of each lesson and may do with it, by lesson id
     * @param recurrences how often a later event repeated each lesson, by lesson id; a lesson never repeated
     *                    has no entry
     * @return one row per lesson, in the same order
     */
    public List<LessonListResponse> toListResponses(List<Lesson> lessons,
            Map<UUID, LessonReaderViewInternal> readerViews, Map<UUID, Long> recurrences) {
        // The organization of the page; every lesson of one page belongs to it
        UUID organizationId = selectOrganizationId(lessons);

        // The names of the repositories the page names, in one lookup
        Map<UUID, String> repositoryNames = findRepositoryNames(organizationId, selectRepositoryIds(lessons));

        // The authors and reviewers of the page with their names and whether each is a person or an agent; a person
        // who left keeps both, since the lesson they wrote or decided stays theirs
        Set<UUID> userIds = selectUserIds(lessons);
        Map<UUID, String> userNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, userIds);
        Map<UUID, UserKind> userKinds = skillsUserQueryService.getKinds(organizationId, userIds);

        // One row per lesson, in the page's order
        return buildListRows(lessons, repositoryNames, userNames, userKinds, readerViews, recurrences);
    }

    /**
     * Purpose:
     * Maps a lesson to its detail page: the lesson with its repository, author and reviewer by name, the session
     * and what the reader may do with the lesson, its recurrence count and the events that led to it.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.lesson.service.impl.LessonQueryServiceImpl} for the web page and
     * for the CLI's show. The repository and every user the page names, the evidence senders included, are read
     * here in one lookup per kind. What depends on the reader comes from the caller, for the reasons given on
     * {@link #toListResponses}: the session and what the reader may do, and which events the reader may see with
     * which session ids. The events and the recurrence count come from the lesson domain's own evidence table,
     * which the lesson query service reads and this mapper cannot reach without a bean cycle.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param lesson      the lesson
     * @param readerView  what the reader sees of the lesson and may do with it
     * @param evidence    the events the reader may see, newest first, each with the session id the reader may see
     * @param recurrences how often a later event repeated the lesson
     * @return the lesson's detail page as the reader may see it
     */
    public LessonDetailResponse toDetailResponse(Lesson lesson, LessonReaderViewInternal readerView,
            List<LessonEvidenceViewInternal> evidence, long recurrences) {
        // The repository by name, ARCHIVED ones included; a lesson of the whole organization names none
        Map<UUID, String> repositoryNames = findRepositoryNames(lesson.getOrganizationId(),
                selectRepositoryIds(List.of(lesson)));
        LessonReferenceResponse repository = buildRepositoryReference(lesson.getRepositoryId(), repositoryNames);

        // The author, the reviewer and the senders of the events with their names and whether each is a person
        // or an agent, one lookup each; a person who left keeps both, since what they wrote stays theirs
        Set<UUID> userIds = selectUserIds(List.of(lesson));
        userIds.addAll(selectEvidenceUserIds(evidence));
        Map<UUID, String> userNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(lesson.getOrganizationId(),
                userIds);
        Map<UUID, UserKind> userKinds = skillsUserQueryService.getKinds(lesson.getOrganizationId(), userIds);
        LessonReferenceResponse user = buildUserReference(lesson.getUserId(), userNames, userKinds);
        LessonReferenceResponse decidedBy = buildUserReference(lesson.getDecidedByUserId(), userNames, userKinds);

        // The session the reader may see; none when Skills does not know it or the reader may not read it
        LessonSessionResponse session = buildSession(readerView.session());

        return LessonDetailResponse.builder()
                .id(lesson.getId())
                .title(lesson.getTitle())
                .body(lesson.getBody())
                .repository(repository)
                .user(user)
                .claudeSessionId(readerView.claudeSessionId())
                .createdAt(lesson.getCreatedAt())
                .updatedAt(lesson.getUpdatedAt())
                .canEdit(readerView.canEdit())
                .session(session)
                .status(lesson.getStatus())
                .decidedBy(decidedBy)
                .decidedAt(lesson.getDecidedAt())
                .decisionReason(lesson.getDecisionReason())
                .recurrences(recurrences)
                .canDecide(readerView.canDecide())
                .evidence(buildEvidenceRows(evidence, userNames, userKinds))
                .build();
    }

    /**
     * Purpose:
     * Maps the repositories and authors of an organization's lessons to the options of the lesson filter, each
     * by name and sorted by it, and each author with whether it is a person or an agent.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.lesson.service.impl.LessonQueryServiceImpl#getFilters} with the
     * distinct ids its lessons name, which the lesson query service reads from the lesson domain's own table.
     * The names are read here in one lookup per kind, ARCHIVED repositories included, so a lesson of an archived
     * repository can still be found.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the lessons
     * @param repositoryIds  the distinct repositories the lessons name
     * @param userIds        the distinct authors of the lessons
     * @return the options, each list sorted by name with unknown names last, then by id
     */
    public LessonFiltersResponse toFiltersResponse(UUID organizationId, List<UUID> repositoryIds,
            List<UUID> userIds) {
        // The repositories by name, in one lookup
        Map<UUID, String> repositoryNames = findRepositoryNames(organizationId, repositoryIds);

        // The authors with their display names and whether each is a person or an agent; an author who left stays an
        // option, by name, as long as a lesson of theirs is listed
        Map<UUID, String> userNames = skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, userIds);
        Map<UUID, UserKind> userKinds = skillsUserQueryService.getKinds(organizationId, userIds);

        // A repository has no kind; only the authors are marked as a person or an agent
        return LessonFiltersResponse.builder()
                .repositories(buildFilterOptions(repositoryIds, repositoryNames, Map.of()))
                .users(buildFilterOptions(userIds, userNames, userKinds))
                .build();
    }

    /**
     * Purpose:
     * Maps a page of the lesson titles a checkout reads to delivered lessons, in the page's order, without their
     * text: the CLI fetches the text when it needs it. Each names its repository and says whether it changed
     * since the checkout last read the lessons.
     *
     * Bigger picture:
     * Called inside the delivery transaction of
     * {@link com.korur.oba.apps.skills.lesson.service.impl.LessonQueryServiceImpl#listForCheckout}. The repository
     * names are read here in one lookup, however many lessons the page holds. The organization comes from the
     * caller because a title row carries no organization id; it is the scope of that lookup. The moment the
     * checkout last read the lessons comes from the caller, which takes it from the checkout's request and refuses
     * a malformed one; Skills stores it nowhere, so it exists only for this read.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the checkout, the scope of the repository lookup
     * @param lessons        the title rows of one page, in the order to keep
     * @param seenAt         when the checkout last read the lessons; null on its first read
     * @return one delivered lesson per row, in the same order
     */
    public List<LessonDeliveryResponse> toDeliveryResponses(UUID organizationId,
            List<LessonDeliveryProjection> lessons, Instant seenAt) {
        // The names of the repositories the page names, in one lookup, ARCHIVED ones included
        Map<UUID, String> repositoryNames = findRepositoryNames(organizationId, selectDeliveredRepositoryIds(lessons));

        // One delivered lesson per row, in the page's order
        return buildDeliveryRows(lessons, repositoryNames, seenAt);
    }

    /**
     * Purpose:
     * Maps a page of the lessons a checkout's search found to delivered lessons, in the page's order, with their
     * text. Each names its repository and says whether it changed since the checkout last read the lessons.
     *
     * Bigger picture:
     * Called inside the delivery transaction of
     * {@link com.korur.oba.apps.skills.lesson.service.impl.LessonQueryServiceImpl#listForCheckout} for a searched
     * list. The repository names are read here in one lookup, however many lessons the page holds. The moment the
     * checkout last read the lessons comes from the caller, for the reason given on {@link #toDeliveryResponses}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param lessons the lessons of one organization's page, in the order to keep
     * @param seenAt  when the checkout last read the lessons; null on its first read
     * @return one delivered lesson per lesson, in the same order
     */
    public List<LessonDeliveryResponse> toSearchedDeliveryResponses(List<Lesson> lessons, Instant seenAt) {
        // The organization of the page; every lesson of one page belongs to it
        UUID organizationId = selectOrganizationId(lessons);

        // The names of the repositories the page names, in one lookup, ARCHIVED ones included
        Map<UUID, String> repositoryNames = findRepositoryNames(organizationId, selectRepositoryIds(lessons));

        // One delivered lesson per lesson, in the page's order, with its text
        return buildSearchedDeliveryRows(lessons, repositoryNames, seenAt);
    }

    /**
     * Purpose:
     * Puts a page of delivered lessons together with the ETag that stands for all of them.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.lesson.service.impl.LessonQueryServiceImpl#listForCheckout}. The
     * ETag comes from the caller: it is worked out from the delivery state, a row of the lesson domain's own
     * table, which the service reads before the page to refuse a page of another state with 409. A searched list
     * carries none, so it is never answered 304 nor stored as the list.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param lessons the page
     * @param etag    the ETag; null for a searched list
     * @return the delivery
     */
    public LessonDelivery toDelivery(Page<LessonDeliveryResponse> lessons, String etag) {
        return LessonDelivery.builder()
                .lessons(lessons)
                .etag(etag)
                .build();
    }

    /**
     * Purpose:
     * The answer to a lesson a machine added: its id and the page to review it on.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.lesson.service.LessonService#create} once the lesson is saved, so
     * the CLI can show the member where a person decides on it. The page address is built here from the web
     * address Skills is configured with, {@link DeliveryProposalProperties#webUrl}, and the new lesson's id.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param lesson the new lesson
     * @return the answer
     */
    public LessonDeliveryCreatedResponse toDeliveryCreatedResponse(Lesson lesson) {
        // The page a person reviews the lesson on, under the web address Skills is configured with.
        String url = buildLessonUrl(lesson.getId());

        return LessonDeliveryCreatedResponse.builder()
                .id(lesson.getId())
                .url(url)
                .build();
    }

    /**
     * Purpose:
     * The answer to a recorded recurrence: its id only.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.lesson.service.LessonService#addEvidence} once the event is saved.
     * A machine needs nothing more than the id, so the answer leaves the excerpt and the session out.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param id the new event
     * @return the answer
     */
    public LessonEvidenceCreatedResponse toEvidenceCreatedResponse(UUID id) {
        return LessonEvidenceCreatedResponse.builder()
                .id(id)
                .build();
    }

    /**
     * Purpose:
     * The lesson a machine sends, as the request a member would write for the repository the checkout belongs to.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.lesson.service.LessonService#create}, so a lesson from a checkout
     * is saved by the same chain as one written on the page. The repository comes from the caller: the service
     * decides it from the remote URL of the calling checkout and refuses an unknown or archived repository, a
     * decision about the caller that a mapper does not make.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param request      what the machine sent
     * @param repositoryId the repository of the checkout; null for the whole organization
     * @return the lesson request
     */
    public LessonRequest toLessonRequest(LessonDeliveryRequest request, UUID repositoryId) {
        return LessonRequest.builder()
                .title(request.title())
                .body(request.body())
                .repositoryId(repositoryId)
                .build();
    }

    /**
     * Purpose:
     * A new lesson as the request describes it. The decision stays empty until a reviewer decides.
     *
     * Bigger picture:
     * Called by the lesson service for a lesson written on the page and for one a machine sends. The organization
     * is the one the lesson belongs to, which the request does not carry. The author, the session and the status
     * are decisions the service makes from the caller, not values to look up: the author is the calling user, the
     * session is the one a machine named in its own request, and the status follows from the author's role, while
     * a lesson from a checkout always waits for a person's decision.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param request         the lesson
     * @param organizationId  its organization
     * @param userId          the user who writes it
     * @param claudeSessionId the session it came from; null when written on the page
     * @param status          the status the service chose for the caller
     * @return the new lesson
     */
    public Lesson toEntity(LessonRequest request, UUID organizationId, UUID userId, String claudeSessionId,
            LessonStatus status) {
        Lesson lesson = new Lesson();
        lesson.setTitle(request.title());
        lesson.setBody(request.body());
        lesson.setRepositoryId(request.repositoryId());
        lesson.setOrganizationId(organizationId);
        lesson.setUserId(userId);
        lesson.setClaudeSessionId(claudeSessionId);
        lesson.setStatus(status);
        return lesson;
    }

    /**
     * Purpose:
     * A full update: a null repository moves the lesson to the whole organization.
     *
     * Bigger picture:
     * Called by the lesson service after it checked who may edit the lesson and, for a move, the new repository.
     * The status and the decision are left to the service, which decides them by the role of the editor.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param lesson  the lesson to change
     * @param request the new text and repository
     */
    public void updateEntity(Lesson lesson, LessonRequest request) {
        lesson.setTitle(request.title());
        lesson.setBody(request.body());
        lesson.setRepositoryId(request.repositoryId());
    }

    /**
     * Purpose:
     * The event that led to a lesson a machine adds, recorded with the lesson as its proposal.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.lesson.service.LessonService#create} when the machine sent an
     * event. The lesson and the sender come from the caller: the lesson is the lesson domain's own row the
     * service has just saved, and the sender is the calling user the machine token acts for.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param request  what the machine sent
     * @param lessonId the new lesson
     * @param userId   the user of the machine
     * @return the new event
     */
    public LessonEvidence toEvidence(LessonDeliveryRequest request, UUID lessonId, UUID userId) {
        LessonEvidence evidence = new LessonEvidence();
        evidence.setLessonId(lessonId);
        evidence.setUserId(userId);
        // The event sent with a new lesson is the proposal that led to it
        evidence.setKind(LessonEvidenceKind.PROPOSAL);
        evidence.setSource(request.source());
        evidence.setUrl(request.url());
        evidence.setExcerpt(request.excerpt());
        evidence.setClaudeSessionId(request.claudeSessionId());
        return evidence;
    }

    /**
     * Purpose:
     * A later event an approved lesson would have prevented, recorded as a recurrence.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.skills.lesson.service.LessonService#addEvidence}. The lesson and the
     * reporter come from the caller: the lesson is the delivered lesson the service has just read from the lesson
     * domain's own table, and the reporter is the calling user the machine token acts for.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param request  the event
     * @param lessonId the lesson it repeats
     * @param userId   the user who reports it
     * @return the new event
     */
    public LessonEvidence toEvidence(LessonEvidenceRequest request, UUID lessonId, UUID userId) {
        LessonEvidence evidence = new LessonEvidence();
        evidence.setLessonId(lessonId);
        evidence.setUserId(userId);
        // A later event on an approved lesson counts as a recurrence of it
        evidence.setKind(LessonEvidenceKind.RECURRENCE);
        evidence.setSource(request.source());
        evidence.setUrl(request.url());
        evidence.setExcerpt(request.excerpt());
        evidence.setClaudeSessionId(request.claudeSessionId());
        return evidence;
    }

    private UUID selectOrganizationId(List<Lesson> lessons) {
        // An empty page names no organization; its lookups then have no ids and ask nothing
        if (lessons.isEmpty()) {
            return null;
        }
        return lessons.getFirst().getOrganizationId();
    }

    private Set<UUID> selectRepositoryIds(List<Lesson> lessons) {
        Set<UUID> repositoryIds = new HashSet<>();
        // A lesson of the whole organization names no repository; lessons of the same repository name it once
        for (Lesson lesson : lessons) {
            if (lesson.getRepositoryId() != null) {
                repositoryIds.add(lesson.getRepositoryId());
            }
        }
        return repositoryIds;
    }

    private Set<UUID> selectUserIds(List<Lesson> lessons) {
        Set<UUID> userIds = new HashSet<>();
        // Each lesson's author, and its reviewer once someone approved or rejected it
        for (Lesson lesson : lessons) {
            if (lesson.getUserId() != null) {
                userIds.add(lesson.getUserId());
            }
            if (lesson.getDecidedByUserId() != null) {
                userIds.add(lesson.getDecidedByUserId());
            }
        }
        return userIds;
    }

    private Set<UUID> selectEvidenceUserIds(List<LessonEvidenceViewInternal> evidence) {
        Set<UUID> userIds = new HashSet<>();
        // The sender of each event; an event that names nobody adds none
        for (LessonEvidenceViewInternal item : evidence) {
            if (item.evidence().getUserId() != null) {
                userIds.add(item.evidence().getUserId());
            }
        }
        return userIds;
    }

    private Set<UUID> selectDeliveredRepositoryIds(List<LessonDeliveryProjection> lessons) {
        Set<UUID> repositoryIds = new HashSet<>();
        // A lesson of the whole organization names no repository; lessons of the same repository name it once
        for (LessonDeliveryProjection lesson : lessons) {
            if (lesson.getRepositoryId() != null) {
                repositoryIds.add(lesson.getRepositoryId());
            }
        }
        return repositoryIds;
    }

    private Map<UUID, String> findRepositoryNames(UUID organizationId, Collection<UUID> repositoryIds) {
        Map<UUID, String> repositoryNames = new HashMap<>();
        // The repositories of the organization among the ids, ARCHIVED ones included, read in one query
        for (Repository repository : repositoryQueryService.getEntitiesByIds(organizationId, repositoryIds)) {
            repositoryNames.put(repository.getId(), repository.getName());
        }
        return repositoryNames;
    }

    private LessonReferenceResponse buildRepositoryReference(UUID id, Map<UUID, String> names) {
        // A lesson of the whole organization names no repository
        if (id == null) {
            return null;
        }
        return LessonReferenceResponse.builder()
                .id(id)
                .name(names.get(id))
                .userKind(null)
                .build();
    }

    private LessonReferenceResponse buildUserReference(UUID id, Map<UUID, String> names, Map<UUID, UserKind> kinds) {
        // Without a user the lesson names nobody, such as an undecided lesson's reviewer
        if (id == null) {
            return null;
        }
        return LessonReferenceResponse.builder()
                .id(id)
                .name(names.get(id))
                .userKind(kinds.get(id))
                .build();
    }

    private LessonSessionResponse buildSession(Session session) {
        // A session Skills does not know, or one the reader may not read, is not shown
        if (session == null) {
            return null;
        }
        return LessonSessionResponse.builder()
                .id(session.getId())
                .sessionId(session.getSessionId())
                .title(session.getTitle())
                .build();
    }

    private List<LessonEvidenceResponse> buildEvidenceRows(List<LessonEvidenceViewInternal> evidence,
            Map<UUID, String> userNames, Map<UUID, UserKind> userKinds) {
        List<LessonEvidenceResponse> rows = new ArrayList<>();
        // One row per event the reader may see, in the given order
        for (LessonEvidenceViewInternal item : evidence) {
            // The sender by name and kind; an event that names nobody shows none
            UUID senderId = item.evidence().getUserId();
            LessonReferenceResponse sender = null;
            if (senderId != null) {
                sender = LessonReferenceResponse.builder()
                        .id(senderId)
                        .name(userNames.get(senderId))
                        .userKind(userKinds.get(senderId))
                        .build();
            }
            rows.add(LessonEvidenceResponse.builder()
                    .id(item.evidence().getId())
                    .kind(item.evidence().getKind())
                    .source(item.evidence().getSource())
                    .url(item.evidence().getUrl())
                    .excerpt(item.evidence().getExcerpt())
                    .user(sender)
                    .claudeSessionId(item.claudeSessionId())
                    .createdAt(item.evidence().getCreatedAt())
                    .build());
        }
        return rows;
    }

    private List<LessonReferenceResponse> buildFilterOptions(List<UUID> ids, Map<UUID, String> names,
            Map<UUID, UserKind> kinds) {
        List<LessonReferenceResponse> options = new ArrayList<>();
        // One option per id, by name; an id no longer known keeps its place without a name
        for (UUID id : ids) {
            options.add(LessonReferenceResponse.builder()
                    .id(id)
                    .name(names.get(id))
                    .userKind(kinds.get(id))
                    .build());
        }
        // By name, unknown names last, then by id
        options.sort(BY_NAME_THEN_ID);
        return options;
    }

    private List<LessonDeliveryResponse> buildDeliveryRows(List<LessonDeliveryProjection> lessons,
            Map<UUID, String> repositoryNames, Instant seenAt) {
        List<LessonDeliveryResponse> rows = new ArrayList<>();
        // One delivered lesson per title row, in the given order
        for (LessonDeliveryProjection lesson : lessons) {
            // A lesson of the whole organization names no repository; the map read for the page may refuse a null key
            String repositoryName = null;
            if (lesson.getRepositoryId() != null) {
                repositoryName = repositoryNames.get(lesson.getRepositoryId());
            }
            // A lesson changed for the checkout when it was updated after the checkout last read; on a first read
            // none counts as changed
            boolean changed = seenAt != null && lesson.getUpdatedAt().isAfter(seenAt);
            rows.add(LessonDeliveryResponse.builder()
                    .id(lesson.getId())
                    .title(lesson.getTitle())
                    .body(null)
                    .repository(repositoryName)
                    .changed(changed)
                    .updatedAt(lesson.getUpdatedAt())
                    .build());
        }
        return rows;
    }

    private List<LessonDeliveryResponse> buildSearchedDeliveryRows(List<Lesson> lessons,
            Map<UUID, String> repositoryNames, Instant seenAt) {
        List<LessonDeliveryResponse> rows = new ArrayList<>();
        // One delivered lesson per lesson found, in the given order, with its text
        for (Lesson lesson : lessons) {
            // A lesson of the whole organization names no repository; the map read for the page may refuse a null key
            String repositoryName = null;
            if (lesson.getRepositoryId() != null) {
                repositoryName = repositoryNames.get(lesson.getRepositoryId());
            }
            // A lesson changed for the checkout when it was updated after the checkout last read; on a first read
            // none counts as changed
            boolean changed = seenAt != null && lesson.getUpdatedAt().isAfter(seenAt);
            rows.add(LessonDeliveryResponse.builder()
                    .id(lesson.getId())
                    .title(lesson.getTitle())
                    .body(lesson.getBody())
                    .repository(repositoryName)
                    .changed(changed)
                    .updatedAt(lesson.getUpdatedAt())
                    .build());
        }
        return rows;
    }

    private List<LessonListResponse> buildListRows(List<Lesson> lessons, Map<UUID, String> repositoryNames,
            Map<UUID, String> userNames, Map<UUID, UserKind> userKinds,
            Map<UUID, LessonReaderViewInternal> readerViews, Map<UUID, Long> recurrences) {
        List<LessonListResponse> rows = new ArrayList<>();
        // One row per lesson, with the names read for the page and what the reader sees of it
        for (Lesson lesson : lessons) {
            // A lesson of the whole organization names no repository
            LessonReferenceResponse repository = null;
            if (lesson.getRepositoryId() != null) {
                repository = LessonReferenceResponse.builder()
                        .id(lesson.getRepositoryId())
                        .name(repositoryNames.get(lesson.getRepositoryId()))
                        .userKind(null)
                        .build();
            }
            // The author; a lesson always has one, but a row without one names nobody
            LessonReferenceResponse user = null;
            if (lesson.getUserId() != null) {
                user = LessonReferenceResponse.builder()
                        .id(lesson.getUserId())
                        .name(userNames.get(lesson.getUserId()))
                        .userKind(userKinds.get(lesson.getUserId()))
                        .build();
            }
            // The reviewer, once someone approved or rejected the lesson
            LessonReferenceResponse decidedBy = null;
            if (lesson.getDecidedByUserId() != null) {
                decidedBy = LessonReferenceResponse.builder()
                        .id(lesson.getDecidedByUserId())
                        .name(userNames.get(lesson.getDecidedByUserId()))
                        .userKind(userKinds.get(lesson.getDecidedByUserId()))
                        .build();
            }
            // The session the reader may see; none when Skills does not know it or the reader may not read it
            LessonReaderViewInternal readerView = readerViews.get(lesson.getId());
            LessonSessionResponse session = null;
            if (readerView.session() != null) {
                session = LessonSessionResponse.builder()
                        .id(readerView.session().getId())
                        .sessionId(readerView.session().getSessionId())
                        .title(readerView.session().getTitle())
                        .build();
            }
            // A lesson no later event repeated has no count of its own
            long recurrenceCount = recurrences.getOrDefault(lesson.getId(), 0L);
            rows.add(LessonListResponse.builder()
                    .id(lesson.getId())
                    .title(lesson.getTitle())
                    .body(lesson.getBody())
                    .repository(repository)
                    .user(user)
                    .claudeSessionId(readerView.claudeSessionId())
                    .createdAt(lesson.getCreatedAt())
                    .updatedAt(lesson.getUpdatedAt())
                    .canEdit(readerView.canEdit())
                    .session(session)
                    .status(lesson.getStatus())
                    .decidedBy(decidedBy)
                    .decidedAt(lesson.getDecidedAt())
                    .decisionReason(lesson.getDecisionReason())
                    .recurrences(recurrenceCount)
                    .canDecide(readerView.canDecide())
                    .build());
        }
        return rows;
    }

    private String buildLessonUrl(UUID lessonId) {
        String webUrl = deliveryProposalProperties.webUrl();
        // A configured address may end in a slash; the page path brings its own, so it is dropped once.
        if (webUrl.endsWith(LessonConstant.URL_PATH_SEPARATOR)) {
            String origin = webUrl.substring(0, webUrl.length() - LessonConstant.URL_PATH_SEPARATOR.length());
            return origin + LessonConstant.LESSON_PAGE_PATH + lessonId;
        }
        return webUrl + LessonConstant.LESSON_PAGE_PATH + lessonId;
    }
}
