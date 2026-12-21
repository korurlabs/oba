package com.korur.oba.shrine.mention.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.constant.MentionExceptionLogConstant;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.exception.ExceptionDomainMentionError;
import com.korur.oba.shrine.mention.helper.MentionProviderRegistry;
import com.korur.oba.shrine.mention.provider.MentionProvider;

/**
 * Purpose:
 * The mention rules that need another domain: app access to the target's type and its provider's read check.
 *
 * Bigger picture:
 * Every refusal answers 404, like a missing object, because a 403 would confirm that the object exists.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class MentionValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MentionValidator.class);

    private final MentionProviderRegistry mentionProviderRegistry;
    private final AppAccessQueryService appAccessQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Accepts a target only when the caller may open its app and its provider returns it as readable.
     *
     * Bigger picture:
     * Every read of a target's mentions passes here first, so a caller learns nothing about an unreadable one.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the request
     * @param user           the acting user
     * @param type           the mention entity type of the target
     * @param id             the target entity ID
     * @throws NotFoundException MEN_NOT_001 when the app is closed to the caller or the target is unreadable
     */
    public void ensureTargetReadable(UUID organizationId, User user, MentionEntityType type, UUID id) {
        App app = type.findApp().orElse(null);
        if (app != null && !appAccessQueryService.hasAppAccess(organizationId, user.getId(), app)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MentionExceptionLogConstant.TARGET_APP_CLOSED,
                    type, id, app);
            throw new NotFoundException(ExceptionDomainMentionError.NOT_MENTION_TARGET_FOUND);
        }
        MentionProvider provider = mentionProviderRegistry.findProvider(type);
        Map<UUID, MentionTargetSummary> readableTargets = provider.resolveReadable(user, organizationId, List.of(id));
        if (!readableTargets.containsKey(id)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MentionExceptionLogConstant.TARGET_NOT_FOUND,
                    type, id);
            throw new NotFoundException(ExceptionDomainMentionError.NOT_MENTION_TARGET_FOUND);
        }
    }
}
