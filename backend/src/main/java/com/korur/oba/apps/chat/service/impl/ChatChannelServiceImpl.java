package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.dto.request.ChatChannelCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatChannelUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.entity.ChatSpace;
import com.korur.oba.apps.chat.entity.ChatSpaceGroup;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;
import com.korur.oba.apps.chat.event.ChatChannelChangedEvent;
import com.korur.oba.apps.chat.mapper.ChatChannelMapper;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceRepository;
import com.korur.oba.apps.chat.service.ChatChannelService;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceService;
import com.korur.oba.apps.chat.service.ChatVoiceService;
import com.korur.oba.apps.chat.validator.ChatSpaceValidator;
import com.korur.oba.apps.chat.validator.ChatValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.SlugUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.event.OrganizationCreatedEvent;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Implements the chat channel writes. The contract is on {@link ChatChannelService}; this class
 * documents how each write is carried out.
 *
 * Bigger picture:
 * Owners and admins find a channel by its organization alone. Every channel
 * this service creates or changes is public; direct messages and group chats
 * have their own service.
 *
 * A purpose other than GENERAL is unique among the live channels of an
 * organization. A channel asking for such a purpose while another channel
 * holds it is refused; the admin deletes that channel first. The
 * unique index chat_channels_purpose_uk is the final guard when two requests
 * take the purpose at once. Events are published inside the transaction and
 * consumed after the commit.
 *
 * Every channel has a slug, its URL segment in the web app, built from the
 * name and unique among the live channels of the organization; a collision
 * gets the first free numeric suffix. A rename keeps the slug while the new
 * name has the same base slug, so a change of letter case or punctuation
 * does not move the channel's URL. The unique index
 * chat_channels_organization_id_slug_uk refuses a slug a concurrent write
 * took after the check.
 *
 * A GENERAL channel is read through its space, so it always has one: the
 * space the request names, or the organization's first live space. A channel
 * with another purpose is read by every member and has no space, so an
 * update never changes a channel between GENERAL and another purpose. Inside
 * its space a channel sits at the top or in one of the space's groups; a
 * channel that arrives somewhere, a new one included, goes last there.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class ChatChannelServiceImpl implements ChatChannelService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatChannelServiceImpl.class);

    private final ChatChannelRepository chatChannelRepository;
    private final ChatSpaceRepository chatSpaceRepository;
    private final ChatSpaceService chatSpaceService;
    private final ChatSpaceQueryService chatSpaceQueryService;
    private final ChatVoiceService chatVoiceService;
    private final ChatChannelMapper chatChannelMapper;
    private final ChatValidator chatValidator;
    private final ChatSpaceValidator chatSpaceValidator;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public ChatChannelResponse createChannel(User user, UUID organizationId, ChatChannelCreateRequest request) {
        // Record the kind of channel asked for; the log context says who asked and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_CREATING,
                request.type(), request.purpose());

        // Direct messages and group chats are made by their own service.
        chatValidator.ensureNotDirect(request.visibility(), null);
        // A request without a type creates a text channel.
        ChatChannelType type = selectChannelType(request.type());
        // A voice channel is always a GENERAL one.
        chatValidator.ensureVoiceChannelGeneral(null, type, request.purpose());
        // A purpose other than GENERAL is held by one live channel of the organization at a time.
        ensurePurposeFree(organizationId, null, null, request.purpose());
        // A GENERAL channel goes into the named space or the first one; a purpose channel into none.
        UUID spaceId = selectChannelSpace(organizationId, request.purpose(), request.spaceId());
        // The channel takes its name, purpose and topic from the request.
        ChatChannel newChannel = chatChannelMapper.toEntity(request);
        // A named group must be a group of the channel's space; a create always states the channel's place.
        UUID spaceGroupId = selectChannelGroup(organizationId, newChannel, spaceId, request.spaceGroupId(), true);
        // The channel has the requested type.
        newChannel.setType(type);
        // Every channel is public; direct messages and group chats are made by their own service.
        newChannel.setVisibility(ChatChannelVisibility.PUBLIC);
        // It belongs to the organization, with the caller as its creator.
        newChannel.setOrganizationId(organizationId);
        newChannel.setCreatedBy(user.getId());
        // The new channel goes last in its group, or last among the space's ungrouped channels.
        buildChannelPlace(newChannel, spaceId, spaceGroupId);
        // Its URL slug comes from its name, the first one free in the organization.
        newChannel.setSlug(nextFreeSlug(organizationId, newChannel.getName(), null));
        // The channel is stored; a concurrent write that took its purpose or slug is refused.
        ChatChannel channel = saveChannel(newChannel, organizationId);
        // Its readers hear of the new channel.
        publishChannelEvent(ChatChannelChangedEvent.Type.CREATED, channel, List.of());
        // The caller gets the channel as the channel list shows it.
        ChatChannelResponse createdChannel = toResponse(channel, user.getId(), organizationId);

        // Record the new channel, the business event of this create.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_CREATED,
                channel.getId(), channel.getType(), channel.getVisibility(), channel.getPurpose());
        return createdChannel;
    }

    @Override
    @Transactional
    public ChatChannelResponse updateChannel(User user, UUID organizationId, UUID channelId,
                                             ChatChannelUpdateRequest request) {
        // Record which channel is updated; the log context says who asked and where.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_UPDATING,
                channelId, request.purpose());

        // The channel must be a live public channel of the organization.
        ChatChannel channel = requireChannel(organizationId, user.getId(), channelId);
        // An update with a version sets every field; one without comes from a client that predates the topic
        // and the place (installed mobile apps), so both keep their stored values instead of being erased.
        boolean fullUpdate = isFullUpdate(request);
        // The channel's space and the space a full update names are locked before anything is checked or placed.
        Set<UUID> lockedSpaces = lockSpacesOfTheUpdate(organizationId, channel.getSpaceId(), request, fullUpdate);
        // An update based on an older version would overwrite another admin's newer change.
        chatValidator.ensureChannelVersionCurrent(channel, request.version());
        // Direct messages and group chats are changed by their own service.
        chatValidator.ensureNotDirect(request.visibility(), channelId);
        // A voice channel stays a GENERAL one.
        chatValidator.ensureVoiceChannelGeneral(channelId, channel.getType(), request.purpose());
        // A channel never changes between GENERAL and another purpose, as only a GENERAL channel has a space.
        chatValidator.ensurePurposeChangeKeepsSpace(channelId, channel.getPurpose(), request.purpose());
        // A newly claimed purpose other than GENERAL must be free; the channel holding it keeps it.
        ensurePurposeFree(organizationId, channelId, channel.getPurpose(), request.purpose());
        // The slug for the new name is picked before the channel changes, as a lookup after a change would flush
        // the channel outside saveChannel, whose conflicts a concurrent purpose or slug clash then escapes.
        String slug = selectSlugForName(channel, request.name());
        // The space the channel is in now, whose readers hear of a move.
        UUID previousSpaceId = channel.getSpaceId();
        // The space a full update names, or the channel's own for an update without a version.
        UUID spaceId = selectUpdatedSpace(organizationId, previousSpaceId, request, fullUpdate, lockedSpaces);
        // The group a full update names, which must be in that space, null for the top of the space; an update
        // without a version keeps the channel's own.
        UUID spaceGroupId = selectChannelGroup(organizationId, channel, spaceId, request.spaceGroupId(), fullUpdate);
        // A channel that changes place goes last there; one that stays keeps its position.
        buildChannelPlace(channel, spaceId, spaceGroupId);
        // The channel takes the new name and purpose.
        chatChannelMapper.updateEntity(channel, request);
        // A full update sets the topic, a null one clearing it; an update without a version keeps it.
        channel.setTopic(selectUpdatedTopic(channel, request, fullUpdate));
        // A rename moves the slug unless the slug already has the new name's base.
        channel.setSlug(slug);
        // The channel is stored; a concurrent write that took its purpose or slug is refused.
        ChatChannel updatedChannel = saveChannel(channel, organizationId);
        // A channel that went into another space is announced to the readers of both spaces.
        publishUpdate(updatedChannel, previousSpaceId);
        // The caller gets the channel as the channel list shows it.
        ChatChannelResponse changedChannel = toResponse(updatedChannel, user.getId(), organizationId);

        // Record the update, the business event of this write.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_UPDATED,
                channelId, updatedChannel.getVisibility(), updatedChannel.getPurpose());
        return changedChannel;
    }

    @Override
    @Transactional
    public void deleteChannel(User user, UUID organizationId, UUID channelId) {
        ChatChannel channel = requireChannel(organizationId, user.getId(), channelId);

        // Soft delete: messages, threads and member rows stay, hidden with
        // the channel.
        chatChannelRepository.delete(channel);
        // A voice channel's call ends with it.
        endVoiceCall(channel);

        publishChannelEvent(ChatChannelChangedEvent.Type.DELETED, channel, List.of());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_DELETED,
                channelId, user.getId());
    }

    @Override
    @EventListener
    @Transactional
    public void onOrganizationCreated(OrganizationCreatedEvent event) {
        // The organization's space comes first, with its Everyone group, so "General" has a space to go into.
        UUID spaceId = chatSpaceService.findOrCreateDefaultSpace(event.organizationId());
        int created = chatChannelRepository.insertInitialChannelsIfAbsent(event.organizationId(), spaceId);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_INITIAL_CHANNELS_CREATED,
                event.organizationId(), created);
    }

    /**
     * Finds a live channel of the organization for an owner or admin. A direct message or
     * group chat is reported as not found: owners and admins neither see nor
     * manage those, so their existence is not revealed.
     */
    private ChatChannel requireChannel(UUID organizationId, UUID userId, UUID channelId) {
        return chatChannelRepository.findByIdAndOrganizationId(channelId, organizationId)
                .filter(channel -> channel.getVisibility() != ChatChannelVisibility.DIRECT)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ChatExceptionLogConstant.CHAT_CHANNEL_NOT_FOUND,
                            channelId, organizationId, userId);
                    Map<String, Object> values = new HashMap<>();
                    values.put(ChatConstant.FIELD_CHANNEL_ID, channelId);
                    return new NotFoundException(ExceptionDomainKazanError.NOT_CHAT_CHANNEL_FOUND, values);
                });
    }

    /**
     * Picks the type of a new channel: the one the request names, or text
     * when it names none, so a client that predates voice channels keeps
     * creating text channels.
     */
    private static ChatChannelType selectChannelType(ChatChannelType requestedType) {
        if (requestedType == null) {
            return ChatChannelType.TEXT;
        }
        return requestedType;
    }

    /**
     * Picks the space a new channel goes into. A named space must be a live
     * space of the organization and the channel a GENERAL one; without a
     * named space a GENERAL channel goes into the organization's first live
     * space and a purpose channel into none. The chosen space's row is
     * locked until the channel is stored, the lock a space delete takes
     * before it checks for channels, so the channel never lands in a space
     * deleted in the meantime.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param organizationId   ID of the organization
     * @param purpose          the purpose the request asks for
     * @param requestedSpaceId the space the request names, or null
     * @return the space, or null for a purpose channel
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException VAL_CHAT_CHANNEL_SPACE_MISMATCH
     *         for a space the channel cannot go into
     */
    private UUID selectChannelSpace(UUID organizationId, ChatChannelPurpose purpose, UUID requestedSpaceId) {
        // Record the space choice the request asks for.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_SPACE_SELECTING,
                purpose, requestedSpaceId);
        // A purpose channel without a named space stays outside every space.
        UUID spaceId = null;
        // A space the request names is taken as asked; without one a General channel goes into the first space.
        if (requestedSpaceId != null) {
            // The named space is the candidate.
            spaceId = requestedSpaceId;
        } else if (purpose == ChatChannelPurpose.GENERAL) {
            // The organization's first live space, created when it has none.
            spaceId = chatSpaceService.findOrCreateDefaultSpace(organizationId);
        }
        // A channel that goes into a space holds the space's row lock, and the space must still be live.
        if (spaceId != null) {
            // Locks the space row; an empty result means no live space of the organization.
            boolean spaceOfOrganization = chatSpaceRepository.findByIdAndOrganizationIdForUpdate(spaceId,
                    organizationId).isPresent();
            // A missing space or a purpose channel in a space is refused.
            chatValidator.ensureChannelSpace(organizationId, purpose, spaceId, spaceOfOrganization);
        }
        // Record the space the channel goes into.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_SPACE_SELECTED,
                purpose, spaceId);
        return spaceId;
    }

    /**
     * Picks the group a channel goes into: the named group, which must be a group of the channel's space, or none,
     * which lists it at the top of its space. An update without a version predates the place and keeps its group.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-25
     * @param spaceId          the space the channel ends up in, or null for a purpose channel
     * @param requestedGroupId the group the request names, or null
     * @param fullUpdate       true for a create and for an update with a version, which state the place
     * @return the group, or null for none
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         VAL_CHAT_CHANNEL_GROUP_SPACE_MISMATCH for a group of another space
     */
    private UUID selectChannelGroup(UUID organizationId, ChatChannel channel, UUID spaceId, UUID requestedGroupId,
                                    boolean fullUpdate) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_GROUP_SELECTING,
                channel.getId(), spaceId, requestedGroupId);
        // An update without a version predates the place and keeps the channel's own group.
        if (!fullUpdate) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_GROUP_SELECTED,
                    channel.getId(), spaceId, channel.getSpaceGroupId());
            return channel.getSpaceGroupId();
        }
        UUID spaceGroupId = null;
        // A named group is taken when it is a group of the channel's space.
        if (requestedGroupId != null) {
            ChatSpaceGroup group = chatSpaceQueryService.getGroupEntityById(organizationId, requestedGroupId);
            chatSpaceValidator.ensureChannelSpaceGroup(spaceId, group);
            spaceGroupId = group.getId();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_GROUP_SELECTED,
                channel.getId(), spaceId, spaceGroupId);
        return spaceGroupId;
    }

    /**
     * Locks the rows of the space a channel is in and of the space an update names with a version, until the channel
     * is stored. A move changes who reads the channel and the layout of both spaces, so layout saves, group deletes
     * and member changes in either space run before or after it, and it never lands in a space deleted meanwhile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-25
     * @updated 2026-12-25
     * @param currentSpaceId   the space the channel is in, or null for a purpose channel
     * @param fullUpdate       true when the request carries a version and so names the place
     * @return the IDs of the spaces found live and locked
     */
    private Set<UUID> lockSpacesOfTheUpdate(UUID organizationId, UUID currentSpaceId, ChatChannelUpdateRequest request,
                                            boolean fullUpdate) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_SPACES_LOCKING,
                currentSpaceId, request.spaceId());
        List<UUID> spacesOfTheUpdate = new ArrayList<>();
        // The channel's own space, when it has one.
        if (currentSpaceId != null) {
            spacesOfTheUpdate.add(currentSpaceId);
        }
        // The space a full update names, when it is another one; an update without a version names none.
        if (fullUpdate && request.spaceId() != null && !request.spaceId().equals(currentSpaceId)) {
            spacesOfTheUpdate.add(request.spaceId());
        }
        Set<UUID> lockedSpaces = new HashSet<>();
        // Both spaces are locked in one statement; a purpose channel that stays without one locks none.
        if (!spacesOfTheUpdate.isEmpty()) {
            // Every space found is live and now locked for this update.
            for (ChatSpace space : chatSpaceRepository.findByIdInAndOrganizationIdForUpdate(spacesOfTheUpdate,
                    organizationId)) {
                lockedSpaces.add(space.getId());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_SPACES_LOCKED,
                lockedSpaces.size());
        return lockedSpaces;
    }

    /**
     * Picks the space an updated channel ends up in: its own for an update without a version, else the space the full
     * update names, which a GENERAL channel must name and which must be a live space of the organization, locked for
     * this update, with the channel a GENERAL one. A purpose channel names none and stays without a space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-25
     * @param currentSpaceId the space the channel is in, or null for a purpose channel
     * @param fullUpdate     true when the request carries a version and so states the place
     * @param lockedSpaces   the spaces found live and locked for this update
     * @return the space the channel ends up in
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException VAL_CHAT_CHANNEL_SPACE_MISMATCH
     *         for a space the channel cannot go into, VAL_CHAT_CHANNEL_SPACE_REQUIRED for a GENERAL channel without one
     */
    private UUID selectUpdatedSpace(UUID organizationId, UUID currentSpaceId, ChatChannelUpdateRequest request,
                                    boolean fullUpdate, Set<UUID> lockedSpaces) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_SPACE_SELECTING,
                request.purpose(), request.spaceId());
        // An update without a version predates the place and keeps the channel where it is.
        if (!fullUpdate) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_SPACE_SELECTED,
                    request.purpose(), currentSpaceId);
            return currentSpaceId;
        }
        // A full update of a GENERAL channel names its space; guessing one would move the channel unasked.
        chatSpaceValidator.ensureGeneralChannelSpaceNamed(request.purpose(), request.spaceId());
        // A purpose channel names no space and stays without one.
        if (request.spaceId() == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_SPACE_SELECTED,
                    request.purpose(), null);
            return null;
        }
        // A named space must be a live space of the organization, which its lock found.
        boolean spaceOfOrganization = lockedSpaces.contains(request.spaceId());
        chatValidator.ensureChannelSpace(organizationId, request.purpose(), request.spaceId(), spaceOfOrganization);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_SPACE_SELECTED,
                request.purpose(), request.spaceId());
        return request.spaceId();
    }

    /**
     * Tells whether an update states every field: one with a version does, one from an older client does not.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-25
     * @updated 2026-12-25
     */
    private boolean isFullUpdate(ChatChannelUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_UPDATE_KIND_SELECTING,
                request.version());
        boolean fullUpdate = request.version() != null;
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_UPDATE_KIND_SELECTED,
                fullUpdate);
        return fullUpdate;
    }

    /**
     * Picks the topic of an updated channel: the trimmed requested one for a full update, else the stored one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-25
     * @updated 2026-12-25
     */
    private String selectUpdatedTopic(ChatChannel channel, ChatChannelUpdateRequest request, boolean fullUpdate) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_TOPIC_SELECTING,
                channel.getId(), fullUpdate);
        String topic;
        // A full update sets the requested topic, a null one clearing it.
        if (fullUpdate) {
            topic = chatChannelMapper.trimName(request.topic());
        } else {
            // An update without a version predates the topic and keeps the stored one.
            topic = channel.getTopic();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_TOPIC_SELECTED,
                channel.getId(), topic != null);
        return topic;
    }

    /**
     * Puts a channel in a space and group. A channel that changes place, a new one included, goes after the last
     * channel there, as the channels placed by migration do; one that stays keeps its position. A channel without a
     * space is listed by purpose, not by place, and keeps 0.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param channel      the channel, new or stored
     * @param spaceId      the space the channel ends up in, or null for a purpose channel
     * @param spaceGroupId the group the channel ends up in, or null for none
     */
    private void buildChannelPlace(ChatChannel channel, UUID spaceId, UUID spaceGroupId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_PLACE_SELECTING,
                channel.getId(), spaceId, spaceGroupId);
        // A stored channel that stays in its space and group keeps its position.
        boolean samePlace = channel.getId() != null && Objects.equals(spaceId, channel.getSpaceId())
                && Objects.equals(spaceGroupId, channel.getSpaceGroupId());
        // One that arrives in a group goes last there.
        if (!samePlace && spaceGroupId != null) {
            channel.setPosition(chatChannelRepository.findLastGroupPosition(spaceGroupId) + 1);
        } else if (!samePlace && spaceId != null) {
            // One that arrives ungrouped in a space goes last among the space's ungrouped channels.
            channel.setPosition(chatChannelRepository.findLastUngroupedPosition(spaceId) + 1);
        }
        // The channel takes its space and group.
        channel.setSpaceId(spaceId);
        channel.setSpaceGroupId(spaceGroupId);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_PLACE_SELECTED,
                channel.getId(), spaceId, spaceGroupId, channel.getPosition());
    }

    /**
     * Announces an updated channel. One that stayed in its space goes to its readers as UPDATED. One that moved goes
     * as MOVED to the readers of the new space and, named in the event, to those of the old one, who may have lost
     * it. A voice call participant who lost the channel is disconnected by the next voice reconciliation round.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param previousSpaceId the space the channel was in before the update
     */
    private void publishUpdate(ChatChannel channel, UUID previousSpaceId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_UPDATE_PUBLISHING,
                channel.getId(), previousSpaceId, channel.getSpaceId());
        // A channel that stayed in its space reaches its readers as a plain change.
        if (Objects.equals(previousSpaceId, channel.getSpaceId())) {
            applicationEventPublisher.publishEvent(new ChatChannelChangedEvent(ChatChannelChangedEvent.Type.UPDATED,
                    channel.getOrganizationId(), channel.getId(), channel.getVisibility(), List.of()));
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    ChatServiceLogConstant.CHAT_CHANNEL_UPDATE_PUBLISHED, channel.getId(), 0);
            return;
        }
        // A moved channel also reaches the readers of the space it left, who may have lost it.
        List<UUID> earlierReaders = chatSpaceQueryService.findMemberIds(previousSpaceId);
        applicationEventPublisher.publishEvent(new ChatChannelChangedEvent(ChatChannelChangedEvent.Type.MOVED,
                channel.getOrganizationId(), channel.getId(), channel.getVisibility(), List.copyOf(earlierReaders)));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_MOVED, channel.getId(),
                previousSpaceId, channel.getSpaceId(), earlierReaders.size());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_UPDATE_PUBLISHED,
                channel.getId(), earlierReaders.size());
    }

    /**
     * Refuses a purpose other than GENERAL while another live channel of the
     * organization holds it. A GENERAL channel, and a channel that already
     * holds the purpose, need no lookup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-24
     * @param channelId        the channel, or null on create
     * @param currentPurpose   the channel's purpose now, or null on create
     * @param requestedPurpose the purpose the request asks for
     * @throws ConflictException STA_CHAT_PURPOSE_TAKEN while another live channel holds the purpose
     */
    private void ensurePurposeFree(UUID organizationId, UUID channelId, ChatChannelPurpose currentPurpose,
                                   ChatChannelPurpose requestedPurpose) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_PURPOSE_CHECKING,
                channelId, requestedPurpose);
        // Only a newly claimed purpose other than GENERAL is looked up.
        if (requestedPurpose != ChatChannelPurpose.GENERAL && requestedPurpose != currentPurpose) {
            UUID holderId = chatChannelRepository.findChannelIdByPurpose(organizationId, requestedPurpose.name())
                    .orElse(null);
            chatValidator.ensurePurposeFree(organizationId, channelId, requestedPurpose, holderId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_PURPOSE_CHECKED,
                channelId, requestedPurpose);
    }

    /**
     * Picks the slug a channel with the given name gets in its organization:
     * the name's base slug, or the first free numeric suffix after it.
     *
     * @param ignoreChannelId the channel whose own slug does not count as taken, or null on create
     */
    private String nextFreeSlug(UUID organizationId, String name, UUID ignoreChannelId) {
        String base = SlugUtil.slugify(name, ChatConstant.CHANNEL_SLUG_FALLBACK);
        return SlugUtil.firstFree(base, candidate -> ignoreChannelId == null
                ? chatChannelRepository.existsByOrganizationIdAndSlug(organizationId, candidate)
                : chatChannelRepository.existsByOrganizationIdAndSlugAndIdNot(organizationId, candidate,
                        ignoreChannelId));
    }

    /**
     * Picks the slug for the name a channel is renamed to. A name
     * whose base slug is still the base of the current slug keeps the slug;
     * any other name gets the next free slug of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-25
     */
    private String selectSlugForName(ChatChannel channel, String name) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_SLUG_SELECTING,
                channel.getId());
        String base = SlugUtil.slugify(name, ChatConstant.CHANNEL_SLUG_FALLBACK);
        String slug = channel.getSlug();
        // A name with the slug's base keeps it without a lookup; any other gets the first free slug, its own aside.
        if (!SlugUtil.sameBase(channel.getSlug(), base)) {
            slug = SlugUtil.firstFree(base, candidate -> chatChannelRepository.existsByOrganizationIdAndSlugAndIdNot(
                    channel.getOrganizationId(), candidate, channel.getId()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_SLUG_SELECTED,
                channel.getId(), slug.equals(channel.getSlug()));
        return slug;
    }

    /**
     * Writes a channel at once, so a concurrent request that took the same purpose or slug after the check is
     * caught here. The unique purpose index is answered with the conflict the
     * purpose check gives, naming the purpose the channel asked for; the
     * unique slug index with a conflict the client can retry, naming the
     * channel name the slug was built from. Every other integrity failure goes
     * up as it is.
     *
     * @throws ConflictException STA_CHAT_PURPOSE_TAKEN when the purpose index refuses the write,
     *                           STA_SLUG_TAKEN when the slug index refuses it
     */
    private ChatChannel saveChannel(ChatChannel channel, UUID organizationId) {
        try {
            return chatChannelRepository.saveAndFlush(channel);
        } catch (DataIntegrityViolationException exception) {
            if (isPurposeConflict(exception)) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE,
                        ChatExceptionLogConstant.CHAT_CHANNEL_PURPOSE_RACE_LOST, channel.getPurpose(), channel.getId(), organizationId, exception.getMostSpecificCause().getMessage());
                throw new ConflictException(ExceptionDomainKazanError.STA_CHAT_PURPOSE_TAKEN,
                        Map.of(ChatConstant.FIELD_PURPOSE, channel.getPurpose().name()));
            }
            if (SlugUtil.isSlugConflict(exception, ChatConstant.CHANNEL_SLUG_UNIQUE_INDEX)) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE,
                        ChatExceptionLogConstant.CHAT_CHANNEL_SLUG_RACE_LOST, channel.getSlug(), channel.getId(),
                        organizationId, exception.getMostSpecificCause().getMessage());
                throw new ConflictException(ExceptionDomainKazanError.STA_SLUG_TAKEN,
                        Map.of(ChatConstant.FIELD_NAME, channel.getName()));
            }
            throw exception;
        }
    }

    /**
     * Tells whether an integrity failure is the unique index on organization
     * and purpose, and not any other constraint of the channel.
     */
    private static boolean isPurposeConflict(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                return ChatConstant.CHANNEL_PURPOSE_UNIQUE_INDEX.equalsIgnoreCase(violation.getConstraintName());
            }
            cause = cause.getCause();
        }
        return false;
    }

    /**
     * Ends the call of a deleted voice channel.
     */
    private void endVoiceCall(ChatChannel channel) {
        if (channel.getType() == ChatChannelType.VOICE) {
            chatVoiceService.endChannel(channel.getId());
        }
    }

    private void publishChannelEvent(ChatChannelChangedEvent.Type type, ChatChannel channel,
                                     List<UUID> affectedUserIds) {
        applicationEventPublisher.publishEvent(new ChatChannelChangedEvent(type, channel.getOrganizationId(),
                channel.getId(), channel.getVisibility(), List.copyOf(affectedUserIds)));
    }

    /**
     * Maps a channel for the admin who changed it. Every channel this service writes is public: a
     * channel without a space counts everyone active in the organization and has the admin as a
     * member; a space channel counts the space's readers and has the admin as a member when the
     * admin reads the space by name or through a group.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-24
     */
    private ChatChannelResponse toResponse(ChatChannel channel, UUID userId, UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_RESPONSE_BUILDING,
                channel.getId(), channel.getSpaceId());
        boolean member = true;
        int memberCount;
        // A channel without a space: everyone active in the organization, the admin among them.
        if (channel.getSpaceId() == null) {
            memberCount = (int) organizationMemberQueryService.countActiveMembers(organizationId);
        } else {
            // A space channel: the space's readers, the admin among them only when reading the space.
            memberCount = chatSpaceQueryService.findMemberIds(channel.getSpaceId()).size();
            member = chatSpaceQueryService.isMember(channel.getSpaceId(), userId);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_CHANNEL_RESPONSE_BUILT,
                channel.getId(), member, memberCount);
        return chatChannelMapper.toResponse(channel, member, memberCount);
    }
}
