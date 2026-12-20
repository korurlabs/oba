package com.korur.oba.apps.kaya.lesson.mapper;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.lesson.dto.derived.LessonDelivery;
import com.korur.oba.apps.kaya.lesson.dto.internal.LessonReaderViewInternal;
import com.korur.oba.apps.kaya.lesson.dto.projection.LessonDeliveryProjection;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonDeliveryRequest;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonEvidenceRequest;
import com.korur.oba.apps.kaya.lesson.dto.request.LessonRequest;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonDeliveryCreatedResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonDeliveryResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonDetailResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonEvidenceCreatedResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonFiltersResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.LessonListResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.embedded.LessonEvidenceResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.embedded.LessonReferenceResponse;
import com.korur.oba.apps.kaya.lesson.dto.response.embedded.LessonSessionResponse;
import com.korur.oba.apps.kaya.lesson.entity.Lesson;
import com.korur.oba.apps.kaya.lesson.entity.LessonEvidence;
import com.korur.oba.apps.kaya.lesson.enums.LessonEvidenceKind;
import com.korur.oba.apps.kaya.lesson.enums.LessonStatus;
import com.korur.oba.apps.kaya.repository.entity.Repository;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Maps lessons to responses and requests to lessons, field by field. A row of the lesson list names its
 * repository, author and reviewer, which this mapper reads through {@link RepositoryQueryService} and
 * {@link KayaUserQueryService} once per page. The other responses get those names from the caller. The
 * lesson's session, its recurrence count and what the signed-in user may do with it always come from the
 * caller, for the reasons given on {@link #toListResponses}.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class LessonMapper {

    private final RepositoryQueryService repositoryQueryService;
    private final KayaUserQueryService kayaUserQueryService;

    /**
     * A reference to a repository a lesson names, by id and name.
     *
     * @param id   the repository
     * @param name its name; null when the repository is gone
     * @return the reference
     */
    public LessonReferenceResponse toReferenceResponse(UUID id, String name) {
        return LessonReferenceResponse.builder()
                .id(id)
                .name(name)
                .build();
    }

    /**
     * A reference to a user a lesson names, with its {@link UserKind}, so the lesson pages can mark agents.
     *
     * @param id       the user
     * @param name     the display name; null for a user who left the organization
     * @param userKind whether the user is a person or an agent; null when no longer known
     * @return the reference
     */
    public LessonReferenceResponse toUserReferenceResponse(UUID id, String name, UserKind userKind) {
        return LessonReferenceResponse.builder()
                .id(id)
                .name(name)
                .userKind(userKind)
                .build();
    }

    /**
     * The session a lesson came from.
     *
     * @param session the session
     * @return the session reference
     */
    public LessonSessionResponse toSessionResponse(Session session) {
        return LessonSessionResponse.builder()
                .id(session.getId())
                .sessionId(session.getSessionId())
                .title(session.getTitle())
                .build();
    }

    /**
     * Purpose:
     * Maps a page of lessons to the rows of the lesson list, in the page's order. Each row names its
     * repository, its author and its reviewer, with whether each is a person or an agent, and shows the
     * session, the recurrence count and what the reader may do with the lesson.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.kaya.lesson.service.impl.LessonQueryServiceImpl#listLessons}. The repositories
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

        // The authors and reviewers of the page with their names and whether each is a person or an agent
        Set<UUID> userIds = selectUserIds(lessons);
        Map<UUID, String> userNames = kayaUserQueryService.getDisplayNames(organizationId, userIds);
        Map<UUID, UserKind> userKinds = kayaUserQueryService.getKinds(userIds);

        // One row per lesson, in the page's order
        return buildListRows(lessons, repositoryNames, userNames, userKinds, readerViews, recurrences);
    }

    /**
     * Maps a lesson to its detail page, with the events that led to it.
     *
     * @param lesson          the lesson
     * @param repository      its repository; null for a lesson of the whole organization
     * @param user            the user who wrote it
     * @param claudeSessionId its session id; null where the reader may not read that user's sessions
     * @param session         its session; null when unknown or not readable
     * @param canEdit         whether the reader may edit it
     * @param decidedBy       who approved or rejected it; null while undecided
     * @param recurrences     how often a later event repeated it
     * @param canDecide       whether the reader may approve or reject it
     * @param evidence        the events the reader may see
     * @return the detail
     */
    public LessonDetailResponse toDetailResponse(Lesson lesson, LessonReferenceResponse repository,
            LessonReferenceResponse user, String claudeSessionId, LessonSessionResponse session, boolean canEdit,
            LessonReferenceResponse decidedBy, long recurrences, boolean canDecide,
            List<LessonEvidenceResponse> evidence) {
        return LessonDetailResponse.builder()
                .id(lesson.getId())
                .title(lesson.getTitle())
                .body(lesson.getBody())
                .repository(repository)
                .user(user)
                .claudeSessionId(claudeSessionId)
                .createdAt(lesson.getCreatedAt())
                .updatedAt(lesson.getUpdatedAt())
                .canEdit(canEdit)
                .session(session)
                .status(lesson.getStatus())
                .decidedBy(decidedBy)
                .decidedAt(lesson.getDecidedAt())
                .decisionReason(lesson.getDecisionReason())
                .recurrences(recurrences)
                .canDecide(canDecide)
                .evidence(evidence)
                .build();
    }

    /**
     * One event of a lesson for its reviewer. The user arrives as a reference the service resolved,
     * because the entity holds only the id and the name comes from the organization's members. The
     * session id arrives apart from the evidence, because the service leaves it out for a reader who
     * may not read that user's sessions.
     *
     * @param evidence        the event
     * @param user            the user who sent it; null when the event names none
     * @param claudeSessionId its session id; null where the reader may not read it
     * @return the event response
     */
    public LessonEvidenceResponse toEvidenceResponse(LessonEvidence evidence, LessonReferenceResponse user,
            String claudeSessionId) {
        return LessonEvidenceResponse.builder()
                .id(evidence.getId())
                .kind(evidence.getKind())
                .source(evidence.getSource())
                .url(evidence.getUrl())
                .excerpt(evidence.getExcerpt())
                .user(user)
                .claudeSessionId(claudeSessionId)
                .createdAt(evidence.getCreatedAt())
                .build();
    }

    /**
     * Puts together the options of the lesson filter.
     *
     * @param repositories the repositories to filter by
     * @param users        the users to filter by
     * @return the filter options
     */
    public LessonFiltersResponse toFiltersResponse(List<LessonReferenceResponse> repositories,
            List<LessonReferenceResponse> users) {
        return LessonFiltersResponse.builder()
                .repositories(repositories)
                .users(users)
                .build();
    }

    /**
     * A lesson of the titles a checkout reads, without its text: the CLI fetches the text when it needs it.
     *
     * @param lesson     the lesson's title row
     * @param repository the repository name; null for a lesson of the whole organization
     * @param changed    whether it changed since the checkout last read it
     * @return the delivered lesson
     */
    public LessonDeliveryResponse toDeliveryResponse(LessonDeliveryProjection lesson, String repository,
            boolean changed) {
        return LessonDeliveryResponse.builder()
                .id(lesson.getId())
                .title(lesson.getTitle())
                .repository(repository)
                .changed(changed)
                .updatedAt(lesson.getUpdatedAt())
                .build();
    }

    /**
     * A lesson of a searched list, with its text.
     *
     * @param lesson     the lesson
     * @param repository the repository name; null for a lesson of the whole organization
     * @param changed    whether it changed since the checkout last read it
     * @return the delivered lesson
     */
    public LessonDeliveryResponse toDeliveryResponse(Lesson lesson, String repository, boolean changed) {
        return LessonDeliveryResponse.builder()
                .id(lesson.getId())
                .title(lesson.getTitle())
                .body(lesson.getBody())
                .repository(repository)
                .changed(changed)
                .updatedAt(lesson.getUpdatedAt())
                .build();
    }

    /**
     * Puts a page of delivered lessons together with the ETag that stands for all of them.
     *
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
     * The answer to a lesson a machine added: its id and the page to review it on.
     *
     * @param id  the new lesson
     * @param url its page
     * @return the answer
     */
    public LessonDeliveryCreatedResponse toDeliveryCreatedResponse(UUID id, String url) {
        return LessonDeliveryCreatedResponse.builder()
                .id(id)
                .url(url)
                .build();
    }

    /**
     * The answer to a recorded recurrence, see
     * {@link com.korur.oba.apps.kaya.lesson.service.LessonService#addEvidence}: its id only.
     *
     * @param id the new event
     * @return the answer
     */
    public LessonEvidenceCreatedResponse toEvidenceCreatedResponse(UUID id) {
        return LessonEvidenceCreatedResponse.builder()
                .id(id)
                .build();
    }

    /**
     * The lesson a machine sends, as the request a member would write for the repository the
     * checkout belongs to.
     *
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
     * A new lesson as the request describes it. The decision stays empty until a reviewer decides.
     *
     * @param request         the lesson
     * @param organizationId  its organization
     * @param userId          the user who writes it
     * @param claudeSessionId the session it came from; null when written on the page
     * @param status          the status the service chose by the author's role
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
     * A full update: a null repository moves the lesson to the whole organization. The status and the
     * decision are left to the service, which decides them by the role of the editor.
     *
     * @param lesson  the lesson to change
     * @param request the new text and repository
     */
    public void updateEntity(Lesson lesson, LessonRequest request) {
        lesson.setTitle(request.title());
        lesson.setBody(request.body());
        lesson.setRepositoryId(request.repositoryId());
    }

    /**
     * The event that led to a lesson a machine adds, recorded with the lesson.
     *
     * @param request  what the machine sent
     * @param lessonId the new lesson
     * @param userId   the user of the machine
     * @param kind     the kind of event
     * @return the new event
     */
    public LessonEvidence toEvidence(LessonDeliveryRequest request, UUID lessonId, UUID userId,
            LessonEvidenceKind kind) {
        LessonEvidence evidence = new LessonEvidence();
        evidence.setLessonId(lessonId);
        evidence.setUserId(userId);
        evidence.setKind(kind);
        evidence.setSource(request.source());
        evidence.setUrl(request.url());
        evidence.setExcerpt(request.excerpt());
        evidence.setClaudeSessionId(request.claudeSessionId());
        return evidence;
    }

    /**
     * A later event an approved lesson would have prevented.
     *
     * @param request  the event
     * @param lessonId the lesson it repeats
     * @param userId   the user who reports it
     * @param kind     the kind of event
     * @return the new event
     */
    public LessonEvidence toEvidence(LessonEvidenceRequest request, UUID lessonId, UUID userId,
            LessonEvidenceKind kind) {
        LessonEvidence evidence = new LessonEvidence();
        evidence.setLessonId(lessonId);
        evidence.setUserId(userId);
        evidence.setKind(kind);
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

    private Map<UUID, String> findRepositoryNames(UUID organizationId, Set<UUID> repositoryIds) {
        Map<UUID, String> repositoryNames = new HashMap<>();
        // The repositories of the organization among the ids, ARCHIVED ones included, read in one query
        for (Repository repository : repositoryQueryService.getEntitiesByIds(organizationId, repositoryIds)) {
            repositoryNames.put(repository.getId(), repository.getName());
        }
        return repositoryNames;
    }

    private List<LessonListResponse> buildListRows(List<Lesson> lessons, Map<UUID, String> repositoryNames,
            Map<UUID, String> userNames, Map<UUID, UserKind> userKinds,
            Map<UUID, LessonReaderViewInternal> readerViews, Map<UUID, Long> recurrences) {
        List<LessonListResponse> rows = new ArrayList<>();
        // One row per lesson, with the names read for the page and what the reader sees of it
        for (Lesson lesson : lessons) {
            rows.add(buildListRow(lesson, buildReference(lesson.getRepositoryId(), repositoryNames),
                    buildUserReference(lesson.getUserId(), userNames, userKinds),
                    buildUserReference(lesson.getDecidedByUserId(), userNames, userKinds),
                    readerViews.get(lesson.getId()), countRecurrences(lesson, recurrences)));
        }
        return rows;
    }

    private LessonListResponse buildListRow(Lesson lesson, LessonReferenceResponse repository,
            LessonReferenceResponse user, LessonReferenceResponse decidedBy, LessonReaderViewInternal readerView,
            long recurrences) {
        // The session the reader may see; none when Kaya does not know it or the reader may not read it
        LessonSessionResponse session = buildSession(readerView.session());

        return LessonListResponse.builder()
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
                .build();
    }

    private LessonReferenceResponse buildReference(UUID id, Map<UUID, String> names) {
        // A lesson of the whole organization names no repository
        if (id == null) {
            return null;
        }
        return toReferenceResponse(id, names.get(id));
    }

    private LessonReferenceResponse buildUserReference(UUID id, Map<UUID, String> names, Map<UUID, UserKind> kinds) {
        // Without a user the lesson names nobody, such as an undecided lesson's reviewer
        if (id == null) {
            return null;
        }
        return toUserReferenceResponse(id, names.get(id), kinds.get(id));
    }

    private LessonSessionResponse buildSession(Session session) {
        // A session Kaya does not know, or one the reader may not read, is not shown
        if (session == null) {
            return null;
        }
        return toSessionResponse(session);
    }

    private long countRecurrences(Lesson lesson, Map<UUID, Long> recurrences) {
        // A lesson no later event repeated has no count of its own
        Long count = recurrences.get(lesson.getId());
        if (count == null) {
            return 0L;
        }
        return count;
    }
}
