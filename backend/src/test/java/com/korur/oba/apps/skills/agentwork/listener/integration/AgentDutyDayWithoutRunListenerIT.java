package com.korur.oba.apps.skills.agentwork.listener.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.awaitility.Awaitility;

// 3. Java SDK
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.event.AgentDutyDayWithoutRunEvent;
import com.korur.oba.apps.skills.agentwork.helper.AgentDutyRunNoticeRequester;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * Proves on the real application that a committed request for the notice of a duty's day without a run tells the duty's
 * named person in the Updates channel, once, and that a rolled back request or a notice that cannot be posted leaves no
 * message.
 *
 * Bigger picture:
 * The notice is posted after the commit on the routine executor. So a test waits for the reply it expects, and one that
 * expects no further message first waits until that executor has no work left.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
@DisplayName("The notice of a duty's day without a run")
class AgentDutyDayWithoutRunListenerIT extends AbstractAgentRunIT {

    private static final LocalDate DAY = LocalDate.parse("2026-11-30");

    @Autowired
    private AgentDutyRunNoticeRequester agentDutyRunNoticeRequester;

    @Autowired
    private DutyQueryService dutyQueryService;

    @Autowired
    private DeliveryProposalProperties deliveryProposalProperties;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    private UUID agentUserId;
    private UUID organizationId;
    private UUID namedPersonId;
    private UUID dutyId;

    // An active duty without a run. The named person is the MEMBER, while the agent's owner and the duty's approver are
    // the OWNER, so a notice for the wrong person shows.
    @BeforeEach
    void setUpActiveDuty() throws Exception {
        String agentId = fireableAgent();
        agentUserId = UUID.fromString(agentId);
        organizationId = tenant.organization().getId();
        namedPersonId = tenant.member().getUser().getId();
        dutyId = insertActiveDuty(agentId);
        jdbcTemplate.update("UPDATE skills.duties SET named_user_id = ? WHERE id = ?", namedPersonId, dutyId);
    }

    @Test
    @DisplayName("A day without a run gives one reply in Updates that mentions only the named person")
    void dayWithoutRun_tellsTheNamedPersonInUpdates() {
        // Arrange: the organization has its Updates channel.
        UUID channelId = insertUpdatesChannel();

        // Act: the notice is requested in a transaction that commits.
        requestNotice(false);

        // Assert: one reply under the agent's message of the day links the duty, says the day and mentions the person.
        UUID replyId = awaitTheOnlyReply(channelId);
        assertThat(jdbcTemplate.queryForObject("SELECT content FROM kazan.chat_messages WHERE id = ?", String.class,
                replyId)).isEqualTo("Named person: <@" + namedPersonId + ">\nDuty run: [This duty]("
                        + deliveryProposalProperties.webUrl() + "/duties/" + dutyId + ") had no run on 2026-11-30 "
                        + "(UTC). An ADMIN or an OWNER can open it in the Agents app.");
        assertThat(mentionedUserIds(replyId)).containsExactly(namedPersonId);
    }

    @Test
    @DisplayName("A request that is rolled back tells nobody")
    void rolledBackRequest_tellsNobody() {
        // Arrange: the organization has its Updates channel.
        UUID channelId = insertUpdatesChannel();

        // Act: the notice is requested in a transaction that is rolled back.
        requestNotice(true);
        awaitFireRoundsDone();

        // Assert: the channel has no message.
        assertThat(count("SELECT count(*) FROM kazan.chat_messages WHERE channel_id = ?", channelId)).isZero();
    }

    @Test
    @DisplayName("The same notice handled twice gives one reply with one mention")
    void sameNoticeTwice_givesOneReply() {
        // Arrange: one notice is posted.
        UUID channelId = insertUpdatesChannel();
        AgentDutyDayWithoutRunEvent event = new AgentDutyDayWithoutRunEvent(organizationId, UUID.randomUUID(), dutyId,
                agentUserId, DAY);
        publishInTransaction(event);
        UUID firstReplyId = awaitTheOnlyReply(channelId);

        // Act: the same event is published in a second transaction.
        publishInTransaction(event);
        awaitFireRoundsDone();

        // Assert: the first reply is still the only one, with one mention.
        assertThat(replyIdsUnderTheDayMessage(channelId)).containsExactly(firstReplyId);
        assertThat(mentionedUserIds(firstReplyId)).containsExactly(namedPersonId);
    }

    @Test
    @DisplayName("Without an Updates channel nothing is posted")
    void withoutUpdatesChannel_postsNothing() {
        // Arrange: the organization has no Updates channel, so its notice is refused.

        // Act: the notice is requested, and its handling on the routine executor is done.
        requestNotice(false);
        awaitFireRoundsDone();

        // Assert: the agent posted nothing.
        assertThat(count("SELECT count(*) FROM kazan.chat_messages WHERE author_id = ?", agentUserId)).isZero();
    }

    // Requests the notice for the stored duty in a transaction, as a caller that found the day without a run does.
    private void requestNotice(boolean rolledBack) {
        new TransactionTemplate(transactionManager).executeWithoutResult((TransactionStatus transaction) -> {
            Duty duty = dutyQueryService.findDuty(organizationId, dutyId).orElseThrow();
            agentDutyRunNoticeRequester.requestNoticeOfDayWithoutRun(duty, DAY);
            if (rolledBack) {
                transaction.setRollbackOnly();
            }
        });
    }

    private void publishInTransaction(AgentDutyDayWithoutRunEvent event) {
        new TransactionTemplate(transactionManager).executeWithoutResult((TransactionStatus transaction) ->
                eventPublisher.publishEvent(event));
    }

    // Gives the organization its Updates channel and returns its id. A tenant is built through the repositories, so
    // its organization has no channels until one is inserted.
    private UUID insertUpdatesChannel() {
        UUID updatesChannelId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, "
                + "organization_id) VALUES (?, 'Updates', 'updates', 'TEXT', 'DAILY_UPDATES', 'PUBLIC', ?)",
                updatesChannelId, organizationId);
        return updatesChannelId;
    }

    // Waits until the notice is posted, and returns the one reply that carries it.
    private UUID awaitTheOnlyReply(UUID channelId) {
        Awaitility.await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(replyIdsUnderTheDayMessage(channelId)).hasSize(1));
        return replyIdsUnderTheDayMessage(channelId).getFirst();
    }

    // The agent's replies in the thread under its message of the day.
    private List<UUID> replyIdsUnderTheDayMessage(UUID channelId) {
        return jdbcTemplate.queryForList("SELECT reply.id FROM kazan.chat_messages reply "
                + "JOIN kazan.chat_threads thread ON thread.id = reply.thread_id "
                + "JOIN kazan.chat_messages root ON root.id = thread.root_message_id "
                + "WHERE root.channel_id = ? AND root.author_id = ? AND root.thread_id IS NULL AND reply.author_id = ?",
                UUID.class, channelId, agentUserId, agentUserId);
    }

    // The people the message mentions, one entry per stored mention.
    private List<UUID> mentionedUserIds(UUID messageId) {
        return jdbcTemplate.queryForList("SELECT user_id FROM kazan.chat_message_mentions WHERE message_id = ?",
                UUID.class, messageId);
    }
}
