package com.korur.oba.apps.skills.lesson.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.net.URI;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.lesson.constant.LessonConstant;
import com.korur.oba.apps.skills.lesson.constant.LessonExceptionLogConstant;
import com.korur.oba.apps.skills.lesson.entity.Lesson;
import com.korur.oba.apps.skills.lesson.enums.LessonDecision;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.constant.SessionConstant;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Refuses the decisions on a lesson that would let a lesson approve itself or skip a step of its
 * review, and the evidence links a reviewer could not trust. A lesson reaches every later session of
 * its scope once it is APPROVED, so neither its author nor the owner of the agent that wrote it
 * decides on it. Each refusal is logged before it is thrown.
 */
@Component
@RequiredArgsConstructor
public class LessonValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(LessonValidator.class);

    private final UserAccessHelper userAccessHelper;
    private final RepositoryQueryService repositoryQueryService;
    private final LoggingService loggingService;

    /**
     * Tells whether the user wrote the lesson, or owns the agent that did. The owner answers for what
     * the agent does, as {@link UserAccessHelper#ownsAgent} has it, so approving the agent's lesson
     * would be approving their own.
     *
     * @param user          the reviewer
     * @param lesson        the lesson
     * @param ownedAgentIds the agents the reviewer owns now, from {@link UserAccessHelper#findOwnedAgentIds}
     * @return true when the reviewer may not decide on the lesson for that reason
     */
    public static boolean isOwnLesson(User user, Lesson lesson, Set<UUID> ownedAgentIds) {
        return user.getId().equals(lesson.getUserId()) || ownedAgentIds.contains(lesson.getUserId());
    }

    /**
     * Ensures the reviewer neither wrote the lesson nor owns the agent that did.
     *
     * @param user           the reviewer
     * @param organizationId the organization of the request
     * @param lesson         the lesson decided on
     * @param decision       the decision the reviewer gives
     * @throws ForbiddenException SKL_LSN_002 naming the lesson
     */
    public void ensureNotOwnLesson(User user, UUID organizationId, Lesson lesson, LessonDecision decision) {
        if (!isOwnLesson(user, lesson, userAccessHelper.findOwnedAgentIds(user, organizationId))) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, LessonExceptionLogConstant.OWN_LESSON_DECISION,
                decision, user.getId(), lesson.getId());
        throw new ForbiddenException(ExceptionDomainSkillsError.LSN_OWN_DECISION,
                Map.of(LessonConstant.FIELD_LESSON_ID, lesson.getId().toString()));
    }

    /**
     * Ensures the decision applies to the lesson's current status, by {@link LessonDecision#appliesTo}.
     *
     * @param user     the reviewer
     * @param lesson   the lesson decided on
     * @param decision the decision the reviewer gives
     * @throws ConflictException SKL_LSN_001 naming the lesson, its status and the decision
     */
    public void ensureDecisionApplies(User user, Lesson lesson, LessonDecision decision) {
        if (decision.appliesTo(lesson.getStatus())) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, LessonExceptionLogConstant.DECISION_NOT_APPLICABLE,
                decision, user.getId(), lesson.getId(), lesson.getStatus());
        throw new ConflictException(ExceptionDomainSkillsError.LSN_NOT_DECIDABLE,
                Map.of(LessonConstant.FIELD_LESSON_ID, lesson.getId().toString(),
                        LessonConstant.FIELD_STATUS, lesson.getStatus().name(),
                        LessonConstant.FIELD_DECISION, decision.name()));
    }

    /**
     * Ensures an evidence link is one a reviewer can open without risk: https, at most
     * {@link LessonConstant#EVIDENCE_URL_MAX_LENGTH} characters, on github.com or on the host of a
     * ticket URL template of one of the organization's repositories. The ticket host is the
     * organization's own setting, so no host of any organization is written into the code.
     *
     * @param user           the user of the machine token that sends the evidence
     * @param organizationId the organization of the machine token
     * @param url            the link, not blank
     * @throws ValidationException SKL_VAL_018 with the reason, never the url, which may carry a token
     */
    public void ensureEvidenceUrlAllowed(User user, UUID organizationId, String url) {
        if (url.length() > LessonConstant.EVIDENCE_URL_MAX_LENGTH) {
            throw evidenceUrlRefused(user, organizationId, LessonConstant.EVIDENCE_URL_TOO_LONG_MESSAGE);
        }
        Optional<URI> uri = parse(url);
        if (uri.isEmpty() || !LessonConstant.EVIDENCE_URL_SCHEME.equals(uri.get().getScheme())
                || uri.get().getHost() == null) {
            throw evidenceUrlRefused(user, organizationId, LessonConstant.EVIDENCE_URL_UNREADABLE_MESSAGE);
        }
        String host = uri.get().getHost().toLowerCase(Locale.ROOT);
        if (LessonConstant.EVIDENCE_URL_GITHUB_HOST.equals(host) || isTicketHost(organizationId, host)) {
            return;
        }
        throw evidenceUrlRefused(user, organizationId, LessonConstant.EVIDENCE_URL_HOST_MESSAGE);
    }

    private boolean isTicketHost(UUID organizationId, String host) {
        return repositoryQueryService.getRepositories(organizationId).stream()
                .filter(repository -> repository.ticketUrlTemplate() != null)
                .map(repository -> parse(repository.ticketUrlTemplate()
                        .replace(SessionConstant.TICKET_URL_KEY_PLACEHOLDER, LessonConstant.TICKET_URL_KEY_STAND_IN)))
                .flatMap(Optional::stream)
                .map(URI::getHost)
                .anyMatch(templateHost -> templateHost != null && host.equals(templateHost.toLowerCase(Locale.ROOT)));
    }

    private ValidationException evidenceUrlRefused(User user, UUID organizationId, String reason) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, LessonExceptionLogConstant.EVIDENCE_URL_REFUSED,
                user.getId(), organizationId, reason);
        return new ValidationException(ExceptionDomainSkillsError.VAL_LESSON_EVIDENCE_URL_INVALID,
                Map.of(LessonConstant.FIELD_URL, reason));
    }

    private static Optional<URI> parse(String url) {
        try {
            return Optional.of(URI.create(url));
        } catch (IllegalArgumentException exception) {
            // rule-10-no-op -- reason: the empty result is the refusal signal of every caller
            return Optional.empty();
        }
    }
}
