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
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.dto.response.ChatMemberResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.helper.ChatSpaceAccessHelper;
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
    private final ChatSpaceAccessHelper chatSpaceAccessHelper;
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
        // A named channel is checked first and refused as missing when the reader may not read it; the
        // list then narrows to the people the channel lists, or stays open (null) for a channel every member reads.
        Set<UUID> peopleListedForTheChannel = selectPeopleListedForTheChannel(user, organizationId, channelId,
                authorsOnly);
        // A space named without a channel narrows the list to its readers, empty when the reader may not see them.
        Set<UUID> readersOfTheSpace = findReadersOfTheSpace(user, organizationId, channelId, spaceId);
        // The active members left after the agent, narrowing and search filters.
        List<OrganizationMemberKindSummaryProjection> members = selectListedMembers(organizationId,
                peopleListedForTheChannel, readersOfTheSpace, normalize(search), includeAgents);
        // The app a member must be allowed to open to be mentioned in this list.
        App readerApp = selectReaderApp(channelId);
        // One response per member, online members first.
        List<ChatMemberResponse> responses = buildMemberResponses(organizationId, readerApp, members);
        // Record how many members are listed.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_LISTED,
                user.getId(), channelId, spaceId, responses.size());
        return responses;
    }

    /**
     * Keeps the active members of the organization the list shows: agents
     * only when asked for, only the people the channel or the space narrows
     * the list to, and only those the search text matches in the first name,
     * last name, full name or email.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private List<OrganizationMemberKindSummaryProjection> selectListedMembers(UUID organizationId,
                                                                              Set<UUID> peopleListedForTheChannel,
                                                                              Set<UUID> readersOfTheSpace,
                                                                              String needle, boolean includeAgents) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_SELECTING,
                peopleListedForTheChannel != null || readersOfTheSpace != null, includeAgents);
        List<OrganizationMemberKindSummaryProjection> members = new ArrayList<>();
        // Each active member is kept or dropped on the three filters.
        for (OrganizationMemberKindSummaryProjection member
                : organizationMemberQueryService.listActiveMemberKindSummaries(organizationId, Instant.now())) {
            boolean agentShown = includeAgents || !UserKind.AGENT.name().equals(member.getKind());
            boolean listedForTheChannel = peopleListedForTheChannel == null
                    || peopleListedForTheChannel.contains(member.getUserId());
            boolean readerOfTheSpace = readersOfTheSpace == null || readersOfTheSpace.contains(member.getUserId());
            String firstName = Objects.requireNonNullElse(member.getFirstName(), ChatConstant.EMPTY_TEXT).trim()
                    .toLowerCase(Locale.ROOT);
            String lastName = Objects.requireNonNullElse(member.getLastName(), ChatConstant.EMPTY_TEXT).trim()
                    .toLowerCase(Locale.ROOT);
            String email = Objects.requireNonNullElse(member.getEmail(), ChatConstant.EMPTY_TEXT).trim()
                    .toLowerCase(Locale.ROOT);
            boolean matchesSearch = needle.isEmpty() || email.contains(needle)
                    || (firstName + ChatConstant.MEMBER_NAME_SEPARATOR + lastName).contains(needle);
            // Kept when shown as a person or asked-for agent, in the narrowed list and matching the search.
            if (agentShown && listedForTheChannel && readerOfTheSpace && matchesSearch) {
                members.add(member);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_SELECTED,
                members.size());
        return members;
    }

    /**
     * Builds the response of each listed member with its online state and
     * whether it may open the list's reader app and Chat, each read for the
     * whole list with one query, and orders the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private List<ChatMemberResponse> buildMemberResponses(UUID organizationId, App readerApp,
                                                          List<OrganizationMemberKindSummaryProjection> members) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBER_RESPONSES_BUILDING,
                members.size());
        Set<UUID> online = realtimeSessionRegistry.onlineUserIds(organizationId);
        List<UUID> listedPeople = new ArrayList<>();
        // The listed members, for the two app access reads.
        for (OrganizationMemberKindSummaryProjection member : members) {
            listedPeople.add(member.getUserId());
        }
        Set<UUID> peopleWhoMayBeMentioned = appAccessQueryService.findUserIdsWithAppAccess(organizationId, readerApp,
                listedPeople);
        // Who may open Chat, for the pickers that add people to a conversation or a channel.
        Set<UUID> peopleWithChat = appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.CHAT,
                listedPeople);
        List<ChatMemberResponse> responses = new ArrayList<>();
        // One response per member.
        for (OrganizationMemberKindSummaryProjection member : members) {
            responses.add(chatMessageMapper.toMemberResponse(member, online.contains(member.getUserId()),
                    peopleWhoMayBeMentioned.contains(member.getUserId()), peopleWithChat.contains(member.getUserId())));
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
        // A named channel brings its own app.
        if (channelId != null) {
            readerApp = chatChannelQueryService.findReaderApp(channelId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBER_READER_APP_SELECTED,
                channelId, readerApp);
        return readerApp;
    }

    /**
     * Returns the people a named channel's list is narrowed to, after its
     * access check, which refuses a channel the reader may not read as
     * missing: the authors of its live messages when only authors are asked
     * for, the member list of a direct conversation, or the readers of a
     * space channel. Null leaves every active member in: no channel named,
     * or a channel without a space, which every member reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Set<UUID> selectPeopleListedForTheChannel(User user, UUID organizationId, UUID channelId,
                                                      boolean authorsOnly) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_MEMBERS_SELECTING,
                channelId, authorsOnly);
        // No channel named: every active member stays in, and nothing is read from a channel.
        if (channelId == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_MEMBERS_SELECTED,
                    channelId, false);
            return null;
        }
        // A named channel is checked before anything is read from it.
        ChatChannel channel = chatChannelQueryService.verifyChannelAccess(organizationId, user.getId(), channelId);
        // Only authors asked for: the distinct authors of the channel's live messages.
        if (authorsOnly) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_MEMBERS_SELECTED,
                    channelId, true);
            return new HashSet<>(chatMessageRepository.findAuthorIdsByChannelId(channel.getId()));
        }
        Set<UUID> listed = null;
        // A direct message's readers are its member list.
        if (channel.getVisibility() == ChatChannelVisibility.DIRECT) {
            listed = new HashSet<>(chatChannelMemberRepository.findUserIdsByChannelId(channel.getId()));
        }
        // A space channel's readers are the readers of its space, never the whole organization.
        if (channel.getVisibility() != ChatChannelVisibility.DIRECT && channel.getSpaceId() != null) {
            listed = new HashSet<>(chatChannelQueryService.findReaderIds(channel));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_MEMBERS_SELECTED,
                channelId, listed != null);
        return listed;
    }

    /**
     * Returns the readers of a space named without a channel, by name and
     * through organization groups, when the reader may see them: the space
     * is a live space of the organization and the reader may read it under
     * {@link ChatSpaceAccessHelper#isAllowedToReadSpace}. Anyone else gets an
     * empty list, exactly as for a space that does not exist, so neither the
     * space nor its readers are revealed. Null, when a channel is named or no
     * space is, leaves the list to the channel.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     */
    private Set<UUID> findReadersOfTheSpace(User user, UUID organizationId, UUID channelId, UUID spaceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_SPACE_READERS_FINDING,
                spaceId, user.getId());
        Set<UUID> readers = null;
        // A space named without a channel narrows the list; a named channel decides the list itself.
        if (channelId == null && spaceId != null) {
            readers = Set.of();
        }
        // A live space of the organization is shown to those who may read it.
        if (readers != null && chatSpaceRepository.existsByIdAndOrganizationId(spaceId, organizationId)
                && chatSpaceAccessHelper.isAllowedToReadSpace(organizationId, spaceId, user.getId())) {
            readers = new HashSet<>(chatSpaceQueryService.findMemberIds(spaceId));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_MEMBERS_SPACE_READERS_FOUND,
                spaceId, user.getId(), readers != null);
        return readers;
    }

    /**
     * Trims and lower-cases text for matching and ordering; null becomes empty.
     */
    private static String normalize(String text) {
        return text == null ? ChatConstant.EMPTY_TEXT : text.trim().toLowerCase(Locale.ROOT);
    }
}
