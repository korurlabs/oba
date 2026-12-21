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
 * The mention rules that need another domain: the caller may open the app that owns the target's
 * type, and the target's provider returns it as readable. Each refusal is a client error, logged at
 * info before the throw.
 *
 * Bigger picture:
 * A target in an app closed to the caller answers 404, exactly like a missing or hidden one, because
 * a 403 would confirm that the object exists. The response never tells the caller which rule refused.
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
     * Accepts a mention target only when the caller may open its app and its provider returns it as
     * readable in the organization, or refuses with 404.
     *
     * Bigger picture:
     * Every read of the mentions of one target passes through here first, so a caller learns nothing
     * about an object it may not read.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the request
     * @param user           the acting user
     * @param type           the mention entity type of the target
     * @param id             the target entity ID
     * @throws NotFoundException MEN_NOT_001 when the app is closed to the caller or the target is not
     *                           readable
     */
    public void ensureTargetReadable(UUID organizationId, User user, MentionEntityType type, UUID id) {
        App app = type.findApp().orElse(null);
        if (app != null && !appAccessQueryService.hasAppAccess(organizationId, user.getId(), app)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MentionExceptionLogConstant.TARGET_APP_CLOSED,
                    type, id, app);
            throw new NotFoundException(ExceptionDomainMentionError.NOT_MENTION_TARGET_FOUND);
        }
        MentionProvider provider = mentionProviderRegistry.findProvider(type);
        Map<UUID, MentionTargetSummary> readableTargets = provider.resolveReadable(user, organizationId,
                List.of(id));
        if (!readableTargets.containsKey(id)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, MentionExceptionLogConstant.TARGET_NOT_FOUND,
                    type, id);
            throw new NotFoundException(ExceptionDomainMentionError.NOT_MENTION_TARGET_FOUND);
        }
    }
}
