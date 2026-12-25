package com.korur.oba.apps.chat.mapper;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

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

    // A create request for a general text channel named "  release  " with the topic "  Release talk  ".
    private static ChatChannelCreateRequest aCreateRequest() {
        return new ChatChannelCreateRequest("  release  ", ChatChannelVisibility.PUBLIC, ChatChannelPurpose.GENERAL,
                null, null, null, "  Release talk  ");
    }

    // A stored public general channel of an organization, placed in a space with a topic.
    private static ChatChannel aStoredChannel(UUID organizationId, UUID creatorId, UUID spaceId) {
        return ChatChannel.builder()
                .name("General")
                .organizationId(organizationId)
                .createdBy(creatorId)
                .visibility(ChatChannelVisibility.PUBLIC)
                .purpose(ChatChannelPurpose.GENERAL)
                .spaceId(spaceId)
                .position(2)
                .topic("Everything")
                .build();
    }

    @Nested
    @DisplayName("Mapping a create request to a new channel")
    class ToEntity {

        @Test
        @DisplayName("The name is copied without its surrounding spaces, and the purpose as it is")
        void createRequest_copiesTheTrimmedNameAndThePurpose() {
            // Arrange: a request named "  release  " with the General purpose.
            ChatChannelCreateRequest request = aCreateRequest();

            // Act: the request is mapped.
            ChatChannel channel = mapper.toEntity(request);

            // Assert: the channel is named "release" and has the General purpose.
            assertThat(channel.getName()).isEqualTo("release");
            assertThat(channel.getPurpose()).isEqualTo(ChatChannelPurpose.GENERAL);
        }

        @Test
        @DisplayName("The topic is copied without its surrounding spaces")
        void createRequest_copiesTheTrimmedTopic() {
            // Arrange: a request with the topic "  Release talk  ".
            ChatChannelCreateRequest request = aCreateRequest();

            // Act: the request is mapped.
            ChatChannel channel = mapper.toEntity(request);

            // Assert: the channel has the topic "Release talk".
            assertThat(channel.getTopic()).isEqualTo("Release talk");
        }

        @Test
        @DisplayName("The visibility is left to the channel service, which makes every channel public")
        void createRequest_leavesTheVisibilityToTheService() {
            // Arrange: a request that names PUBLIC.
            ChatChannelCreateRequest request = aCreateRequest();

            // Act: the request is mapped.
            ChatChannel channel = mapper.toEntity(request);

            // Assert: the channel has no visibility yet.
            assertThat(channel.getVisibility()).isNull();
        }

        @Test
        @DisplayName("The organization and the creator are left to the channel service")
        void createRequest_leavesTheOrganizationAndTheCreatorToTheService() {
            // Arrange: a create request.
            ChatChannelCreateRequest request = aCreateRequest();

            // Act: the request is mapped.
            ChatChannel channel = mapper.toEntity(request);

            // Assert: the channel names no organization and no creator, and keeps the default text type.
            assertThat(channel.getOrganizationId()).isNull();
            assertThat(channel.getCreatedBy()).isNull();
            assertThat(channel.getType()).isEqualTo(ChatChannelType.TEXT);
        }
    }

    @Nested
    @DisplayName("Applying a full update to a stored channel")
    class UpdateEntity {

        @Test
        @DisplayName("The name is replaced without its surrounding spaces, and the purpose as it is")
        void fullUpdate_replacesTheNameAndThePurpose() {
            // Arrange: a stored general channel; the update names it " Updates " with the daily updates purpose.
            ChatChannel channel = aStoredChannel(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest(" Updates ", null,
                    ChatChannelPurpose.DAILY_UPDATES, null, null, null, null, 0L);

            // Act: the update is applied.
            mapper.updateEntity(channel, request);

            // Assert: the channel is named "Updates" and has the daily updates purpose.
            assertThat(channel.getName()).isEqualTo("Updates");
            assertThat(channel.getPurpose()).isEqualTo(ChatChannelPurpose.DAILY_UPDATES);
        }

        @Test
        @DisplayName("The visibility never changes, even when the update names none")
        void updateWithoutVisibility_keepsTheVisibility() {
            // Arrange: a stored public channel; the update names no visibility.
            ChatChannel channel = aStoredChannel(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest("General", null,
                    ChatChannelPurpose.GENERAL, null, null, null, "Everything", 0L);

            // Act: the update is applied.
            mapper.updateEntity(channel, request);

            // Assert: the channel is still public.
            assertThat(channel.getVisibility()).isEqualTo(ChatChannelVisibility.PUBLIC);
        }

        @Test
        @DisplayName("The type, the organization, the creator and the place in a space stay as they were")
        void fullUpdate_keepsTheFieldsManagedElsewhere() {
            // Arrange: a stored channel of an organization and a creator, placed in a space.
            UUID organizationId = UUID.randomUUID();
            UUID creatorId = UUID.randomUUID();
            UUID spaceId = UUID.randomUUID();
            ChatChannel channel = aStoredChannel(organizationId, creatorId, spaceId);
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest(" Updates ", null,
                    ChatChannelPurpose.DAILY_UPDATES, null, null, null, null, 0L);

            // Act: the update is applied.
            mapper.updateEntity(channel, request);

            // Assert: none of those fields changed.
            assertThat(channel.getType()).isEqualTo(ChatChannelType.TEXT);
            assertThat(channel.getOrganizationId()).isEqualTo(organizationId);
            assertThat(channel.getCreatedBy()).isEqualTo(creatorId);
            assertThat(channel.getSpaceId()).isEqualTo(spaceId);
            assertThat(channel.getPosition()).isEqualTo(2);
        }

        @Test
        @DisplayName("An update without a topic clears the stored topic")
        void updateWithoutTopic_clearsTheTopic() {
            // Arrange: a stored channel with the topic "Everything"; the update names no topic.
            ChatChannel channel = aStoredChannel(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest("General", null,
                    ChatChannelPurpose.GENERAL, null, null, null, null, 0L);

            // Act: the update is applied.
            mapper.updateEntity(channel, request);

            // Assert: the channel has no topic.
            assertThat(channel.getTopic()).isNull();
        }

        @Test
        @DisplayName("A new topic is stored without its surrounding spaces")
        void newTopic_storesItTrimmed() {
            // Arrange: a stored channel with the topic "Everything"; the update names " Release talk ".
            ChatChannel channel = aStoredChannel(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest("General", null,
                    ChatChannelPurpose.GENERAL, null, null, null, " Release talk ", 0L);

            // Act: the update is applied.
            mapper.updateEntity(channel, request);

            // Assert: the channel has the topic "Release talk".
            assertThat(channel.getTopic()).isEqualTo("Release talk");
        }

        @Test
        @DisplayName("The version the client read is not copied onto the channel; Hibernate raises it on save")
        void fullUpdate_keepsTheStoredVersion() {
            // Arrange: a stored channel at version 3; the update names version 1.
            ChatChannel channel = aStoredChannel(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
            channel.setVersion(3L);
            ChatChannelUpdateRequest request = new ChatChannelUpdateRequest("General", null,
                    ChatChannelPurpose.GENERAL, null, null, null, null, 1L);

            // Act: the update is applied.
            mapper.updateEntity(channel, request);

            // Assert: the channel keeps version 3.
            assertThat(channel.getVersion()).isEqualTo(3L);
        }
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
                .version(6L)
                .build();
        channel.setId(UUID.randomUUID());
        channel.setCreatedAt(Instant.parse("2026-10-20T08:15:00Z"));

        // Act
        ChatChannelResponse response = mapper.toResponse(channel, false, 5);

        // Assert
        assertThat(response).isEqualTo(new ChatChannelResponse(channel.getId(), "Release", "release", ChatChannelType.TEXT,
                ChatChannelPurpose.GENERAL, ChatChannelVisibility.PUBLIC, spaceId, spaceGroupId, 4, "Release planning", false, 5,
                channel.getCreatedAt(), 6L));
    }
}
