package com.korur.oba.apps.chat.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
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
 * being deleted, lets only owners and admins take someone else off a
 * space, and checks the organization groups assigned to a space; the space
 * group writes call it to hold a space's group limit and to refuse a
 * rename based on an outdated version, and the order and layout writes to
 * refuse a stale arrangement or one built from an outdated item version; the channel writes keep a channel in a group
 * of its own space. It depends on
 * nothing but logging, so the space query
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
     * Ensures every group to assign to a space is a live group of the space's
     * organization, so a space never reaches people through a group that is
     * missing, deleted or of another organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-25
     * @param requestedGroups the groups to assign
     * @param liveGroups      the live groups of the organization among them
     * @throws NotFoundException NOT_GROUP_FOUND for the first group that is not one of them
     */
    public void ensureSpaceOrganizationGroupsLive(Collection<UUID> requestedGroups, Collection<UUID> liveGroups) {
        // Every group to assign is checked, in the order asked.
        for (UUID groupId : requestedGroups) {
            // A group that is not a live group of the organization is refused.
            if (!liveGroups.contains(groupId)) {
                loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                        ChatExceptionLogConstant.CHAT_SPACE_ORGANIZATION_GROUP_NOT_FOUND, groupId);
                throw new NotFoundException(ExceptionDomainAccessError.NOT_GROUP_FOUND);
            }
        }
    }

    /**
     * Ensures a space stays within its organization group limit once groups
     * are assigned to it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param spaceId    the space
     * @param liveGroups the number of live groups assigned to it, the new ones included
     * @throws ValidationException VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED above the most allowed
     */
    public void ensureSpaceOrganizationGroupLimitNotExceeded(UUID spaceId, int liveGroups) {
        // A space above the limit after the assignment is refused, which rolls the assignment back.
        if (liveGroups > ChatConstant.MAX_ORGANIZATION_GROUPS_PER_SPACE) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED, spaceId, liveGroups);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_SPACE_ORGANIZATION_GROUP_LIMIT_REACHED);
        }
    }

    /**
     * Ensures a group taken off a space was assigned to it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-25
     * @param spaceId the space
     * @param groupId the organization group
     * @param removed how many assignments of the group were taken off the space
     * @throws NotFoundException NOT_CHAT_SPACE_ORGANIZATION_GROUP_FOUND when none was
     */
    public void ensureSpaceOrganizationGroupAssigned(UUID spaceId, UUID groupId, int removed) {
        // Taking off nothing means the group was never assigned to the space.
        if (removed == 0) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_SPACE_ORGANIZATION_GROUP_NOT_ASSIGNED, spaceId, groupId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_SPACE_ORGANIZATION_GROUP_FOUND);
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

    /**
     * Ensures an order names exactly the live items it arranges, each once. One built from an old list
     * would drop an item another admin added, or bring back a removed one, so it is refused and reloaded.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param liveItems    the live items
     * @param orderedItems the items the order names, in order
     * @throws ConflictException STA_CHAT_SPACE_LAYOUT_STALE when the two differ or an item repeats
     */
    public void ensureLayoutCurrent(Collection<UUID> liveItems, List<UUID> orderedItems) {
        // Sorted, the two lists are equal only when the order names every live item exactly once.
        List<UUID> sortedLiveItems = new ArrayList<>(liveItems);
        Collections.sort(sortedLiveItems);
        List<UUID> sortedOrderedItems = new ArrayList<>(orderedItems);
        Collections.sort(sortedOrderedItems);
        // An order that misses a live item, names one that is gone or names one twice was built from an old list.
        if (!sortedLiveItems.equals(sortedOrderedItems)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_SPACE_LAYOUT_STALE,
                    liveItems.size(), orderedItems.size());
            throw new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_LAYOUT_STALE);
        }
    }

    /**
     * Purpose:
     * Ensures one space, group or channel of an order or layout is arranged from its stored version.
     *
     * Bigger picture:
     * An admin who arranges from an old copy would otherwise undo another admin's newer rename, move or
     * arrangement of the item without noticing; the whole save is refused and reloads. The refusal is a
     * client conflict, not refused access, so it is logged at info.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param itemId        the space, group or channel
     * @param storedVersion its stored version
     * @param version       the version the client read
     * @throws ConflictException STA_CHAT_SPACE_VERSION_OUTDATED when the item was changed since
     */
    public void ensureArrangedVersionCurrent(UUID itemId, long storedVersion, long version) {
        // A version other than the stored one means another admin changed the item since the client read it.
        if (version != storedVersion) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_ARRANGED_ITEM_VERSION_OUTDATED, itemId, version, storedVersion);
            throw new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_VERSION_OUTDATED);
        }
    }

    /**
     * Ensures a channel goes only into a group of its own space; a channel
     * without a space (a purpose channel) goes into no group.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-25
     * @param spaceId the channel's space, null for a purpose channel
     * @param group   the group the channel goes into
     * @throws ValidationException VAL_CHAT_CHANNEL_GROUP_SPACE_MISMATCH for a group of another space
     */
    public void ensureChannelSpaceGroup(UUID spaceId, ChatSpaceGroup group) {
        // A group of another space, or any group for a channel without a space, is refused.
        if (!group.getSpaceId().equals(spaceId)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_CHANNEL_SPACE_GROUP_MISMATCH, group.getId(), spaceId);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_GROUP_SPACE_MISMATCH);
        }
    }

    /**
     * Ensures a full channel update of a GENERAL channel names its space. Such
     * a channel always lives in a space, and the update states the whole
     * channel, so a missing space is refused instead of guessed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-25
     * @updated 2026-12-25
     * @param purpose the purpose the update asks for
     * @param spaceId the space the update names, or null
     * @throws ValidationException VAL_CHAT_CHANNEL_SPACE_REQUIRED for a GENERAL channel without a space
     */
    public void ensureGeneralChannelSpaceNamed(ChatChannelPurpose purpose, UUID spaceId) {
        // A GENERAL channel without a named space is refused; a purpose channel names none.
        if (purpose == ChatChannelPurpose.GENERAL && spaceId == null) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, ChatExceptionLogConstant.CHAT_CHANNEL_SPACE_MISSING,
                    purpose);
            throw new ValidationException(ExceptionDomainKazanError.VAL_CHAT_CHANNEL_SPACE_REQUIRED);
        }
    }

    /**
     * Purpose:
     * Ensures a rename of a space group is based on its stored version.
     *
     * Bigger picture:
     * Two admins who rename the same group from the same copy would otherwise overwrite each other
     * silently; the second one is refused and reloads. A concurrent rename that passes this check at the
     * same moment fails at the flush on Hibernate's optimistic lock, which also answers 409. The refusal
     * is a client conflict, not refused access, so it is logged at info.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-25
     * @updated 2026-12-25
     * @param group   the stored group
     * @param version the version the client read
     * @throws ConflictException STA_CHAT_SPACE_GROUP_VERSION_OUTDATED when another rename was stored since
     */
    public void ensureSpaceGroupVersionCurrent(ChatSpaceGroup group, long version) {
        // A version other than the stored one means another admin renamed the group since the client read it.
        if (version != group.getVersion()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    ChatExceptionLogConstant.CHAT_SPACE_GROUP_VERSION_OUTDATED, group.getId(), version,
                    group.getVersion());
            throw new ConflictException(ExceptionDomainKazanError.STA_CHAT_SPACE_GROUP_VERSION_OUTDATED);
        }
    }
}
