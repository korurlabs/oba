package com.korur.oba.apps.kazan.dailyupdate.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.awaitility.Awaitility;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentTicketNoticeRequestedEvent;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * An agent's notices about its tickets are posted in the organization's Updates channel, in the agent's name,
 * as replies in the thread under the agent's one root message of the business day, once the publishing change
 * has committed and on the routine executor. Each reply leads with the ticket's key and mentions the recipients
 * who can read the channel. An agent's own ticket comment gives no notice.
 */
class AgentTicketNoticeIT extends AbstractAgentIT {

    private static final String NOTICE_LABEL = "Owner";

    @Autowired
    private ApplicationEventPublisher eventPublisher;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private Tenant tenant;
    private UUID organizationId;
    private String boardId;
    private String ticketId;
    private String ticketKey;
    private String agentId;
    private String agentToken;
    private UUID updatesChannelId;

    @BeforeEach
    void setUp() throws Exception {
        tenant = newTenant();
        organizationId = tenant.organization().getId();
        updatesChannelId = UUID.randomUUID();
        // A tenant is built through the repositories, so its organization has no channels until one is inserted.
        jdbcTemplate.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, "
                + "organization_id) VALUES (?, 'Updates', 'updates', 'TEXT', 'DAILY_UPDATES', 'PUBLIC', ?)",
                updatesChannelId, organizationId);
        String prefix = "N" + uniqueSuffix().substring(0, 8).toUpperCase();
        boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        String sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"),
                ownerJwt(tenant), "{\"name\":\"Sprint\"}")).andExpect(status().is2xxSuccessful()).andReturn(),
                "$.data.id");
        agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
        giveAgentToTenantOwner(tenant, agentId);
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), ownerJwt(tenant),
                        "{\"userId\":\"" + agentId + "\",\"role\":\"MEMBER\"}"))
                .andExpect(status().isCreated());
        agentToken = issueToken(tenant, agentId);
        MvcResult created = mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant),
                        "{\"title\":\"Ticket\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\",\"status\":\"TODO\","
                                + "\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn();
        ticketId = read(created, "$.data.id");
        ticketKey = read(created, "$.data.key");
    }

    /** Publishes the event inside a transaction, as the production code does, so the listener runs after commit. */
    private void publishNotice(String text, User... recipients) {
        Set<UUID> recipientIds = Set.of(java.util.Arrays.stream(recipients).map(User::getId).toArray(UUID[]::new));
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                eventPublisher.publishEvent(new AgentTicketNoticeRequestedEvent(organizationId,
                        UUID.fromString(ticketId), UUID.fromString(agentId), AgentWorkPhase.BACK_TO_TODO, text,
                        NOTICE_LABEL, recipientIds)));
    }

    /** The ids of the live root messages of the Updates channel, those that sit in no thread. */
    private List<UUID> rootMessageIds() {
        return jdbcTemplate.queryForList("SELECT id FROM kazan.chat_messages WHERE channel_id = ? "
                + "AND thread_id IS NULL AND deleted = false", UUID.class, updatesChannelId);
    }

    /** How many replies sit under the thread of the root, newest last. */
    private List<UUID> replyIds(UUID threadId) {
        return jdbcTemplate.queryForList("SELECT id FROM kazan.chat_messages WHERE thread_id = ? "
                + "AND deleted = false ORDER BY created_at, id", UUID.class, threadId);
    }

    private long mentionRows(UUID messageId, UUID userId) {
        return count("SELECT count(*) FROM kazan.chat_message_mentions WHERE message_id = ? AND user_id = ?",
                messageId, userId);
    }

    private long messagesInTheUpdatesChannel() {
        return count("SELECT count(*) FROM kazan.chat_messages WHERE channel_id = ?", updatesChannelId);
    }

    @Nested
    @DisplayName("An agent's notices in the Updates channel")
    class PostNotices {

        /**
         * Two notices of one agent on one business day share one root message, one thread on it and two replies.
         * Each reply starts with the label line, then holds the ticket's key on the next line, and carries a
         * mention row for each recipient.
         */
        @Test
        @DisplayName("Two notices of one agent on one day make one root, one thread and two replies, each led by the label, mentioning the recipients, then the ticket's key")
        void twoNoticesOnOneDay_giveOneRootOneThreadAndTwoRepliesWithMentions() {
            // Arrange: the owner and the admin are the recipients; the Updates channel and the ticket exist.
            User owner = tenant.owner().getUser();
            User admin = tenant.admin().getUser();

            // Act: the first notice is posted, and the second once the first reply is stored.
            publishNotice("Plan is ready for review", owner, admin);
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                    assertEquals(1L, count("SELECT count(*) FROM kazan.chat_messages WHERE channel_id = ? "
                            + "AND thread_id IS NOT NULL", updatesChannelId)));
            publishNotice("The run ended", owner, admin);

            // Assert: one root, one thread, two replies that lead with the label, mention both recipients and
            // then name the ticket by its key.
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                List<UUID> roots = rootMessageIds();
                assertEquals(1, roots.size());
                String rootContent = jdbcTemplate.queryForObject(
                        "SELECT content FROM kazan.chat_messages WHERE id = ?", String.class, roots.get(0));
                assertTrue(rootContent.startsWith("Updates of "), rootContent);
                List<UUID> threads = jdbcTemplate.queryForList(
                        "SELECT id FROM kazan.chat_threads WHERE root_message_id = ?", UUID.class, roots.get(0));
                assertEquals(1, threads.size());
                List<UUID> replies = replyIds(threads.get(0));
                assertEquals(2, replies.size());
                for (UUID reply : replies) {
                    String content = jdbcTemplate.queryForObject(
                            "SELECT content FROM kazan.chat_messages WHERE id = ?", String.class, reply);
                    assertTrue(content.startsWith(NOTICE_LABEL + ": "), content);
                    assertTrue(content.contains("\n" + ticketKey + ": "), content);
                    assertEquals(1L, mentionRows(reply, owner.getId()));
                    assertEquals(1L, mentionRows(reply, admin.getId()));
                }
            });
        }

        /**
         * A recipient without a membership cannot read the Updates channel, so the chat would refuse a mention of
         * them. The notice leaves them out and still mentions the recipient who can read it.
         */
        @Test
        @DisplayName("A recipient who cannot read the Updates channel is left out of the mentions while the others are mentioned")
        void recipientWhoCannotReadTheChannel_isLeftOutAndTheOthersAreMentioned() {
            // Arrange: the owner can read the channel; a user without a membership in the organization cannot.
            User owner = tenant.owner().getUser();
            User outsider = createUser();

            // Act: the agent posts one notice that names both.
            publishNotice("Plan is ready for review", owner, outsider);

            // Assert: the reply mentions the owner and not the outsider.
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                List<UUID> replies = jdbcTemplate.queryForList("SELECT id FROM kazan.chat_messages "
                        + "WHERE channel_id = ? AND thread_id IS NOT NULL", UUID.class, updatesChannelId);
                assertEquals(1, replies.size());
                assertEquals(1L, mentionRows(replies.get(0), owner.getId()));
                assertEquals(0L, mentionRows(replies.get(0), outsider.getId()));
            });
        }

        /**
         * A ticket comment of an agent reaches nobody by itself and posts no notice: for two seconds after the
         * comment, the Updates channel holds no message.
         */
        @Test
        @DisplayName("An agent's ticket comment creates no message in the Updates channel")
        void agentTicketComment_createsNoMessageInTheUpdatesChannel() throws Exception {
            // Arrange: the ticket and an agent of the owner that is a member of its board exist from the set-up.

            // Act: the agent comments on the ticket.
            mockMvc.perform(post("/kazan/boards/" + boardId + "/tickets/" + ticketId + "/comments")
                            .header("Authorization", "Bearer " + agentToken).header("X-Organization-ID", tenant.id())
                            .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Plan is ready for review\"}"))
                    .andExpect(status().is2xxSuccessful());

            // Assert: for two seconds, the Updates channel stays empty.
            Awaitility.await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5))
                    .untilAsserted(() -> assertEquals(0L, messagesInTheUpdatesChannel()));
        }
    }
}
