package com.korur.oba.shrine.organization.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.provider.MentionProvider;
import com.korur.oba.shrine.organization.constant.helper.UserMentionProviderLogConstant;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberKindSummaryProjection;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Finds the members of one organization as mention targets: it searches them for the mention
 * picker, resolves mentioned user ids to labels, and tells which users may read a mention of a
 * member.
 *
 * Bigger picture:
 * Performs no access check. The caller verifies that the acting user is an active member of the
 * organization, holds the role the operation needs and may open the app, also on asynchronous paths
 * such as a listener that runs after the request. Every read is scoped to the given organization
 * through {@link OrganizationMemberQueryService#listActiveMemberKindSummaries}, so a user of another
 * organization or an inactive member never resolves and is never a reader. Agents are members too
 * and can be mentioned like people.
 *
 * The label of a target is the member's first and last name; for a member without either it is
 * the member's email, which members of the organization already see in its member list.
 * Search ignores the acting user, because every active member may mention every active member of
 * the same organization. Every collection argument must be non-null; an empty one reads nothing.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class UserMentionProvider implements MentionProvider {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UserMentionProvider.class);

    /** A user has no page of its own, so its mention links nowhere. */
    private static final String USER_TARGET_PATH = "";

    private static final String NAME_SEPARATOR = " ";

    private static final String EMPTY_TEXT = "";

    /**
     * Targets by label ignoring case, then by id, so equal labels come back in the same order on
     * every call.
     */
    private static final Comparator<MentionTargetSummary> TARGET_ORDER = Comparator
            .comparing((MentionTargetSummary target) -> target.label().toLowerCase(Locale.ROOT))
            .thenComparing(MentionTargetSummary::id);

    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final Clock clock;
    private final LoggingService loggingService;

    /**
     * The kind of entity this provider finds.
     *
     * @return {@link MentionEntityType#USER}
     */
    @Override
    public MentionEntityType type() {
        return MentionEntityType.USER;
    }

    /**
     * Searches the active members of the organization whose label contains the search text,
     * ignoring case. A null or blank text matches every member.
     *
     * @param user   the acting user, not used: every active member may mention every other one
     * @param orgId  the organization whose members are searched
     * @param search the text to find in the label, or null
     * @param amount the most targets to return; below 1 nothing is read
     * @return the matching targets ordered by label ignoring case, then id, at most amount of them
     */
    @Override
    public List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount) {
        // Record what was asked; the search text is left out because it may hold a name.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.TARGETS_SEARCHING,
                amount);
        // Read the organization's active members, unless no target is wanted at all.
        List<OrganizationMemberKindSummaryProjection> activeMembers = findActiveMembers(orgId, amount);
        // Describe every member as a mention target with its display label.
        List<MentionTargetSummary> memberTargets = buildMemberTargets(activeMembers);
        // Keep the members whose label holds the text, in a stable order, up to the amount asked.
        List<MentionTargetSummary> firstMatches = selectFirstMatches(memberTargets, search, amount);
        // Record how many targets the picker gets.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.TARGETS_SEARCHED,
                firstMatches.size());
        return firstMatches;
    }

    /**
     * Resolves the requested user ids that are active members of the organization. An id of another
     * organization, of an inactive member or of an unknown user is left out.
     *
     * @param user  the acting user, not used: every active member may see every other one
     * @param orgId the organization the ids must be active members of
     * @param ids   the user ids to resolve, non-null
     * @return the target of each resolved id, by id
     */
    @Override
    public Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids) {
        // Record how many users were asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.TARGETS_RESOLVING,
                ids.size());
        // Read the organization's active members, unless no user was asked for.
        List<OrganizationMemberKindSummaryProjection> activeMembers = findActiveMembers(orgId, ids.size());
        // Describe every member as a mention target with its display label.
        List<MentionTargetSummary> memberTargets = buildMemberTargets(activeMembers);
        // Keep only the members that were asked for; any other id has no target.
        Map<UUID, MentionTargetSummary> requestedTargets = selectRequestedTargets(memberTargets, ids);
        // Record how many of the asked users resolved.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.TARGETS_RESOLVED,
                ids.size(), requestedTargets.size());
        return requestedTargets;
    }

    /**
     * Tells which of the given users may read a mention of a member: the active members of the
     * organization, and only while the mentioned user is an active member itself.
     *
     * @param orgId    the organization of the mention
     * @param entityId the mentioned user
     * @param userIds  the users who might read the mention, non-null
     * @return the given users who may read it, in the given order; empty when the mentioned user is
     *         not an active member
     */
    @Override
    public Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds) {
        // Record whose mention is checked and for how many users.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.READERS_FILTERING,
                entityId, userIds.size());
        // Read the organization's active members, unless no user is to be checked.
        List<OrganizationMemberKindSummaryProjection> activeMembers = findActiveMembers(orgId, userIds.size());
        // Keep the given users who are active members, while the mentioned user is one too.
        Set<UUID> readers = selectReaders(activeMembers, entityId, userIds);
        // Record how many of the given users may read the mention.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.READERS_FILTERED,
                entityId, userIds.size(), readers.size());
        return readers;
    }

    /**
     * Reads the active members of the organization as of now. Nothing is read when no target is
     * wanted, so an empty request costs no query.
     */
    private List<OrganizationMemberKindSummaryProjection> findActiveMembers(UUID orgId, int wantedCount) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.MEMBERS_FINDING,
                wantedCount);
        // Nothing was asked for, so the members are not read.
        if (wantedCount < 1) {
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.MEMBERS_NOT_READ,
                    wantedCount);
            return List.of();
        }
        List<OrganizationMemberKindSummaryProjection> activeMembers =
                organizationMemberQueryService.listActiveMemberKindSummaries(orgId, Instant.now(clock));
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.MEMBERS_FOUND,
                activeMembers.size());
        return activeMembers;
    }

    /**
     * Describes each member as a user mention target. The label is the trimmed first and last name,
     * or the email when the member has neither.
     */
    private List<MentionTargetSummary> buildMemberTargets(List<OrganizationMemberKindSummaryProjection> members) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                UserMentionProviderLogConstant.MEMBER_TARGETS_BUILDING, members.size());
        List<MentionTargetSummary> memberTargets = new ArrayList<>();
        // Describe every member, in the order the members were read.
        for (OrganizationMemberKindSummaryProjection member : members) {
            String firstName = EMPTY_TEXT;
            // A missing first name counts as empty.
            if (member.getFirstName() != null) {
                firstName = member.getFirstName().trim();
            }
            String lastName = EMPTY_TEXT;
            // A missing last name counts as empty.
            if (member.getLastName() != null) {
                lastName = member.getLastName().trim();
            }
            String label;
            // Show the full name when both parts exist, the one part present otherwise, and the email
            // when the member has no name at all, so every target has something to show.
            if (!firstName.isEmpty() && !lastName.isEmpty()) {
                label = firstName + NAME_SEPARATOR + lastName;
            } else if (!firstName.isEmpty()) {
                label = firstName;
            } else if (!lastName.isEmpty()) {
                label = lastName;
            } else {
                label = member.getEmail();
            }
            memberTargets.add(new MentionTargetSummary(MentionEntityType.USER, member.getUserId(), label,
                    USER_TARGET_PATH));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.MEMBER_TARGETS_BUILT,
                memberTargets.size());
        return memberTargets;
    }

    /**
     * Picks the targets whose label contains the search text ignoring case, orders them by label,
     * then id, and keeps the first amount. A null or blank text matches every target.
     */
    private List<MentionTargetSummary> selectFirstMatches(List<MentionTargetSummary> memberTargets, String search,
                                                          int amount) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                UserMentionProviderLogConstant.FIRST_MATCHES_SELECTING, memberTargets.size(), amount);
        String needle = EMPTY_TEXT;
        // Without a search text every target matches; with one, case and surrounding spaces do not count.
        if (search != null) {
            needle = search.trim().toLowerCase(Locale.ROOT);
        }
        List<MentionTargetSummary> matches = new ArrayList<>();
        // Keep every target whose label holds the text.
        for (MentionTargetSummary target : memberTargets) {
            if (target.label().toLowerCase(Locale.ROOT).contains(needle)) {
                matches.add(target);
            }
        }
        matches.sort(TARGET_ORDER);
        List<MentionTargetSummary> firstMatches = new ArrayList<>();
        // Take the matches in order until the amount asked for is reached.
        for (MentionTargetSummary match : matches) {
            if (firstMatches.size() >= amount) {
                break;
            }
            firstMatches.add(match);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.FIRST_MATCHES_SELECTED,
                firstMatches.size());
        return firstMatches;
    }

    /**
     * Picks the targets whose user was asked for; an asked id without a target stays out.
     */
    private Map<UUID, MentionTargetSummary> selectRequestedTargets(List<MentionTargetSummary> memberTargets,
                                                                   Collection<UUID> ids) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                UserMentionProviderLogConstant.REQUESTED_TARGETS_SELECTING, memberTargets.size(), ids.size());
        Set<UUID> requestedUsers = new HashSet<>(ids);
        Map<UUID, MentionTargetSummary> requestedTargets = new HashMap<>();
        // Keep every member target that was asked for, by its user id.
        for (MentionTargetSummary target : memberTargets) {
            if (requestedUsers.contains(target.id())) {
                requestedTargets.put(target.id(), target);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                UserMentionProviderLogConstant.REQUESTED_TARGETS_SELECTED, requestedTargets.size());
        return requestedTargets;
    }

    /**
     * Picks the given users who are active members, in the given order. When the mentioned user is
     * no active member, nobody may read the mention, so a removed user's mention notifies no one.
     */
    private Set<UUID> selectReaders(List<OrganizationMemberKindSummaryProjection> activeMembers, UUID entityId,
                                    Collection<UUID> userIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.READERS_SELECTING,
                entityId, activeMembers.size(), userIds.size());
        Set<UUID> activeMemberUsers = new HashSet<>();
        // Note every active member of the organization.
        for (OrganizationMemberKindSummaryProjection member : activeMembers) {
            activeMemberUsers.add(member.getUserId());
        }
        Set<UUID> readers = new LinkedHashSet<>();
        // A mention of a user who is no active member has no readers.
        if (!activeMemberUsers.contains(entityId)) {
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.READERS_SELECTED,
                    entityId, readers.size());
            return readers;
        }
        // Keep each given user who is an active member, in the given order.
        for (UUID userId : userIds) {
            if (activeMemberUsers.contains(userId)) {
                readers.add(userId);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, UserMentionProviderLogConstant.READERS_SELECTED,
                entityId, readers.size());
        return readers;
    }
}
