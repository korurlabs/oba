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
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.dto.AgentWaitingItem;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentReminderRequestedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketNoticeRequestedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketPhaseChangedEvent;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * An agent's work of a business day shows on one daily update card in the organization's Updates channel, in the
 * agent's name: each phase of its work on a ticket sets the ticket's line on the card and the ticket's percentage,
 * once the publishing change has committed and on the routine executor. The agent's notices about its tickets are
 * replies in the thread under the card's entry; each leads with the label and the mentions of the recipients who
 * can read the channel, then the ticket's key. The morning reminder is one reply there per day. An agent's own
 * ticket comment gives no notice.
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
        // Only an agent assigned to the ticket writes its card line and the ticket's progress. The assignment is
        // stored without the event the ticket routes publish, so no routine fires.
        jdbcTemplate.update("INSERT INTO kazan.ticket_assignees (id, ticket_id, user_id) VALUES (?, ?, ?)",
                UUID.randomUUID(), UUID.fromString(ticketId), UUID.fromString(agentId));
    }

    /** Publishes the event inside a transaction, as the production code does, so the listener runs after commit. */
    private void publishNotice(String text, User... recipients) {
        Set<UUID> recipientIds = Set.of(java.util.Arrays.stream(recipients).map(User::getId).toArray(UUID[]::new));
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                eventPublisher.publishEvent(new AgentTicketNoticeRequestedEvent(organizationId,
                        UUID.fromString(ticketId), UUID.fromString(agentId), AgentWorkPhase.BACK_TO_TODO, text,
                        NOTICE_LABEL, recipientIds)));
    }

    /**
     * The ids of the live messages of the Updates channel that sit in no thread, such as each agent's message of the
     * day.
     */
    private List<UUID> messageIdsOutsideThreads() {
        return jdbcTemplate.queryForList("SELECT id FROM kazan.chat_messages WHERE channel_id = ? "
                + "AND thread_id IS NULL AND deleted = false", UUID.class, updatesChannelId);
    }

    /** The ids of the replies in the given thread, newest last. */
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

    /** Publishes the phase change inside a transaction, as agent work does, so the listener runs after commit. */
    private void publishPhase(AgentWorkPhase phase) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                eventPublisher.publishEvent(new AgentTicketPhaseChangedEvent(organizationId,
                        UUID.fromString(ticketId), UUID.fromString(agentId), phase)));
    }

    /**
     * Publishes the morning reminder of the ticket's plan, outside a transaction as the scheduler does, so the
     * listener has posted it when this returns.
     */
    private void publishReminder(User decider) {
        eventPublisher.publishEvent(new AgentReminderRequestedEvent(organizationId, UUID.fromString(agentId),
                List.of(new AgentWaitingItem(UUID.fromString(ticketId), ticketKey, AgentWorkPhase.PLAN_WAITING,
                        "Decide the plan", "Decider", Set.of(decider.getId())))));
    }

    /** The ids of the agent's live daily updates, its cards. */
    private List<UUID> agentCardIds() {
        return jdbcTemplate.queryForList("SELECT id FROM kazan.daily_updates WHERE author_id = ? AND deleted = false",
                UUID.class, UUID.fromString(agentId));
    }

    /** The percentage and note of the ticket's line on a card. */
    private Map<String, Object> ticketLine(UUID cardId) {
        return jdbcTemplate.queryForMap("SELECT percentage, note FROM kazan.daily_update_tickets "
                + "WHERE daily_update_id = ? AND ticket_id = ?", cardId, UUID.fromString(ticketId));
    }

    private Integer ticketPercentage() {
        return jdbcTemplate.queryForObject("SELECT percentage FROM kazan.tickets WHERE id = ?", Integer.class,
                UUID.fromString(ticketId));
    }

    @Nested
    @DisplayName("An agent's notices in the Updates channel")
    class PostNotices {

        /**
         * Two notices of one agent on one business day share one message of the day, the entry of the agent's card
         * of the day, one thread on it and two replies. Each reply starts with the label line, then holds the ticket's
         * key on the next line, and carries a mention row for each recipient.
         */
        @Test
        @DisplayName("Two notices of one agent on one day make one card entry, one thread and two replies, each led by the label, mentioning the recipients, then the ticket's key")
        void twoNoticesOnOneDay_giveOneCardEntryOneThreadAndTwoRepliesWithMentions() {
            // Arrange: the owner and the admin are the recipients; the Updates channel and the ticket exist.
            User owner = tenant.owner().getUser();
            User admin = tenant.admin().getUser();

            // Act: the first notice is posted, and the second once the first reply is stored.
            publishNotice("Plan is ready for review", owner, admin);
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                    assertEquals(1L, count("SELECT count(*) FROM kazan.chat_messages WHERE channel_id = ? "
                            + "AND thread_id IS NOT NULL", updatesChannelId)));
            publishNotice("The run ended", owner, admin);

            // Assert: one message of the day, one thread, two replies that lead with the label, mention both
            // recipients and then name the ticket by its key.
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                List<UUID> messagesOutsideThreads = messageIdsOutsideThreads();
                assertEquals(1, messagesOutsideThreads.size());
                List<UUID> cards = agentCardIds();
                assertEquals(1, cards.size());
                UUID cardOfTheDayMessage = jdbcTemplate.queryForObject(
                        "SELECT daily_update_id FROM kazan.chat_messages WHERE id = ?", UUID.class,
                        messagesOutsideThreads.get(0));
                assertEquals(cards.get(0), cardOfTheDayMessage);
                List<UUID> threads = jdbcTemplate.queryForList(
                        "SELECT id FROM kazan.chat_threads WHERE root_message_id = ?", UUID.class,
                        messagesOutsideThreads.get(0));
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

    @Nested
    @DisplayName("An agent's daily update card and morning reminder")
    class AgentCard {

        /**
         * The first phase of the day posts the agent's card with the ticket's line at the phase's percentage and
         * note, its entry in the Updates channel, and the percentage on the ticket; a later phase edits the same
         * card's line and the ticket's percentage.
         */
        @Test
        @DisplayName("A phase change creates the card with the ticket's line and writes the percentage to the ticket; a later one edits it")
        void phaseChange_createsTheCardAndWritesThePercentageToTheTicket() {
            // Arrange: the agent is a member of the ticket's board, so it may name the ticket on its card.

            // Act: the agent builds the approved plan.
            publishPhase(AgentWorkPhase.BUILDING);

            // Assert: one card with its entry in the channel, the line at building, and the ticket at 50.
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                List<UUID> cards = agentCardIds();
                assertEquals(1, cards.size());
                Map<String, Object> line = ticketLine(cards.get(0));
                assertEquals(50, line.get("percentage"));
                assertEquals("Building the approved plan.", line.get("note"));
                assertEquals(50, ticketPercentage());
                assertEquals(1L, count("SELECT count(*) FROM kazan.chat_messages WHERE channel_id = ? "
                        + "AND daily_update_id = ? AND deleted = false", updatesChannelId, cards.get(0)));
            });

            // Act: the agent's pull request opens.
            publishPhase(AgentWorkPhase.PR_OPEN);

            // Assert: the same card's line shows the open pull request, and the ticket is at 75.
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
                List<UUID> cards = agentCardIds();
                assertEquals(1, cards.size());
                assertEquals(75, ticketLine(cards.get(0)).get("percentage"));
                assertEquals(75, ticketPercentage());
            });
        }

        /**
         * The reminder job can run twice on one day, on one instance or on two. The second run gets the first
         * run's reply back from the chat, so the card's thread holds one reminder, which mentions the decider.
         */
        @Test
        @DisplayName("A reminder published twice on one day posts one reply under the card")
        void reminderTwiceOnOneDay_postsOneReply() {
            // Arrange: the owner decides the ticket's plan.
            User owner = tenant.owner().getUser();

            // Act: the reminder job runs twice.
            publishReminder(owner);
            publishReminder(owner);

            // Assert
            // One card, whose line shows the plan waiting.
            List<UUID> cards = agentCardIds();
            assertEquals(1, cards.size());
            assertEquals(25, ticketLine(cards.get(0)).get("percentage"));
            // One reply under the card's entry, under the reminder nonce, mentioning the owner.
            UUID cardEntryId = jdbcTemplate.queryForObject(
                    "SELECT id FROM kazan.chat_messages WHERE daily_update_id = ?", UUID.class, cards.get(0));
            List<UUID> replies = jdbcTemplate.queryForList("SELECT m.id FROM kazan.chat_messages m "
                    + "JOIN kazan.chat_threads t ON t.id = m.thread_id WHERE t.root_message_id = ? "
                    + "AND m.deleted = false", UUID.class, cardEntryId);
            assertEquals(1, replies.size());
            Map<String, Object> reply = jdbcTemplate.queryForMap(
                    "SELECT content, client_nonce FROM kazan.chat_messages WHERE id = ?", replies.get(0));
            String content = (String) reply.get("content");
            assertTrue(content.startsWith("Still waiting for people this morning:\n\nDecider: <@" + owner.getId()
                    + ">\n" + ticketKey + ": Decide the plan"), content);
            assertTrue(((String) reply.get("client_nonce")).startsWith(agentId + ":"));
            assertTrue(((String) reply.get("client_nonce")).endsWith(":reminder"));
            assertEquals(1L, mentionRows(replies.get(0), owner.getId()));
        }
    }
}
