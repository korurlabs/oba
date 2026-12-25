package com.korur.oba.apps.chat.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Validator for chat spaces.
 *
 * Bigger picture:
 * The space query service decides who sees a space and calls this validator
 * to refuse the others; the space group writes call it to hold a space's
 * group limit. It depends on nothing but logging, so the space query
 * service, which the channel and pull request share services reach, can use
 * it without a constructor cycle through the wider chat validator.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class ChatSpaceValidator {

    // Tags every log line of this validator with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatSpaceValidator.class);

    // Records each refusal.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures a user sees a space before its members are listed.
     *
     * Bigger picture:
     * A space the user neither reads nor sees as an owner or admin is
     * reported like a missing one, so its existence is not revealed. The
     * refusal answers a request the client may not make, so it is logged at
     * warn.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param spaceId the space
     * @param userId  the user
     * @param sees    true when the user reads the space or owns or administers the organization
     * @throws NotFoundException NOT_CHAT_SPACE_FOUND when the user does not see the space
     */
    public void ensureSpaceSeen(UUID spaceId, UUID userId, boolean sees) {
        // A space the user does not see answers exactly like a missing one.
        if (!sees) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_SPACE_NOT_READ,
                    spaceId, userId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_FOUND);
        }
    }

    /**
     * Purpose:
     * Ensures a space has room for one more group (section).
     *
     * Bigger picture:
     * A space's channel column stays short enough to scan, so a space holds
     * at most {@link ChatConstant#MAX_GROUPS_PER_SPACE} live groups. The
     * caller counts the groups under the space-row lock. The refusal is a
     * client mistake, so it is logged at info.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param spaceId    the space
     * @param liveGroups the number of live groups the space has now
     * @throws ValidationException VAL_CHAT_SPACE_GROUP_LIMIT_REACHED when the space is at the limit already
     */
    public void ensureSpaceGroupLimitNotReached(UUID spaceId, long liveGroups) {
        // A space at the limit takes no further group.
        if (liveGroups >= ChatConstant.MAX_GROUPS_PER_SPACE) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_SPACE_GROUP_LIMIT_REACHED,
                    spaceId, liveGroups);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_GROUP_LIMIT_REACHED);
        }
    }
}
