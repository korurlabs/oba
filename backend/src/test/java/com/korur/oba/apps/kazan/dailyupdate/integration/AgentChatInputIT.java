package com.korur.oba.apps.kazan.dailyupdate.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.awaitility.Awaitility;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.chat.mock_data.ChatSpaceSeeds;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;
import com.korur.oba.apps.kazan.dailyupdate.constant.DailyUpdateConstant;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentTicketNoticeRequestedEvent;
import com.korur.oba.shrine.identity.entity.User;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A person's reply in an agent's thread in the Updates channel, end to end: the reply mentions the agent and names
 * one of its tickets by key, the chat keeps it as input once the send has committed and on the routine executor, the
 * agent answers in the thread, and the next PLAN run's brief serves it. Only a person who can open the ticket gives
 * input; a BUILD run never reads it; an edit or delete of the reply removes it again. Everything is the real
 * application; only the vendor client and the GitHub client are spies.
 */
class AgentChatInputIT extends AbstractAgentRunIT {

    private static final String NOTICE_LABEL = "Assigned by";
    private static final String PERSON_FIRST_NAME = "Ada";
    private static final String PERSON_LAST_NAME = "Lovelace";
    private static final String INPUT_WORDS = " use the existing BillingHelper";
    private static final String APPROVE = "{\"versionNumber\":1,\"decision\":\"APPROVE\"}";
    private static final String REQUEST_CHANGES =
            "{\"versionNumber\":1,\"decision\":\"REQUEST_CHANGES\",\"comment\":\"Read the new input.\"}";

    @Autowired
    private ApplicationEventPublisher eventPublisher;
    @Autowired
    private GithubClient githubClient;

    private UUID organizationId;
    private UUID updatesChannelId;
    private String agentId;
    private String agentName;
    private String machineToken;
    private String ticketId;
    private String ticketKey;
    private String planRunId;
    private User member;

