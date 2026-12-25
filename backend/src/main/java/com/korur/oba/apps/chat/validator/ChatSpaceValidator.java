package com.korur.oba.apps.chat.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

/**
 * Purpose:
 * Validator for chat spaces.
 *
 * Bigger picture:
 * The space query service decides who sees a space and calls this validator
 * to refuse the others; the space service checks a new space's members and
 * the organization's space limit here, refuses an update based on an
 * outdated version, keeps a space that still holds a live channel from
 * being deleted, and lets only owners and admins take someone else off a
 * space. It depends on nothing but logging, so the space query
 * service, which the channel and pull request share services reach, can use
 * it without a constructor cycle through the wider chat validator.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-25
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
     * Ensures every user named on a space is an ACTIVE member of its
     * organization, so a space never names someone who left or has not joined.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param userIds  the users to name on the space
     * @param statuses the membership status of each user who has a membership
     * @throws ValidationException VAL_CHAT_SPACE_MEMBER_INVALID for the first user who is no active member
     */
    public void ensureSpaceMembersActive(Collection<UUID> userIds, Map<UUID, OrganizationMemberStatus> statuses) {
        // Every user to name is checked, in the order asked.
        for (UUID userId : userIds) {
            // A user without a membership, or with one that is not ACTIVE, is refused.
            if (statuses.get(userId) != OrganizationMemberStatus.ACTIVE) {
                loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                        ChatExceptionLogConstant.CHAT_SPACE_MEMBER_NOT_ACTIVE, userId);
                throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_MEMBER_INVALID);
            }
        }
    }

    /**
     * Ensures an organization stays within its space limit before it gets
     * another space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param liveSpaces the number of live spaces it has now
     * @throws ValidationException VAL_CHAT_SPACE_LIMIT_REACHED when it already has the most allowed
     */
    public void ensureSpaceLimitNotReached(int liveSpaces) {
        // An organization at the limit gets no further space.
        if (liveSpaces >= ChatConstant.MAX_SPACES_PER_ORGANIZATION) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_SPACE_LIMIT_REACHED,
                    liveSpaces);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_LIMIT_REACHED);
        }
    }

    /**
     * Ensures a space holds no live channel before it is deleted: its
     * channels would stay readable only by owners and admins.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param spaceId       the space
     * @param holdsChannels true when a live channel is in the space
     * @throws ConflictException STA_CHAT_SPACE_NOT_EMPTY while the space holds a channel
     */
    public void ensureSpaceEmpty(UUID spaceId, boolean holdsChannels) {
        // A space that still holds a live channel is kept.
        if (holdsChannels) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_SPACE_NOT_EMPTY,
                    spaceId);
            throw new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_NOT_EMPTY);
        }
    }

    /**
     * Ensures a user may take someone off a space's list: owners and admins
     * remove anyone, every other member only themselves, which is leaving.
     * The refusal answers a request the client does not offer, so it is
     * logged at warn.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param spaceId      the space
     * @param callerId     the caller
     * @param ownerOrAdmin true when the caller owns or administers the organization
     * @param userId       the user to take off the list
     * @throws ForbiddenException SEC_CHAT_SPACE_MEMBER_REMOVE_REFUSED when a member or guest removes someone else
     */
    public void ensureCanRemoveSpaceMember(UUID spaceId, UUID callerId, boolean ownerOrAdmin, UUID userId) {
        // An owner or admin decides who reads the space.
        if (ownerOrAdmin) {
            return;
        }
        // Anyone else may only take themselves off the list.
        if (!callerId.equals(userId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_SPACE_MEMBER_REMOVE_REFUSED, spaceId, userId);
            throw new ForbiddenException(ExceptionDomainKazanError.SEC_CHAT_SPACE_MEMBER_REMOVE_REFUSED);
        }
    }

    /**
     * Purpose:
     * Ensures an update of a space is based on its stored version.
     *
     * Bigger picture:
     * The space service locks the space row first, so a second update based
     * on the same version waits, then sees the raised version and is refused
     * here instead of failing on Hibernate's optimistic lock. The refusal is a
     * client conflict, not refused access, so it is logged at info.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param space   the stored space
     * @param version the version the client read
     * @throws ConflictException STA_CHAT_SPACE_VERSION_OUTDATED when another update was stored since
     */
    public void ensureSpaceVersionCurrent(ChatSpace space, long version) {
        // A version other than the stored one means another admin changed the space since the client read it.
        if (version != space.getVersion()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_SPACE_VERSION_OUTDATED,
                    space.getId(), version, space.getVersion());
            throw new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_VERSION_OUTDATED);
        }
    }
}
