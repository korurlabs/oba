package com.korur.oba.apps.kaya.lesson.mapper;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.lesson.dto.derived.LessonDelivery;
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
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Maps lessons to responses and requests to lessons, field by field. A lesson keeps plain ids of
 * other domains, so the names of its repository, author and reviewer, its session, its recurrence
 * count and what the signed-in user may do with it are resolved by the caller, for a whole page at
 * once, and passed in.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class LessonMapper {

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
     * Maps a lesson to its row in the lesson list.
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
     * @return the row
     */
    public LessonListResponse toListResponse(Lesson lesson, LessonReferenceResponse repository,
            LessonReferenceResponse user, String claudeSessionId, LessonSessionResponse session, boolean canEdit,
            LessonReferenceResponse decidedBy, long recurrences, boolean canDecide) {
        return LessonListResponse.builder()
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
                .build();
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
}