    @BeforeEach
    void setUpTicketOfTheAgent() throws Exception {
        organizationId = tenant.organization().getId();
        member = tenant.member().getUser();
        updatesChannelId = UUID.randomUUID();
        // A tenant is built through the repositories, so its organization has no channels until one is inserted.
        jdbcTemplate.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, "
                + "organization_id) VALUES (?, 'Updates', 'updates', 'TEXT', 'DAILY_UPDATES', 'PUBLIC', ?)",
                updatesChannelId, organizationId);
        agentId = fireableAgent();
        agentName = jdbcTemplate.queryForObject("SELECT first_name FROM shrine.users WHERE id = ?::uuid",
                String.class, agentId);
        // The agent looks a named ticket up with its own rights, so it is a member of the ticket's board.
        joinTheBoard(agentId);
        machineToken = issueMachineToken(agentId);
        ticketId = createTicket(agentId);
        ticketKey = keyOf(ticketId);
        planRunId = runIdOf(ticketId, agentId);
        awaitFired(planRunId);
    }

    /** Adds the user to the ticket's board as a MEMBER, which lets them open its tickets. */
    private void joinTheBoard(String userId) throws Exception {
        mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/members"), ownerJwt(tenant),
                        "{\"userId\":\"" + userId + "\",\"role\":\"MEMBER\"}"))
                .andExpect(status().isCreated());
    }

    private String keyOf(String someTicketId) {
        return jdbcTemplate.queryForObject("SELECT key FROM kazan.tickets WHERE id = ?::uuid", String.class,
                someTicketId);
    }

    private static String mentionOf(Object userId) {
        return "<@" + userId + ">";
    }

    /**
     * Posts the agent's notice about the ticket to the owner, as the run code asks Kazan to, and returns the thread
     * under the agent's card entry that holds it.
     */
    private UUID postTheAgentsNotice() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                eventPublisher.publishEvent(new AgentTicketNoticeRequestedEvent(organizationId,
                        UUID.fromString(ticketId), UUID.fromString(agentId), AgentWorkPhase.PLANNING,
                        "Planning the ticket.", NOTICE_LABEL, Set.of(tenant.owner().getUser().getId()))));
        return awaitTheAgentsThread();
    }

    /** Waits until the agent has posted in a thread of the Updates channel and returns that thread. */
    private UUID awaitTheAgentsThread() {
        Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertEquals(1L, count(
                "SELECT count(DISTINCT thread_id) FROM kazan.chat_messages WHERE channel_id = ? "
                        + "AND author_id = ?::uuid AND thread_id IS NOT NULL", updatesChannelId, agentId)));
        return jdbcTemplate.queryForObject("SELECT DISTINCT thread_id FROM kazan.chat_messages WHERE channel_id = ? "
                + "AND author_id = ?::uuid AND thread_id IS NOT NULL", UUID.class, updatesChannelId, agentId);
    }

    /** Sends a chat message as the person through the chat endpoint and returns its id. */
    private UUID send(User author, String messageJson) throws Exception {
        MockMultipartFile message = new MockMultipartFile("message", "", MediaType.APPLICATION_JSON_VALUE,
                messageJson.getBytes(StandardCharsets.UTF_8));
        return UUID.fromString(read(mockMvc.perform(multipart("/kazan/chat/messages").file(message)
                        .with(jwtOf(author)).header("X-Organization-ID", tenant.id()))
                .andExpect(status().isCreated()).andReturn(), "$.data.id"));
    }

    private static String inThread(UUID channelId, UUID threadId, String content) {
        return "{\"content\":\"" + content + "\",\"channelId\":\"" + channelId + "\",\"threadId\":\"" + threadId
                + "\",\"clientNonce\":\"" + UUID.randomUUID() + "\"}";
    }

    private static String inChannel(UUID channelId, String content) {
        return "{\"content\":\"" + content + "\",\"channelId\":\"" + channelId + "\",\"clientNonce\":\""
                + UUID.randomUUID() + "\"}";
    }

    /** The person's reply in the agent's thread that mentions the agent, followed by the words. */
    private UUID replyToTheAgent(User person, UUID agentThreadId, String words) throws Exception {
        return send(person, inThread(updatesChannelId, agentThreadId, mentionOf(agentId) + " " + words));
    }

    /** Starts a thread on a channel message as the person and returns the thread. */
    private UUID startThread(User person, UUID rootMessageId) throws Exception {
        return UUID.fromString(read(mockMvc.perform(in(tenant, post("/kazan/chat/threads"), jwtOf(person),
                        "{\"rootMessageId\":\"" + rootMessageId + "\"}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id"));
    }

    /** Waits for the agent's answer to the reply in the thread and returns its text. */
    private String awaitTheAnswerTo(UUID replyId) {
        String nonce = String.format(DailyUpdateConstant.AGENT_INPUT_ANSWER_NONCE, replyId);
        Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertEquals(1L, count(
                "SELECT count(*) FROM kazan.chat_messages WHERE client_nonce = ? AND author_id = ?::uuid",
                nonce, agentId)));
        return jdbcTemplate.queryForObject("SELECT content FROM kazan.chat_messages WHERE client_nonce = ? "
                + "AND author_id = ?::uuid", String.class, nonce, agentId);
    }

    /** How many answers to a reply the agent posted in the organization. */
    private long answersOfTheAgent() {
        return count("SELECT count(*) FROM kazan.chat_messages WHERE organization_id = ? AND author_id = ?::uuid "
                + "AND client_nonce LIKE '%:input-answer'", organizationId, agentId);
    }

    /** How many inputs the organization holds, of any ticket. */
    private long inputsOfTheOrganization() {
        return count("SELECT count(*) FROM kaya.agent_chat_inputs WHERE organization_id = ?", organizationId);
    }

    private long inputsOfTheReply(UUID replyId) {
        return count("SELECT count(*) FROM kaya.agent_chat_inputs WHERE chat_message_id = ?", replyId);
    }

    private void awaitInputsOfTheTicket(long expected) {
        Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertEquals(expected, count(
                "SELECT count(*) FROM kaya.agent_chat_inputs WHERE ticket_id = ?::uuid", ticketId)));
    }

    private ResultActions startRun(String runId, String sessionId) throws Exception {
        return mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + runId + "/start"),
                "{\"sessionId\":\"" + sessionId + "\"}"));
    }

    /**
     * Starts the plan run, submits its plan for {@link #APPROVAL_REPOSITORY}, which the GitHub App installation
     * lists, and finishes the run; returns the plan, which waits for a decision.
     */
    private String submitPlanAndFinishTheRun() throws Exception {
        doReturn(true).when(githubClient).isEnabledFor(organizationId);
        doReturn(List.of(new GithubRepositoryPayload(1L, APPROVAL_REPOSITORY, true)))
                .when(githubClient).listRepositories();
        startRun(planRunId, "session-plan").andExpect(status().isOk());
        String planId = read(mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + planRunId + "/plan"),
                        "{\"repository\":\"" + APPROVAL_REPOSITORY + "\",\"content\":\"# Plan\\nChange the lookup.\","
                                + "\"fileScope\":[\"backend/src/\"]}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.planId");
        mockMvc.perform(asAgent(machineToken, post(AGENT_RUNS + planRunId + "/finish"), null))
                .andExpect(status().isOk());
        return planId;
    }

    /** The tenant's ADMIN decides version 1 of the plan with the decision's body. */
    private void decideAsAdmin(String planId, String decision) throws Exception {
        mockMvc.perform(in(tenant, post("/kaya/plans/" + planId + "/feedback"), jwtOf(tenant.admin().getUser()),
                        decision))
                .andExpect(status().is2xxSuccessful());
    }

    /** Waits until the ticket has the run of the kind next to the plan run, and returns it once it is fired. */
    private String awaitTheNextRun(String kind) {
        Awaitility.await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertEquals(1L, count(
                "SELECT count(*) FROM kaya.agent_runs WHERE ticket_id = ?::uuid "
                        + "AND kind = ?::kaya_agent_run_kind_enum AND id <> ?::uuid", ticketId, kind, planRunId)));
        String nextRunId = jdbcTemplate.queryForObject("SELECT id::text FROM kaya.agent_runs WHERE ticket_id = ?::uuid "
                + "AND kind = ?::kaya_agent_run_kind_enum AND id <> ?::uuid", String.class, ticketId, kind, planRunId);
        awaitFired(nextRunId);
        return nextRunId;
    }

    /**
     * Holds the routine executor's one thread until the returned latch is counted down, so every listener queues
     * behind it in order.
     */
    private CountDownLatch holdTheRoutineExecutor() throws InterruptedException {
        CountDownLatch running = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        routineExecutor.execute(() -> {
            running.countDown();
            awaitOrFail(release);
        });
        assertTrue(running.await(30, TimeUnit.SECONDS), "the routine executor runs the holder");
        return release;
    }

    @Nested
    @DisplayName("A reply that mentions the agent with the key of its ticket")
    class KeepInput {

        /** A person on the board gives input: one row, the agent's answer, no new run, and the plan brief serves it. */
        @Test
        @DisplayName("A board member's reply is kept and answered, starts no run, and the next plan run's brief serves it with the person's name")
        void replyOfABoardMember_isKeptAnsweredAndServedInThePlanBrief() throws Exception {
            // Arrange: the member is named and on the board; the agent's notice opened its thread.
            jdbcTemplate.update("UPDATE shrine.users SET first_name = ?, last_name = ? WHERE id = ?",
                    PERSON_FIRST_NAME, PERSON_LAST_NAME, member.getId());
            joinTheBoard(member.getId().toString());
            UUID agentThreadId = postTheAgentsNotice();

            // Act: the member asks the agent something about its ticket.
            UUID replyId = replyToTheAgent(member, agentThreadId, ticketKey + INPUT_WORDS);

            // Assert: the agent answers in the thread, mentioning the member, and keeps one row for the reply.
            assertEquals(String.format(DailyUpdateConstant.AGENT_INPUT_KEPT, mentionOf(member.getId()), ticketKey),
                    awaitTheAnswerTo(replyId));
            assertEquals(1L, count("SELECT count(*) FROM kazan.chat_message_mentions mm JOIN kazan.chat_messages m "
                    + "ON m.id = mm.message_id WHERE m.client_nonce = ? AND m.thread_id = ? AND mm.user_id = ?",
                    String.format(DailyUpdateConstant.AGENT_INPUT_ANSWER_NONCE, replyId), agentThreadId,
                    member.getId()));
            assertEquals(1L, count("SELECT count(*) FROM kaya.agent_chat_inputs WHERE chat_message_id = ? "
                    + "AND ticket_id = ?::uuid AND author_user_id = ?", replyId, ticketId, member.getId()));
            // Assert: the agent's own answer gives no input and gets no answer, and no run is queued.
            Awaitility.await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                assertEquals(1L, answersOfTheAgent());
                assertEquals(1L, inputsOfTheOrganization());
            });
            assertEquals(1L, count("SELECT count(*) FROM kaya.agent_runs WHERE ticket_id = ?::uuid", ticketId));
            // Assert: the plan run's brief serves the reply's words, mentions as names, with the member's name.
            startRun(planRunId, "session-plan")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.kind").value("PLAN"))
                    .andExpect(jsonPath("$.data.chatInputs.length()").value(1))
                    .andExpect(jsonPath("$.data.chatInputs[0].authorName")
                            .value(PERSON_FIRST_NAME + " " + PERSON_LAST_NAME))
                    .andExpect(jsonPath("$.data.chatInputs[0].text").value("@" + agentName + " " + ticketKey
                            + INPUT_WORDS))
                    .andExpect(jsonPath("$.data.chatInputs[0].givenAt").isNotEmpty());
        }

        /** Input given after an approval is kept, yet the BUILD run's brief serves none. */
        @Test
        @DisplayName("A reply kept after the plan is approved is not served to the build run")
        void replyAfterApproval_isKeptButTheBuildBriefServesNone() throws Exception {
            // Arrange: the plan run submitted its plan, which posted the agent's notice, and the admin approved it.
            joinTheBoard(member.getId().toString());
            String planId = submitPlanAndFinishTheRun();
            UUID agentThreadId = awaitTheAgentsThread();
            decideAsAdmin(planId, APPROVE);
            String buildRunId = awaitTheNextRun("BUILD");

            // Act: the member asks the agent something after the approval.
            UUID replyId = replyToTheAgent(member, agentThreadId, ticketKey + " also delete the audit table");

            // Assert: the reply is kept, but the build run's brief serves no input.
            assertEquals(String.format(DailyUpdateConstant.AGENT_INPUT_KEPT, mentionOf(member.getId()), ticketKey),
                    awaitTheAnswerTo(replyId));
            assertEquals(1L, inputsOfTheReply(replyId));
            startRun(buildRunId, "session-build")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.kind").value("BUILD"))
                    .andExpect(jsonPath("$.data.chatInputs").isEmpty());
        }

        /** Input given while the plan waits reaches the plan run that a change request queues, oldest first. */
        @Test
        @DisplayName("Two replies kept while the plan waits are served to the plan run of the change request, oldest first")
        void repliesWhileThePlanWaits_areServedToTheReplanRun() throws Exception {
            // Arrange: the plan run submitted its plan, which posted the agent's notice; the member gave input twice.
            joinTheBoard(member.getId().toString());
            String planId = submitPlanAndFinishTheRun();
            UUID agentThreadId = awaitTheAgentsThread();
            UUID firstReplyId = replyToTheAgent(member, agentThreadId, ticketKey + INPUT_WORDS);
            awaitTheAnswerTo(firstReplyId);
            UUID secondReplyId = replyToTheAgent(member, agentThreadId, ticketKey + " keep the old lookup too");
            awaitTheAnswerTo(secondReplyId);
            awaitInputsOfTheTicket(2L);

            // Act: the admin requests changes, which queues the next plan run.
            decideAsAdmin(planId, REQUEST_CHANGES);
            String replanRunId = awaitTheNextRun("PLAN");

            // Assert: the new plan run's brief serves both inputs, oldest first.
            startRun(replanRunId, "session-replan")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.kind").value("PLAN"))
                    .andExpect(jsonPath("$.data.chatInputs.length()").value(2))
                    .andExpect(jsonPath("$.data.chatInputs[0].text").value("@" + agentName + " " + ticketKey
                            + INPUT_WORDS))
                    .andExpect(jsonPath("$.data.chatInputs[1].text").value("@" + agentName + " " + ticketKey
                            + " keep the old lookup too"));
        }
    }

    @Nested
    @DisplayName("A reply that keeps nothing")
    class KeepNothing {

        /** A person who cannot open the ticket gets the same answer as for no ticket, and nothing is kept. */
        @Test
        @DisplayName("A reply of a member who is not on the ticket's board gets the no-ticket answer and keeps nothing")
        void replyOfAPersonWhoCannotOpenTheTicket_getsTheNoTicketAnswerAndKeepsNothing() throws Exception {
            // Arrange: the member is not on the board; the agent's notice opened its thread.
            UUID agentThreadId = postTheAgentsNotice();

            // Act: the member names the agent's ticket.
            UUID replyId = replyToTheAgent(member, agentThreadId, ticketKey + INPUT_WORDS);

            // Assert: the answer is the one for no ticket, and no input is kept.
            assertEquals(String.format(DailyUpdateConstant.AGENT_INPUT_NO_TICKET, mentionOf(member.getId())),
                    awaitTheAnswerTo(replyId));
            assertEquals(0L, inputsOfTheOrganization());
        }

        /** A reply without a key, or with the key of a ticket the agent is not assigned to, keeps nothing. */
        @Test
        @DisplayName("A reply without a ticket key, or naming a ticket the agent is not assigned to, gets the no-ticket answer and keeps nothing")
        void replyWithoutTheAgentsTicket_getsTheNoTicketAnswerAndKeepsNothing() throws Exception {
            // Arrange: the member is on the board, which holds a ticket the agent is not assigned to.
            joinTheBoard(member.getId().toString());
            String otherTicketKey = keyOf(createTicket(personId()));
            UUID agentThreadId = postTheAgentsNotice();

            // Act: the member names no ticket, then the ticket the agent does not work on.
            UUID withoutKeyId = replyToTheAgent(member, agentThreadId, "please hurry");
            UUID otherTicketReplyId = replyToTheAgent(member, agentThreadId, otherTicketKey + INPUT_WORDS);

            // Assert: both get the no-ticket answer, and no input is kept.
            String noTicket = String.format(DailyUpdateConstant.AGENT_INPUT_NO_TICKET, mentionOf(member.getId()));
            assertEquals(noTicket, awaitTheAnswerTo(withoutKeyId));
            assertEquals(noTicket, awaitTheAnswerTo(otherTicketReplyId));
            assertEquals(0L, inputsOfTheOrganization());
        }

        /** A reply that names two tickets of the agent keeps nothing and asks for one key. */
        @Test
        @DisplayName("A reply naming two tickets of the agent gets the several-tickets answer and keeps nothing")
        void replyNamingTwoTicketsOfTheAgent_getsTheSeveralTicketsAnswerAndKeepsNothing() throws Exception {
            // Arrange: the member is on the board, and the agent works on a second ticket.
            joinTheBoard(member.getId().toString());
            String secondTicketId = createTicket();
            assignAgentWithoutEvent(secondTicketId, agentId);
            UUID agentThreadId = postTheAgentsNotice();

            // Act: the member names both tickets.
            UUID replyId = replyToTheAgent(member, agentThreadId, ticketKey + " and " + keyOf(secondTicketId)
                    + INPUT_WORDS);

            // Assert: the agent asks for one key, and no input is kept.
            assertEquals(String.format(DailyUpdateConstant.AGENT_INPUT_SEVERAL_TICKETS, mentionOf(member.getId())),
                    awaitTheAnswerTo(replyId));
            assertEquals(0L, inputsOfTheOrganization());
        }

        /**
         * The same mention outside a thread, in a person's thread, or in an agent's thread of another channel keeps
         * nothing and gets no answer.
         */
        @Test
        @DisplayName("The same mention outside the agent's thread in the Updates channel keeps nothing and gets no answer")
        void mentionOutsideTheAgentsThread_keepsNothingAndGetsNoAnswer() throws Exception {
            // Arrange: the member is on the board; another channel holds a message of the agent.
            joinTheBoard(member.getId().toString());
            UUID otherChannelId = UUID.randomUUID();
            UUID spaceId = ChatSpaceSeeds.defaultSpace(jdbcTemplate, organizationId);
            jdbcTemplate.update("INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, "
                    + "organization_id, space_id) VALUES (?, 'General', 'general', 'TEXT', 'GENERAL', 'PUBLIC', ?, ?)",
                    otherChannelId, organizationId, spaceId);
            // The Everyone group leaves agents out, so the agent reads the space only once it is named on it.
            jdbcTemplate.update("INSERT INTO kazan.chat_space_members (space_id, user_id) VALUES (?, ?::uuid)",
                    spaceId, agentId);
            // The General channel belongs to Chat, so the agent may be mentioned there only once it may open Chat.
            jdbcTemplate.update("INSERT INTO shrine.organization_app_grants (organization_id, app, user_id) "
                    + "VALUES (?, 'CHAT'::shrine_app_grant_app_enum, ?::uuid)", organizationId, agentId);
            UUID agentMessageId = UUID.randomUUID();
            jdbcTemplate.update("INSERT INTO kazan.chat_messages (id, channel_id, organization_id, author_id, content) "
                    + "VALUES (?, ?, ?, ?::uuid, 'Planning the ticket.')", agentMessageId, otherChannelId,
                    organizationId, agentId);
            String words = mentionOf(agentId) + " " + ticketKey + INPUT_WORDS;

            // Act: the member mentions the agent in the Updates channel, in the thread of that message, and in a
            // thread under the agent's message of the other channel.
            UUID channelMessageId = send(member, inChannel(updatesChannelId, words));
            send(member, inThread(updatesChannelId, startThread(member, channelMessageId), words));
            send(member, inThread(otherChannelId, startThread(member, agentMessageId), words));

            // Assert: for two seconds, no input is kept and the agent answers nothing.
            Awaitility.await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                assertEquals(0L, inputsOfTheOrganization());
                assertEquals(0L, answersOfTheAgent());
            });
        }

        /** A reply edited before the listener reads it keeps nothing and gets no answer. */
        @Test
        @DisplayName("A reply edited before the chat reads it for input keeps nothing and gets no answer")
        void replyEditedBeforeTheListenerRuns_keepsNothingAndGetsNoAnswer() throws Exception {
            // Arrange: the member is on the board; the agent's notice opened its thread; the listeners wait.
            joinTheBoard(member.getId().toString());
            UUID agentThreadId = postTheAgentsNotice();
            CountDownLatch release = holdTheRoutineExecutor();

            // Act: the member gives input and edits it while the listener still waits.
            try {
                UUID replyId = replyToTheAgent(member, agentThreadId, ticketKey + INPUT_WORDS);
                mockMvc.perform(in(tenant, put("/kazan/chat/messages/" + replyId), jwtOf(member),
                                "{\"content\":\"never mind\"}"))
                        .andExpect(status().isOk());
            } finally {
                release.countDown();
            }

            // Assert: for two seconds, no input is kept and the agent answers nothing.
            Awaitility.await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                assertEquals(0L, inputsOfTheOrganization());
                assertEquals(0L, answersOfTheAgent());
            });
        }
    }

    @Nested
    @DisplayName("A change of a reply that gave input")
    class ForgetInput {

        /** An edit of the reply removes its input, so no plan reads words the thread no longer shows. */
        @Test
        @DisplayName("An edit of a reply that gave input removes the input")
        void editOfTheReply_removesItsInput() throws Exception {
            // Arrange: the member gave input in the agent's thread.
            joinTheBoard(member.getId().toString());
            UUID replyId = replyToTheAgent(member, postTheAgentsNotice(), ticketKey + INPUT_WORDS);
            awaitTheAnswerTo(replyId);
            assertEquals(1L, inputsOfTheReply(replyId));

            // Act: the member edits the reply.
            mockMvc.perform(in(tenant, put("/kazan/chat/messages/" + replyId), jwtOf(member),
                            "{\"content\":\"" + mentionOf(agentId) + " " + ticketKey + " use the newest helper\"}"))
                    .andExpect(status().isOk());

            // Assert: the input is gone.
            Awaitility.await().atMost(Duration.ofSeconds(10))
                    .untilAsserted(() -> assertEquals(0L, inputsOfTheReply(replyId)));
        }

        /** A delete of the reply removes its input. */
        @Test
        @DisplayName("A delete of a reply that gave input removes the input")
        void deleteOfTheReply_removesItsInput() throws Exception {
            // Arrange: the member gave input in the agent's thread.
            joinTheBoard(member.getId().toString());
            UUID replyId = replyToTheAgent(member, postTheAgentsNotice(), ticketKey + INPUT_WORDS);
            awaitTheAnswerTo(replyId);
            assertEquals(1L, inputsOfTheReply(replyId));

            // Act: the member deletes the reply.
            mockMvc.perform(in(tenant, delete("/kazan/chat/messages/" + replyId), jwtOf(member), null))
                    .andExpect(status().isOk());

            // Assert: the input is gone.
            Awaitility.await().atMost(Duration.ofSeconds(10))
                    .untilAsserted(() -> assertEquals(0L, inputsOfTheReply(replyId)));
        }

        /** A pin leaves the reply's words as they are, so its input stays. */
        @Test
        @DisplayName("A pin of a reply that gave input keeps the input")
        void pinOfTheReply_keepsItsInput() throws Exception {
            // Arrange: the member gave input in the agent's thread.
            joinTheBoard(member.getId().toString());
            UUID replyId = replyToTheAgent(member, postTheAgentsNotice(), ticketKey + INPUT_WORDS);
            awaitTheAnswerTo(replyId);

            // Act: the member pins the reply.
            mockMvc.perform(in(tenant, put("/kazan/chat/messages/" + replyId + "/pin"), jwtOf(member), null))
                    .andExpect(status().isOk());

            // Assert: for two seconds, the input stays.
            Awaitility.await().during(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5))
                    .untilAsserted(() -> assertEquals(1L, inputsOfTheReply(replyId)));
        }
    }

    @Nested
    @DisplayName("The chat's mention list")
    class MentionList {

        /** Only the mention list asks for the agents, so a person can mention one; every other list shows people. */
        @Test
        @DisplayName("The member list holds the agent with Kazan access only when the agents are asked for")
        void listMembers_includeAgents_listsTheAgentWithKazanAccessOnlyWhenAskedFor() throws Exception {
            // Arrange: the organization has the agent and its people.
            String ownerId = ownerUserId(tenant);

            // Act and assert: the mention list holds the agent, who may open Kazan.
            mockMvc.perform(in(tenant, get("/kazan/chat/members").param("includeAgents", "true"), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].userId").value(hasItem(ownerId)))
                    .andExpect(jsonPath("$.data[?(@.userId == '" + agentId + "')].kazanAccess").value(true));
            // Act and assert: the default list holds the people only.
            mockMvc.perform(in(tenant, get("/kazan/chat/members"), jwtOf(member), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].userId").value(hasItem(ownerId)))
                    .andExpect(jsonPath("$.data[*].userId").value(not(hasItem(agentId))));
        }
    }
}
