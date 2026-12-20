package com.korur.oba.apps.kaya.lesson.mapper;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.enums.UserKind;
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

/**
 * Maps lessons to responses and requests to lessons. A lesson keeps plain ids of other domains, so
 * the names of its repository, author and reviewer, its session, its recurrence count and what the
 * signed-in user may do with it are resolved by the caller, for a whole page at once, and passed in.
 */
@Mapper(componentModel = "spring")
public interface LessonMapper {

    @Mapping(target = "userKind", ignore = true)
    LessonReferenceResponse toReferenceResponse(UUID id, String name);

    /**
     * A reference to a user a lesson names, with its {@link UserKind}, so the lesson pages can mark agents.
     *
     * @param id       the user
     * @param name     the display name; null for a user who left the organization
     * @param userKind whether the user is a person or an agent; null when no longer known
     * @return the reference
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    LessonReferenceResponse toUserReferenceResponse(UUID id, String name, UserKind userKind);

    LessonSessionResponse toSessionResponse(Session session);

    @Mapping(target = "id", source = "lesson.id")
    @Mapping(target = "title", source = "lesson.title")
    @Mapping(target = "repository", source = "repository")
    @Mapping(target = "user", source = "user")
    @Mapping(target = "session", source = "session")
    @Mapping(target = "canEdit", source = "canEdit")
    @Mapping(target = "status", source = "lesson.status")
    @Mapping(target = "decidedBy", source = "decidedBy")
    @Mapping(target = "decidedAt", source = "lesson.decidedAt")
    @Mapping(target = "decisionReason", source = "lesson.decisionReason")
    @Mapping(target = "recurrences", source = "recurrences")
    @Mapping(target = "canDecide", source = "canDecide")
    @Mapping(target = "claudeSessionId", source = "claudeSessionId")
    LessonListResponse toListResponse(Lesson lesson, LessonReferenceResponse repository, LessonReferenceResponse user,
            String claudeSessionId, LessonSessionResponse session, boolean canEdit, LessonReferenceResponse decidedBy, long recurrences,
            boolean canDecide);

    @Mapping(target = "id", source = "lesson.id")
    @Mapping(target = "title", source = "lesson.title")
    @Mapping(target = "repository", source = "repository")
    @Mapping(target = "user", source = "user")
    @Mapping(target = "session", source = "session")
    @Mapping(target = "canEdit", source = "canEdit")
    @Mapping(target = "status", source = "lesson.status")
    @Mapping(target = "decidedBy", source = "decidedBy")
    @Mapping(target = "decidedAt", source = "lesson.decidedAt")
    @Mapping(target = "decisionReason", source = "lesson.decisionReason")
    @Mapping(target = "recurrences", source = "recurrences")
    @Mapping(target = "canDecide", source = "canDecide")
    @Mapping(target = "evidence", source = "evidence")
    @Mapping(target = "claudeSessionId", source = "claudeSessionId")
    LessonDetailResponse toDetailResponse(Lesson lesson, LessonReferenceResponse repository, LessonReferenceResponse user,
            String claudeSessionId, LessonSessionResponse session, boolean canEdit, LessonReferenceResponse decidedBy, long recurrences,
            boolean canDecide, List<LessonEvidenceResponse> evidence);

    /**
     * One event of a lesson for its reviewer. The user arrives as a reference the service resolved,
     * because the entity holds only the id and the name comes from the organization's members. The
     * session id arrives apart from the evidence, because the service leaves it out for a reader who
     * may not read that user's sessions.
     */
    @Mapping(target = "id", source = "evidence.id")
    @Mapping(target = "createdAt", source = "evidence.createdAt")
    @Mapping(target = "claudeSessionId", source = "claudeSessionId")
    @Mapping(target = "user", source = "user")
    LessonEvidenceResponse toEvidenceResponse(LessonEvidence evidence, LessonReferenceResponse user, String claudeSessionId);

    LessonFiltersResponse toFiltersResponse(List<LessonReferenceResponse> repositories, List<LessonReferenceResponse> users);

    @Mapping(target = "body", ignore = true)
    LessonDeliveryResponse toDeliveryResponse(LessonDeliveryProjection lesson, String repository, boolean changed);

    /** A lesson of a searched list, with its text. */
    LessonDeliveryResponse toDeliveryResponse(Lesson lesson, String repository, boolean changed);

    LessonDelivery toDelivery(Page<LessonDeliveryResponse> lessons, String etag);

    LessonDeliveryCreatedResponse toDeliveryCreatedResponse(UUID id, String url);

    /**
     * The answer to a recorded recurrence, see
     * {@link com.korur.oba.apps.kaya.lesson.service.LessonService#addEvidence}: its id only.
     */
    LessonEvidenceCreatedResponse toEvidenceCreatedResponse(UUID id);

    @Mapping(target = "title", source = "request.title")
    @Mapping(target = "body", source = "request.body")
    @Mapping(target = "repositoryId", source = "repositoryId")
    LessonRequest toLessonRequest(LessonDeliveryRequest request, UUID repositoryId);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "title", source = "request.title")
    @Mapping(target = "body", source = "request.body")
    @Mapping(target = "repositoryId", source = "request.repositoryId")
    @Mapping(target = "organizationId", source = "organizationId")
    @Mapping(target = "userId", source = "userId")
    @Mapping(target = "claudeSessionId", source = "claudeSessionId")
    @Mapping(target = "status", source = "status")
    @Mapping(target = "decidedByUserId", ignore = true)
    @Mapping(target = "decidedAt", ignore = true)
    @Mapping(target = "decisionReason", ignore = true)
    Lesson toEntity(LessonRequest request, UUID organizationId, UUID userId, String claudeSessionId, LessonStatus status);

    /**
     * A full update: a null repository moves the lesson to the whole organization. The status and the
     * decision are left to the service, which decides them by the role of the editor.
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "userId", ignore = true)
    @Mapping(target = "claudeSessionId", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "decidedByUserId", ignore = true)
    @Mapping(target = "decidedAt", ignore = true)
    @Mapping(target = "decisionReason", ignore = true)
    void updateEntity(@MappingTarget Lesson lesson, LessonRequest request);

    /** The event that led to a lesson a machine adds, recorded with the lesson. */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "lessonId", source = "lessonId")
    @Mapping(target = "userId", source = "userId")
    @Mapping(target = "kind", source = "kind")
    @Mapping(target = "source", source = "request.source")
    @Mapping(target = "url", source = "request.url")
    @Mapping(target = "excerpt", source = "request.excerpt")
    @Mapping(target = "claudeSessionId", source = "request.claudeSessionId")
    LessonEvidence toEvidence(LessonDeliveryRequest request, UUID lessonId, UUID userId, LessonEvidenceKind kind);

    /** A later event an approved lesson would have prevented. */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "lessonId", source = "lessonId")
    @Mapping(target = "userId", source = "userId")
    @Mapping(target = "kind", source = "kind")
    @Mapping(target = "source", source = "request.source")
    @Mapping(target = "url", source = "request.url")
    @Mapping(target = "excerpt", source = "request.excerpt")
    @Mapping(target = "claudeSessionId", source = "request.claudeSessionId")
    LessonEvidence toEvidence(LessonEvidenceRequest request, UUID lessonId, UUID userId, LessonEvidenceKind kind);
}
