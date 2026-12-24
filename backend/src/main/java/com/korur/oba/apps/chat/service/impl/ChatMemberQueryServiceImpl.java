package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.dto.response.ChatMemberResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.mapper.ChatMessageMapper;
import com.korur.oba.apps.chat.repository.ChatChannelMemberRepository;
import com.korur.oba.apps.chat.repository.ChatMessageRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatMemberQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.connect.realtime.service.RealtimeSessionRegistry;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberKindSummaryProjection;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberSummaryProjection;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Implementation of the channel member list.
 *
 * The members come from one projection query of the organization domain,
 * which already keeps only ACTIVE memberships held by ACTIVE accounts, the
 * same set a mention is checked against, so the list never offers a user the
 * server would refuse. Agents are left out unless they are asked for: only
 * the mention list asks, so a person can call on an agent in its thread,
 * and every other list holds only the people of the organization. An agent
 * gets its app access from the same read as a person, which is the rule
 * {@link com.korur.oba.apps.chat.validator.ChatValidator#ensureMentionsAreMembers}
 * checks when the message is sent. Online state is the realtime registry's in-memory
 * snapshot and costs no query. An organization has few enough members that
 * the search and the ordering run in memory. With a channel the list narrows
 * after the channel check: to the readers of a space channel, to the member
 * list of a direct message or group chat, or to the authors of the channel's
 * live messages when only authors are asked for.
 * Whether each listed member may open the channel's app (Kazan for the daily
 * updates and pull requests channels, Chat for every other channel) is read
 * for the whole list with one query, so the mention list can show a member it
 * cannot mention. A list without a channel reports Kazan access in that flag,
 * which the Kazan pull request reviewer pickers read; every mention list names
 * its channel. Whether each member may open Chat is read for the whole list
 * with a second query, whatever channel is named: the direct conversation and
 * channel member pickers also ask without a channel, because the people they
 * offer are not in a channel yet, and the server adds only people with Chat.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatMemberQueryServiceImpl implements ChatMemberQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatMemberQueryServiceImpl.class);
    // The roles that read every space of the organization.
    private static final Set<OrganizationMemberRole> SPACE_WIDE_ROLES = Set.of(OrganizationMemberRole.OWNER,
            OrganizationMemberRole.ADMIN);

    /**
     * Online members first, then by name, then by email; the user ID settles
     * ties, so the order is the same on every call.
     */
    private static final Comparator<ChatMemberResponse> MEMBER_ORDER = Comparator
            .comparing(ChatMemberResponse::online, Comparator.reverseOrder())
            .thenComparing(member -> normalize(member.firstName()))
            .thenComparing(member -> normalize(member.lastName()))
            .thenComparing(member -> normalize(member.email()))
            .thenComparing(ChatMemberResponse::userId);

    private final ChatChannelMemberRepository chatChannelMemberRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatSpaceRepository chatSpaceRepository;
    private final ChatChannelQueryService chatChannelQueryService;
    private final ChatSpaceQueryService chatSpaceQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AppAccessQueryService appAccessQueryService;
    private final RealtimeSessionRegistry realtimeSessionRegistry;
    private final ChatMessageMapper chatMessageMapper;
    private final LoggingService loggingService;

    @Override
    public List<ChatMemberResponse> listMembers(User user, UUID organizationId, String search, UUID channelId,
                                                UUID spaceId, boolean authorsOnly, boolean includeAgents) {
        // Record the start.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_LISTING,
                user.getId(), channelId, spaceId);
        // The users the list is narrowed to after the access check; null leaves every active member in.
        Set<UUID> allowed = resolveListedUserIds(user, organizationId, channelId, spaceId, authorsOnly);
        // The active members left after the agent, narrowing and search filters.
        List<OrganizationMemberKindSummaryProjection> members = selectListedMembers(organizationId, allowed,
                normalize(search), includeAgents);
        // One response per member, online members first.
        List<ChatMemberResponse> responses = buildMemberResponses(organizationId, channelId, members);
        // Record how many members are listed.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_LISTED,
                user.getId(), channelId, spaceId, responses.size());
        return responses;
    }

    /**
     * Keeps the active members of the organization the list shows: agents
     * only when asked for, only the allowed users when the list is narrowed,
     * and only those the search text matches.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private List<OrganizationMemberKindSummaryProjection> selectListedMembers(UUID organizationId, Set<UUID> allowed,
                                                                              String needle, boolean includeAgents) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_SELECTING,
                allowed != null, includeAgents);
        List<OrganizationMemberKindSummaryProjection> members = new ArrayList<>();
        // Each active member is kept or dropped on the three filters.
        for (OrganizationMemberKindSummaryProjection member
                : organizationMemberQueryService.listActiveMemberKindSummaries(organizationId, Instant.now())) {
            boolean agentShown = includeAgents || !UserKind.AGENT.name().equals(member.getKind());
            boolean inList = allowed == null || allowed.contains(member.getUserId());
            // Kept when shown as a person or asked-for agent, in the narrowed list and matching the search.
            if (agentShown && inList && (needle.isEmpty() || matches(member, needle))) {
                members.add(member);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_SELECTED,
                members.size());
        return members;
    }

    /**
     * Builds the response of each listed member with its online state and
     * whether it may open the channel's app and Chat, each read for the
     * whole list with one query, and orders the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private List<ChatMemberResponse> buildMemberResponses(UUID organizationId, UUID channelId,
                                                          List<OrganizationMemberKindSummaryProjection> members) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBER_RESPONSES_BUILDING,
                members.size());
        Set<UUID> online = realtimeSessionRegistry.onlineUserIds(organizationId);
        List<UUID> memberIds = new ArrayList<>();
        // The IDs of the listed members, for the two app access reads.
        for (OrganizationMemberKindSummaryProjection member : members) {
            memberIds.add(member.getUserId());
        }
        Set<UUID> mentionableUserIds = appAccessQueryService.findUserIdsWithAppAccess(organizationId,
                selectReaderApp(channelId), memberIds);
        // Who may open Chat, for the pickers that add people to a conversation or a channel.
        Set<UUID> chatUserIds = appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT, memberIds);
        List<ChatMemberResponse> responses = new ArrayList<>();
        // One response per member.
        for (OrganizationMemberKindSummaryProjection member : members) {
            responses.add(chatMessageMapper.toMemberResponse(member, online.contains(member.getUserId()),
                    mentionableUserIds.contains(member.getUserId()), chatUserIds.contains(member.getUserId())));
        }
        responses.sort(MEMBER_ORDER);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBER_RESPONSES_BUILT,
                responses.size());
        return responses;
    }

    /**
     * The app a listed member must be allowed to open to be mentioned: the
     * named channel's app, or Kazan when no channel is named, which is what
     * the Kazan clients that ask without a channel expect.
     */
    private App selectReaderApp(UUID channelId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBER_READER_APP_SELECTING,
                channelId);
        App readerApp = App.KAZAN;
        if (channelId != null) {
            readerApp = chatChannelQueryService.findReaderApp(channelId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBER_READER_APP_SELECTED,
                channelId, readerApp);
        return readerApp;
    }

    /**
     * Returns the users the list is narrowed to: for a named channel, after
     * its access check, the authors of its live messages when only authors
     * are asked for, the readers of a space channel or the member list of a
     * direct conversation; for a space without a channel, its readers when
     * the reader may see them. Null stands for every active member of the
     * organization: no channel and no space, or a channel without a space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-24
     */
    private Set<UUID> resolveListedUserIds(User user, UUID organizationId, UUID channelId, UUID spaceId,
                                           boolean authorsOnly) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_NARROWING,
                channelId, spaceId, authorsOnly);
        Set<UUID> listed = null;
        // A named channel is checked first, so one the reader may not read is refused as missing.
        if (channelId != null) {
            ChatChannel channel = chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channelId);
            listed = selectChannelListedUserIds(channel, authorsOnly);
        }
        // A space without a channel lists the space's readers.
        if (channelId == null && spaceId != null) {
            listed = resolveSpaceReaderIds(user, organizationId, spaceId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_NARROWED,
                channelId, spaceId, listed != null);
        return listed;
    }

    /**
     * Returns the users a readable channel's list is narrowed to: the
     * authors of its live messages when only authors are asked for, the
     * member list of a direct conversation, the readers of a space channel,
     * or null for a channel without a space, which every member reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Set<UUID> selectChannelListedUserIds(ChatChannel channel, boolean authorsOnly) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_MEMBERS_SELECTING,
                channel.getId(), authorsOnly);
        Set<UUID> listed = null;
        // Only authors asked for: the distinct authors of the channel's live messages.
        if (authorsOnly) {
            listed = new HashSet<>(chatMessageRepository.findAuthorIdsByChannelId(channel.getId()));
        }
        // A direct message's readers are its member list.
        if (!authorsOnly && channel.getVisibility() == ChatChannelVisibility.DIRECT) {
            listed = new HashSet<>(chatChannelMemberRepository.findUserIdsByChannelId(channel.getId()));
        }
        // A space channel's readers are the readers of its space, never the whole organization.
        if (!authorsOnly && channel.getVisibility() != ChatChannelVisibility.DIRECT && channel.getSpaceId() != null) {
            listed = new HashSet<>(chatChannelQueryService.findReaderIds(channel));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_MEMBERS_SELECTED,
                channel.getId(), listed != null);
        return listed;
    }

    /**
     * Returns the readers of a space, by name and through organization
     * groups, when the reader may see them: the space is a live space of the
     * organization and the reader reads it or is an active owner or admin.
     * Anyone else gets an empty list, exactly as for a space that does not
     * exist, so neither the space nor its readers are revealed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Set<UUID> resolveSpaceReaderIds(User user, UUID organizationId, UUID spaceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_SPACE_READERS_FINDING,
                spaceId, user.getId());
        Set<UUID> readers = Set.of();
        boolean liveSpace = chatSpaceRepository.existsByIdAndOrganizationId(spaceId, organizationId);
        // A live space of the organization is shown to its readers and to every owner and admin.
        if (liveSpace && (organizationMemberQueryService.findActiveUserIdsByRoles(organizationId, SPACE_WIDE_ROLES)
                .contains(user.getId()) || chatSpaceQueryService.isMember(spaceId, user.getId()))) {
            readers = new HashSet<>(chatSpaceQueryService.findMemberIds(spaceId));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_SPACE_READERS_FOUND,
                spaceId, user.getId(), readers.size());
        return readers;
    }

    /**
     * Tells whether the search text occurs in the member's first name, last
     * name, full name or email.
     */
    private static boolean matches(OrganizationMemberSummaryProjection member, String needle) {
        String firstName = normalize(member.getFirstName());
        String lastName = normalize(member.getLastName());
        String fullName = firstName + ChatConstant.MEMBER_NAME_SEPARATOR + lastName;
        return fullName.contains(needle) || normalize(member.getEmail()).contains(needle);
    }

    /**
     * Trims and lower-cases text for matching and ordering; null becomes empty.
     */
    private static String normalize(String text) {
        return text == null ? ChatConstant.EMPTY_TEXT : text.trim().toLowerCase(Locale.ROOT);
    }
}
