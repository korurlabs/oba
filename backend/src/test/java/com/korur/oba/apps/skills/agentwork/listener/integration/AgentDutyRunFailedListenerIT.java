package com.korur.oba.apps.skills.agentwork.listener.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.awaitility.Awaitility;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunFailRequest;
import com.korur.oba.apps.skills.agentwork.enums.AgentDutyRunFailure;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.event.AgentDutyRunFailedEvent;
import com.korur.oba.apps.skills.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.skills.duty.service.DutyService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.shrine.identity.entity.User;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Purpose:
 * Proves on the real application that a duty run its session fails tells the duty's named person in the Updates
 * channel, once, and that a notice that cannot be posted leaves the run ended.
 *
 * Bigger picture:
 * The notice is posted after the commit on the routine executor. So a test waits for the reply or the error it expects,
 * and one that expects nothing first waits until that executor has no work left.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@DisplayName("The notice of a failed duty run")
class AgentDutyRunFailedListenerIT extends AbstractAgentRunIT {

    private static final String REASON = "SAMPLE_REASON";
    private static final String DETAIL = "Sample detail of the failure";
    private static final String FAILED_TEXT = "The run failed. An ADMIN, an OWNER or the agent's owner can see it "
            + "under Runs in the Agents app.";
    private static final String NOTICE_ERROR = "Notice of a failed duty run raised an error: runId=";

    @Autowired
    private DutyService dutyService;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    private User agent;
    private UUID organizationId;
    private UUID namedPersonId;
    private UUID dutyId;
    private String runId;

    // A running run of an active duty. The named person is the MEMBER, while the agent's owner and the duty's approver
    // are the OWNER, so a notice for the wrong person shows.
    @BeforeEach
    void setUpRunningDutyRun() throws Exception {
        String agentId = fireableAgent();
        agent = userRepository.findById(UUID.fromString(agentId)).orElseThrow();
        organizationId = tenant.organization().getId();
        namedPersonId = tenant.member().getUser().getId();
        dutyId = insertActiveDuty(agentId);
        jdbcTemplate.update("UPDATE skills.duties SET named_user_id = ? WHERE id = ?", namedPersonId, dutyId);
        runId = insertDutyRun(dutyId, agentId, AgentRunState.RUNNING);
    }

    @Test
    @DisplayName("A session that fails its duty run gives one reply in Updates that mentions only the named person")
    void sessionFailsTheRun_tellsTheNamedPersonInUpdates() {
        // Arrange: the organization has its Updates channel.
        UUID channelId = insertUpdatesChannel();

        // Act: the session fails the run with a reason and a detail.
        failTheRun();

        // Assert: one reply under the agent's message of the day mentions the named person and says the run failed.
        UUID replyId = awaitTheOnlyReply(channelId);
        assertThat(jdbcTemplate.queryForObject("SELECT content FROM kazan.chat_messages WHERE id = ?", String.class,
                replyId)).isEqualTo("Named person: <@" + namedPersonId + ">\nDuty run: " + FAILED_TEXT);
        assertThat(mentionedUserIds(replyId)).containsExactly(namedPersonId);
        // Everyone reads Updates, so no message there repeats what the session reported.
        assertThat(count("SELECT count(*) FROM kazan.chat_messages WHERE channel_id = ? "
                + "AND (strpos(content, ?) > 0 OR strpos(content, ?) > 0)", channelId, REASON, DETAIL)).isZero();
    }

    @Test
    @DisplayName("Without an Updates channel the run still ends as failed, and the error log names the run")
    @ExtendWith(OutputCaptureExtension.class)
    void noticeRefused_leavesTheRunFailedAndLogsTheRun(CapturedOutput output) {
        // Arrange: the organization has no Updates channel, so its notice is refused.

        // Act: the session fails the run.
        failTheRun();

        // Assert: the refused notice is logged as an error with the run id.
        Awaitility.await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(output.getAll()).containsPattern("ERROR .*" + NOTICE_ERROR + runId));
        // The run keeps its failed end, and the agent posted nothing.
        assertThat(run(runId)).containsEntry("state", "FAILED").containsEntry("failure_reason", REASON);
        assertThat(count("SELECT count(*) FROM kazan.chat_messages WHERE author_id = ?", agent.getId())).isZero();
    }

    @Test
    @DisplayName("A person who stops the duty cancels its run, and nobody is told")
    void personStopsTheDuty_tellsNobody() {
        // Arrange: the organization has its Updates channel.
        UUID channelId = insertUpdatesChannel();

        // Act: an admin stops the duty, and the work this started on the routine executor is done.
        dutyService.stopDuty(tenant.admin().getUser(), organizationId, dutyId);
        awaitFireRoundsDone();

        // Assert: the run is cancelled, and the channel has no message.
        assertThat(run(runId)).containsEntry("state", "CANCELLED");
        assertThat(count("SELECT count(*) FROM kazan.chat_messages WHERE channel_id = ?", channelId)).isZero();
    }

    @Test
    @DisplayName("The same failed end handled twice gives one reply with one mention")
    @ExtendWith(OutputCaptureExtension.class)
    void sameEndTwice_givesOneReply(CapturedOutput output) {
        // Arrange: the run failed, and its notice is posted.
        UUID channelId = insertUpdatesChannel();
        failTheRun();
        UUID firstReplyId = awaitTheOnlyReply(channelId);

        // Act: the session's second fail is refused, and the failed end is handled a second time.
        assertThatThrownBy(this::failTheRun).isInstanceOfSatisfying(ConflictException.class,
                (ConflictException refusal) -> assertThat(refusal.getErrorCode()).isEqualTo("SKL_AGW_019"));
        new TransactionTemplate(transactionManager).executeWithoutResult((TransactionStatus transaction) ->
                eventPublisher.publishEvent(new AgentDutyRunFailedEvent(organizationId, UUID.fromString(runId), dutyId,
                        agent.getId(), AgentDutyRunFailure.FAILED)));
        awaitFireRoundsDone();

        // Assert: the first reply is still the only one, with one mention.
        assertThat(replyIdsUnderTheDayMessage(channelId)).containsExactly(firstReplyId);
        assertThat(mentionedUserIds(firstReplyId)).containsExactly(namedPersonId);
        // The repeat was answered with the first reply; a refused repeat would leave one reply too.
        assertThat(output.getAll()).doesNotContain(NOTICE_ERROR + runId);
    }

    // Fails the run as the agent's session does.
    private void failTheRun() {
        agentRunService.fail(agent, UUID.fromString(runId), new AgentRunFailRequest(REASON, DETAIL));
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
                UUID.class, channelId, agent.getId(), agent.getId());
    }

    // The people the message mentions, one entry per stored mention.
    private List<UUID> mentionedUserIds(UUID messageId) {
        return jdbcTemplate.queryForList("SELECT user_id FROM kazan.chat_message_mentions WHERE message_id = ?",
                UUID.class, messageId);
    }
}
