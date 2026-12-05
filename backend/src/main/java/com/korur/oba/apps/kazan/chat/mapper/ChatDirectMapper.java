package com.korur.oba.apps.kazan.chat.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.dto.response.ChatDirectConversationResponse;
import com.korur.oba.apps.kazan.chat.dto.response.ChatMessageResponse;
import com.korur.oba.apps.kazan.chat.dto.response.ChatUserResponse;
import com.korur.oba.apps.kazan.chat.entity.ChatChannel;
import com.korur.oba.apps.kazan.chat.enums.ChatDirectKind;

/**
 * Maps a direct message or group chat with its members and newest message to
 * the inbox entry. The owner of a group is its creator while they are on it;
 * once they are not (their account was removed), the longest-standing member,
 * the first of the member IDs, as when an owner leaves.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ChatDirectMapper {

    /**
     * Maps one conversation.
     *
     * @param channel        the DIRECT channel
     * @param memberIds      its members, longest-standing first
     * @param users          the members and the users the last message names
     * @param lastMessage    the newest message as the reader sees it; null before the first
     * @param lastActivityAt time of the newest message, or of the creation
     * @return the inbox entry
     */
    @Mapping(target = "id", source = "channel.id")
    @Mapping(target = "kind", source = "channel.directKind")
    @Mapping(target = "name", expression = "java(groupName(channel))")
    @Mapping(target = "ownerId", expression = "java(ChatDirectMapper.ownerOf(channel, memberIds))")
    @Mapping(target = "memberIds", source = "memberIds")
    @Mapping(target = "users", source = "users")
    @Mapping(target = "lastMessage", source = "lastMessage")
    @Mapping(target = "lastActivityAt", source = "lastActivityAt")
    @Mapping(target = "createdAt", source = "channel.createdAt")
    ChatDirectConversationResponse toResponse(ChatChannel channel, List<UUID> memberIds,
                                              Map<UUID, ChatUserResponse> users, ChatMessageResponse lastMessage,
                                              Instant lastActivityAt);

    /**
     * The name of a group; null for a direct message and for a group without one.
     */
    default String groupName(ChatChannel channel) {
        if (channel.getDirectKind() != ChatDirectKind.GROUP || channel.getName() == null
                || channel.getName().isBlank()) {
            return null;
        }
        return channel.getName();
    }

    /**
     * The owner of a group: its creator while on it, else the
     * longest-standing member; null for a direct message.
     *
     * @param channel   the conversation
     * @param memberIds its members, longest-standing first
     * @return the owner, null for a direct message or a group without members
     */
    static UUID ownerOf(ChatChannel channel, List<UUID> memberIds) {
        if (channel.getDirectKind() != ChatDirectKind.GROUP) {
            return null;
        }
        if (channel.getCreatedBy() != null && memberIds.contains(channel.getCreatedBy())) {
            return channel.getCreatedBy();
        }
        return memberIds.isEmpty() ? null : memberIds.getFirst();
    }
}
