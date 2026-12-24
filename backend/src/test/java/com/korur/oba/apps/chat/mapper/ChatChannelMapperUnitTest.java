package com.korur.oba.apps.chat.mapper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatChannelCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatChannelUpdateRequest;
import com.korur.oba.apps.chat.dto.response.ChatChannelResponse;
import com.korur.oba.apps.chat.entity.ChatChannel;
import com.korur.oba.apps.chat.enums.ChatChannelPurpose;
import com.korur.oba.apps.chat.enums.ChatChannelType;
import com.korur.oba.apps.chat.enums.ChatChannelVisibility;

class ChatChannelMapperUnitTest {

    private final ChatChannelMapper mapper = new ChatChannelMapperImpl();

    @Test
    void toEntity_createRequest_trimsTheNameAndTopicAndLeavesTheVisibilityToTheService() {
        // Arrange
        ChatChannelCreateRequest request = new ChatChannelCreateRequest("  release  ", ChatChannelVisibility.PUBLIC,
                ChatChannelPurpose.GENERAL, null, null, null, "  Release talk  ");

        // Act
        ChatChannel channel = mapper.toEntity(request);

        // Assert
        assertThat(channel.getName()).isEqualTo("release");
        assertThat(channel.getTopic()).isEqualTo("Release talk");
        assertThat(channel.getType()).isEqualTo(ChatChannelType.TEXT);
        assertThat(channel.getVisibility()).isNull();
        assertThat(channel.getPurpose()).isEqualTo(ChatChannelPurpose.GENERAL);
        assertThat(channel.getOrganizationId()).isNull();
        assertThat(channel.getCreatedBy()).isNull();
    }

    @Test
    void updateEntity_fullUpdate_replacesNamePurposeAndTopicOnly() {
        // Arrange
        UUID organizationId = UUID.randomUUID();
        UUID creatorId = UUID.randomUUID();
        UUID spaceId = UUID.randomUUID();
        ChatChannel channel = ChatChannel.builder()
                .name("General")
                .organizationId(organizationId)
                .createdBy(creatorId)
                .visibility(ChatChannelVisibility.PUBLIC)
                .purpose(ChatChannelPurpose.GENERAL)
                .spaceId(spaceId)
                .position(2)
                .topic("Everything")
                .build();
        ChatChannelUpdateRequest request = new ChatChannelUpdateRequest(" Updates ", null,
                ChatChannelPurpose.DAILY_UPDATES, null, null, null, null);

        // Act
        mapper.updateEntity(channel, request);

        // Assert
        assertThat(channel.getName()).isEqualTo("Updates");
        assertThat(channel.getPurpose()).isEqualTo(ChatChannelPurpose.DAILY_UPDATES);
        assertThat(channel.getVisibility()).isEqualTo(ChatChannelVisibility.PUBLIC);
        assertThat(channel.getType()).isEqualTo(ChatChannelType.TEXT);
        assertThat(channel.getOrganizationId()).isEqualTo(organizationId);
        assertThat(channel.getCreatedBy()).isEqualTo(creatorId);
        assertThat(channel.getSpaceId()).isEqualTo(spaceId);
        assertThat(channel.getPosition()).isEqualTo(2);
        assertThat(channel.getTopic()).isNull();
    }

    @Test
    void updateEntity_newTopic_storesItTrimmed() {
        // Arrange
        ChatChannel channel = ChatChannel.builder().name("General").topic("Everything").build();
        ChatChannelUpdateRequest request = new ChatChannelUpdateRequest("General", null, ChatChannelPurpose.GENERAL,
                null, null, null, " Release talk ");

        // Act
        mapper.updateEntity(channel, request);

        // Assert
        assertThat(channel.getTopic()).isEqualTo("Release talk");
    }

    @Test
    void toResponse_channelWithReaderParts_mapsEveryField() {
        // Arrange
        UUID spaceId = UUID.randomUUID();
        UUID spaceGroupId = UUID.randomUUID();
        ChatChannel channel = ChatChannel.builder()
                .name("Release")
                .slug("release")
                .visibility(ChatChannelVisibility.PUBLIC)
                .purpose(ChatChannelPurpose.GENERAL)
                .spaceId(spaceId)
                .spaceGroupId(spaceGroupId)
                .position(4)
                .topic("Release planning")
                .build();
        channel.setId(UUID.randomUUID());
        channel.setCreatedAt(Instant.parse("2026-10-20T08:15:00Z"));

        // Act
        ChatChannelResponse response = mapper.toResponse(channel, false, 5);

        // Assert
        assertThat(response).isEqualTo(new ChatChannelResponse(channel.getId(), "Release", "release", ChatChannelType.TEXT,
                ChatChannelPurpose.GENERAL, ChatChannelVisibility.PUBLIC, spaceId, spaceGroupId, 4, "Release planning", false, 5,
                channel.getCreatedAt()));
    }
}
