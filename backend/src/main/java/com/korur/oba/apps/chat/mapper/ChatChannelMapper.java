package com.korur.oba.apps.chat.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.Named;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatChannelCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatChannelUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;

/**
 * Maps chat channels between requests, entities and responses.
 *
 * The organization and the creator of a new channel are set by the channel
 * service; the reader's membership and the member count of a response are
 * computed there and passed in. The space, the space group and the position
 * are managed by the channel and space group services, so the request mappings leave
 * them unchanged. Names and topics are stored trimmed, so two that
 * differ only in surrounding spaces read the same.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-18
 * @updated 2026-12-24
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ChatChannelMapper {

    /**
     * Maps a create request to a new channel without organization, creator,
     * type, visibility and slug. The channel service sets the type, because a
     * request without one creates a text channel, and the visibility, which is
     * always PUBLIC. It also derives the slug from the
     * name and the slugs already taken in the organization. The topic is
     * stored trimmed, or stays empty when the request has none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-24
     * @param request the create request
     * @return the new channel
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "type", ignore = true)
    @Mapping(target = "slug", ignore = true)
    @Mapping(target = "spaceId", ignore = true)
    @Mapping(target = "spaceGroupId", ignore = true)
    @Mapping(target = "position", ignore = true)
    @Mapping(target = "visibility", ignore = true)
    @Mapping(target = "name", source = "name", qualifiedByName = "trimName")
    @Mapping(target = "topic", source = "topic", qualifiedByName = "trimName")
    @Mapping(target = "purpose", source = "purpose")
    ChatChannel toEntity(ChatChannelCreateRequest request);

    /**
     * Applies the name and the purpose of an update; the type and the visibility never change, and the
     * slug, the place and the topic are set by the channel service, which keeps the topic on an update
     * without a version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-25
     * @param channel the stored channel
     * @param request the update request
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "deleted", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "type", ignore = true)
    @Mapping(target = "slug", ignore = true)
    @Mapping(target = "spaceId", ignore = true)
    @Mapping(target = "spaceGroupId", ignore = true)
    @Mapping(target = "position", ignore = true)
    @Mapping(target = "visibility", ignore = true)
    @Mapping(target = "name", source = "name", qualifiedByName = "trimName")
    @Mapping(target = "topic", ignore = true)
    @Mapping(target = "purpose", source = "purpose")
    @Mapping(target = "version", ignore = true)
    void updateEntity(@MappingTarget ChatChannel channel, ChatChannelUpdateRequest request);

    /**
     * Maps a channel for one reader.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-24
     * @param channel     the channel
     * @param member      true when the reader reads the channel's space; always for a channel without a space
     * @param memberCount the space's reader count, the ACTIVE organization members for a channel without a space
     * @return the response
     */
    @Mapping(target = "id", source = "channel.id")
    @Mapping(target = "name", source = "channel.name")
    @Mapping(target = "slug", source = "channel.slug")
    @Mapping(target = "type", source = "channel.type")
    @Mapping(target = "purpose", source = "channel.purpose")
    @Mapping(target = "visibility", source = "channel.visibility")
    @Mapping(target = "spaceId", source = "channel.spaceId")
    @Mapping(target = "spaceGroupId", source = "channel.spaceGroupId")
    @Mapping(target = "position", source = "channel.position")
    @Mapping(target = "topic", source = "channel.topic")
    @Mapping(target = "member", source = "member")
    @Mapping(target = "memberCount", source = "memberCount")
    @Mapping(target = "createdAt", source = "channel.createdAt")
    @Mapping(target = "version", source = "channel.version")
    ChatChannelResponse toResponse(ChatChannel channel, boolean member, int memberCount);

    /**
     * Trims a channel name or topic; the request already refuses one without
     * visible characters, and a missing topic stays null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-24
     * @param name the name or topic as sent
     * @return the trimmed text, null when none was sent
     */
    @Named("trimName")
    default String trimName(String name) {
        // A channel without a topic keeps none.
        if (name == null) {
            return null;
        }
        return name.trim();
    }
}
