package com.korur.oba.apps.kazan.dailyupdate.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.shrine.agent.event.AgentDutyNoticeRequestedEvent;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A notice about an agent's duty run is one reply in the thread under the agent's message of the day in the
 * organization's Updates channel, in the agent's name, which mentions the person named for the duty. The event is
 * published outside a transaction and handled inside the call, so a notice that cannot be posted reaches the
 * publisher and leaves no message.
 */
class AgentDutyNoticeIT extends AbstractAgentIT {

    private static final String NOTICE = "The run failed: SESSION_FAILED.";
    private static final String LABEL = "Named person";

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    private Tenant tenant;
    private UUID organizationId;
    private UUID agentId;
    private UUID runId;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        organizationId = tenant.organization().getId();
        agentId = UUID.fromString(createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC,
                "KAZAN"));
        runId = UUID.randomUUID();
    }

    /**
     * Gives the organization its Updates channel and returns its id. A tenant is built through the repositories, so
     * its organization has no channels until one is inserted.
     */
    private UUID insertUpdatesChannel() {
        UUID updatesChannelId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, "
                + "organization_id) VALUES (?, 'Updates', 'updates', 'TEXT', 'DAILY_UPDATES', 'PUBLIC', ?)",
                updatesChannelId, organizationId);
        return updatesChannelId;
    }

    /** Publishes the request for the run's notice outside a transaction, so it is posted when this returns. */
    private void publishNotice(User namedPerson) {
        eventPublisher.publishEvent(new AgentDutyNoticeRequestedEvent(organizationId, runId, agentId, NOTICE, LABEL,
                namedPerson.getId()));
    }

    private long messagesInTheChannel(UUID channelId) {
        return count("SELECT count(*) FROM kazan.chat_messages WHERE channel_id = ?", channelId);
    }

    /** The replies in the thread under the agent's one message of the day. */
    private List<UUID> replyIdsUnderTheDayMessage(UUID channelId) {
        List<UUID> dayMessages = jdbcTemplate.queryForList("SELECT id FROM kazan.chat_messages "
                + "WHERE channel_id = ? AND author_id = ? AND thread_id IS NULL", UUID.class, channelId, agentId);
        assertThat(dayMessages).hasSize(1);
        return jdbcTemplate.queryForList("SELECT m.id FROM kazan.chat_messages m "
                + "JOIN kazan.chat_threads t ON t.id = m.thread_id WHERE t.root_message_id = ? "
                + "AND m.author_id = ?", UUID.class, dayMessages.get(0), agentId);
    }

    /** The people the message mentions, one entry per stored mention. */
    private List<UUID> mentionedUserIds(UUID messageId) {
        return jdbcTemplate.queryForList("SELECT user_id FROM kazan.chat_message_mentions WHERE message_id = ?",
                UUID.class, messageId);
    }

    @Nested
    @DisplayName("A notice about an agent's duty run")
    class PostDutyNotice {

        /** The named person is told once, under the agent's message of the day. */
        @Test
        @DisplayName("One event gives one reply that mentions the named person, under the agent's message of the day")
        void oneEvent_givesOneReplyWithOneMention() {
            // Arrange: the channel exists, and a member of the organization is named.
            UUID channelId = insertUpdatesChannel();
            User namedPerson = tenant.member().getUser();

            // Act: the notice is requested.
            publishNotice(namedPerson);

            // Assert: one reply under the message of the day, with the notice and one mention.
            List<UUID> replies = replyIdsUnderTheDayMessage(channelId);
            assertThat(replies).hasSize(1);
            assertThat(jdbcTemplate.queryForObject("SELECT content FROM kazan.chat_messages WHERE id = ?",
                    String.class, replies.get(0)))
                    .isEqualTo(LABEL + ": <@" + namedPerson.getId() + ">\nDuty run: " + NOTICE);
            assertThat(mentionedUserIds(replies.get(0))).containsExactly(namedPerson.getId());
        }

        /** A run gets one notice, so the same request again neither replies nor mentions a second time. */
        @Test
        @DisplayName("The same event twice gives one reply and one mention")
        void sameEventTwice_givesOneReply() {
            // Arrange: the channel exists, and a member of the organization is named.
            UUID channelId = insertUpdatesChannel();
            User namedPerson = tenant.member().getUser();

            // Act: the notice of the run is requested twice.
            publishNotice(namedPerson);
            publishNotice(namedPerson);

            // Assert: the thread holds one reply with one mention.
            List<UUID> replies = replyIdsUnderTheDayMessage(channelId);
            assertThat(replies).hasSize(1);
            assertThat(mentionedUserIds(replies.get(0))).containsExactly(namedPerson.getId());
        }

        /** Without an Updates channel the publisher learns that nobody was told. */
        @Test
        @DisplayName("Without an Updates channel the publisher gets DLY_STA_002 and no message is stored")
        void noUpdatesChannel_isRefusedAndStoresNothing() {
            // Arrange: the organization has no Updates channel.
            User namedPerson = tenant.member().getUser();

            // Act and Assert: the refusal reaches the publisher.
            assertThatThrownBy(() -> publishNotice(namedPerson))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("DLY_STA_002"));
            // The agent has no stored message.
            assertThat(count("SELECT count(*) FROM kazan.chat_messages WHERE author_id = ?", agentId)).isZero();
        }

        /** A user without a membership cannot read the channel, so naming them would tell nobody. */
        @Test
        @DisplayName("A named person who cannot read the channel gets DLY_STA_002 and no message is stored")
        void namedPersonCannotRead_isRefusedAndStoresNothing() {
            // Arrange: the channel exists, and the named user is no member of the organization.
            UUID channelId = insertUpdatesChannel();
            User outsider = createUser();

            // Act and Assert: the refusal reaches the publisher.
            assertThatThrownBy(() -> publishNotice(outsider))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("DLY_STA_002"));
            // The channel holds no message.
            assertThat(messagesInTheChannel(channelId)).isZero();
        }

        /** A disabled agent acts in no organization, so it posts nothing. */
        @Test
        @DisplayName("A disabled agent is refused and no message is stored")
        void disabledAgent_isRefusedAndStoresNothing() {
            // Arrange: the channel exists, and the agent's account is disabled.
            UUID channelId = insertUpdatesChannel();
            jdbcTemplate.update("UPDATE shrine.users SET status = 'DISABLED'::shrine_identity_user_status_enum "
                    + "WHERE id = ?", agentId);

            // Act and Assert: the refusal reaches the publisher.
            assertThatThrownBy(() -> publishNotice(tenant.member().getUser())).isInstanceOf(ForbiddenException.class);
            // The channel holds no message.
            assertThat(messagesInTheChannel(channelId)).isZero();
        }
    }
}
