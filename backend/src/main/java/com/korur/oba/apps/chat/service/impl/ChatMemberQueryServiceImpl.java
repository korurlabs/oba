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
import java.util.Optional;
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
import com.korur.oba.shrine.organization.entity.OrganizationMember;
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
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatMemberQueryServiceImpl implements ChatMemberQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatMemberQueryServiceImpl.class);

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
        Set<UUID> allowed;
        if (channelId == null && spaceId != null) {
            allowed = resolveSpaceReaderIds(user, organizationId, spaceId);
        } else {
            allowed = resolveListedUserIds(user, organizationId, channelId, authorsOnly);
        }

        String needle = normalize(search);
        Set<UUID> online = realtimeSessionRegistry.onlineUserIds(organizationId);
        List<OrganizationMemberKindSummaryProjection> members = new ArrayList<>();
        List<UUID> memberIds = new ArrayList<>();
        for (OrganizationMemberKindSummaryProjection member
                : organizationMemberQueryService.listActiveMemberKindSummaries(organizationId, Instant.now())) {
            if (!includeAgents && UserKind.AGENT.name().equals(member.getKind())) {
                continue;
            }
            if (allowed != null && !allowed.contains(member.getUserId())) {
                continue;
            }
            if (!needle.isEmpty() && !matches(member, needle)) {
                continue;
            }
            members.add(member);
            memberIds.add(member.getUserId());
        }
        Set<UUID> mentionableUserIds = appAccessQueryService.findUserIdsWithAppAccess(organizationId,
                selectReaderApp(channelId), memberIds);
        // Who may open Chat, for the pickers that add people to a conversation or a channel.
        Set<UUID> chatUserIds = appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT, memberIds);
        List<ChatMemberResponse> responses = new ArrayList<>();
        for (OrganizationMemberKindSummaryProjection member : members) {
            responses.add(chatMessageMapper.toMemberResponse(member, online.contains(member.getUserId()),
                    mentionableUserIds.contains(member.getUserId()), chatUserIds.contains(member.getUserId())));
        }
        responses.sort(MEMBER_ORDER);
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
     * Checks the reader's access to a named channel and returns the users
     * the list is narrowed to: the authors of the channel's live messages
     * when only authors are asked for, the readers of a space channel, the
     * member list of a direct conversation, or null for every active member
     * of the organization when the channel has no space.
     */
    private Set<UUID> resolveListedUserIds(User user, UUID organizationId, UUID channelId, boolean authorsOnly) {
        if (channelId == null) {
            return null;
        }
        ChatChannel channel = chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channelId);
        if (authorsOnly) {
            return new HashSet<>(chatMessageRepository.findAuthorIdsByChannelId(channel.getId()));
        }
        // A direct message's readers are its member list.
        if (channel.getVisibility() == ChatChannelVisibility.DIRECT) {
            return new HashSet<>(chatChannelMemberRepository.findUserIdsByChannelId(channel.getId()));
        }
        // A space channel's readers are the readers of its space, never the whole organization.
        if (channel.getSpaceId() != null) {
            return new HashSet<>(chatChannelQueryService.findReaderIds(channel));
        }
        return null;
    }

    /**
     * Returns the readers of a space, by name and through organization
     * groups, when the reader may see them: the space is a live space of the
     * organization and the reader reads it or is an owner or admin. Anyone
     * else gets an empty list, exactly as for a space that does not exist,
     * so neither the space nor its readers are revealed.
     */
    private Set<UUID> resolveSpaceReaderIds(User user, UUID organizationId, UUID spaceId) {
        if (!chatSpaceRepository.existsByIdAndOrganizationId(spaceId, organizationId)) {
            return Set.of();
        }
        Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId, user.getId());
        boolean ownerOrAdmin = member.isPresent()
                && (member.get().getRole() == OrganizationMemberRole.OWNER
                || member.get().getRole() == OrganizationMemberRole.ADMIN);
        if (!ownerOrAdmin && !chatSpaceQueryService.isMember(spaceId, user.getId())) {
            return Set.of();
        }
        return new HashSet<>(chatSpaceQueryService.findMemberIds(spaceId));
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
