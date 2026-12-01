package com.korur.oba.apps.kaya.agentwork.support;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.awaitility.Awaitility;

// 3. Java SDK
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketText;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.connect.routine.anthropic.client.AnthropicRoutineClient;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base of the agent run integration tests: per test an organization with a board and a sprint, a
 * published version of every loop workflow, agents that may be fired (a routine, the Kazan and Kaya
 * grants, and the tenant's OWNER as their ACTIVE human owner), tickets created and changed through the
 * real endpoints as the OWNER, and the run rows read back from the database.
 *
 * An agent's session calls its runs with the machine token an admin registered for the agent, on the
 * machine routes under {@link #AGENT_RUNS}; a person controls the runs of a ticket with a JWT on the routes
 * under {@link #ticketRunsPath(String)}.
 *
 * The vendor client is a spy that answers every fire as started with {@link #SESSION_URL}, so no test
 * calls Anthropic; everything else is the real application, the fire after the commit on the routine
 * executor included. The race tests hold a lock in a transaction of their own and wait until the
 * sessions under test are blocked on it, so the order of the race is fixed and not left to timing.
 */
public abstract class AbstractAgentRunIT extends AbstractAgentIT {

    protected static final String SECRET = "sk-ant-routine-secret-0123456789";
    protected static final String SESSION_URL = "https://claude.ai/code/session_fired";
    protected static final String TITLE = "Ticket";
    protected static final String AGENT_RUNS = "/kaya/delivery/agent-runs/";
    protected static final String AGENT_ACTION_REFUSED = "AGT_SEC_002";
    protected static final String MACHINE_TOKEN_REFUSED = "KAY_SEC_003";

    @MockitoSpyBean
    protected AnthropicRoutineClient anthropicRoutineClient;

    @Autowired
    protected AgentRunService agentRunService;

    @Autowired
    protected PlatformTransactionManager transactionManager;

    @Autowired
    @Qualifier(RoutineConstant.EXECUTOR_BEAN_NAME)
    protected Executor routineExecutor;

    protected Tenant tenant;
    protected String boardId;
    protected String sprintId;

    @BeforeEach
    void setUpBoard() throws Exception {
        tenant = newTenant();
        String prefix = "R" + uniqueSuffix().substring(0, 8).toUpperCase();
        boardId = read(mockMvc.perform(in(tenant, post("/kazan/boards"), ownerJwt(tenant),
                        "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        sprintId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/sprints"), ownerJwt(tenant),
                "{\"name\":\"Sprint\"}")).andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
        doReturn(new RoutineFireResult(RoutineFireStatus.FIRED, 200, SESSION_URL))
                .when(anthropicRoutineClient).fire(anyString(), anyString(), anyString());
        publishAgentWorkflows(tenant);
    }

    /**
     * A ROUTINE agent with a routine, owned by the tenant's OWNER, so a person's assignment fires it. It holds
     * Kazan for its tickets and Kaya for the machine routes its session calls.
     */
    protected String fireableAgent() throws Exception {
        String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN",
                "KAYA");
        giveAgentToTenantOwner(tenant, agentId);
        mockMvc.perform(in(tenant, put("/organizations/" + tenant.id() + "/agents/" + agentId + "/routine"),
                        ownerJwt(tenant), "{\"routineId\":\"" + ROUTINE_ID + "\",\"routineSecret\":\"" + SECRET + "\"}"))
                .andExpect(status().isOk());
        return agentId;
    }

    /**
     * Registers a Kaya machine for the user as the tenant's OWNER and returns its token, shown once. For an
     * agent it is the credential its hosted session calls its runs with.
     */
    protected String issueMachineToken(String userId) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kaya/machines"), ownerJwt(tenant),
                        "{\"machineName\":\"cloud-" + uniqueSuffix() + "\",\"userId\":\"" + userId + "\"}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.token");
    }

    /** The route of a person's calls on the ticket's agent work: the read, decisions, Start, sends, run control. */
    protected String ticketRunsPath(String ticketId) {
        return "/kaya/runs/boards/" + boardId + "/tickets/" + ticketId;
    }

    /** The user id of the tenant's MEMBER, a person assignee that never queues a run. */
    protected String personId() {
        return tenant.member().getUser().getId().toString();
    }

    /** A TODO ticket in the sprint, created by the OWNER with the given assignees; returns its id. */
    protected String createTicket(String... assigneeIds) throws Exception {
        return createTicket(null, assigneeIds);
    }

    /** A TODO sub-ticket of the parent, created by the OWNER with the given assignees; returns its id. */
    protected String createSubTicket(String parentTicketId, String... assigneeIds) throws Exception {
        return createTicket(parentTicketId, assigneeIds);
    }

    private String createTicket(String parentTicketId, String... assigneeIds) throws Exception {
        String parent = parentTicketId == null ? "" : ",\"parentTicketId\":\"" + parentTicketId + "\"";
        return read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"), ownerJwt(tenant),
                        "{\"title\":\"" + TITLE + "\",\"type\":\"FEATURE\",\"priority\":\"MEDIUM\",\"status\":\"TODO\","
                                + "\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\",\"assigneeIds\":"
                                + jsonIds(assigneeIds) + parent + "}"))
                .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
    }

    /** Updates the ticket as the OWNER with the given JSON body and returns the answer, whatever it is. */
    protected MvcResult updateTicket(String ticketId, String body) throws Exception {
        return mockMvc.perform(in(tenant, put("/kazan/boards/" + boardId + "/tickets/" + ticketId),
                ownerJwt(tenant), body)).andReturn();
    }

    /** Replaces the ticket's assignees as the OWNER and returns the answer, whatever it is. */
    protected MvcResult assign(String ticketId, String... assigneeIds) throws Exception {
        return updateTicket(ticketId, "{\"assigneeIds\":" + jsonIds(assigneeIds) + "}");
    }

    /** A BUILD run of an agent: its ticket, the APPROVED plan it builds and the run. */
    protected record BuildRun(String ticketId, String planId, String runId) {
    }

    /**
     * A QUEUED BUILD run of the agent on a new ticket, on an APPROVED plan for {@link #APPROVAL_REPOSITORY}
     * written by a PLAN run that succeeded and was served the ticket's text, which the build is served too. The agent is assigned through the real endpoint after the plan
     * was approved, so the assignment queues no PLAN run and sends no fire; the BUILD run is stored unfired,
     * which a start accepts.
     */
    protected BuildRun queuedBuildRun(String agentId) throws Exception {
        String ticketId = createTicket(new String[] {personId()});
        AgentTicketFixture.copyOf(jdbcTemplate, UUID.fromString(ticketId));
        String servedSha256 = AgentRunTicketText.sha256(TITLE, null);
        String planRunId = jdbcTemplate.queryForObject("""
                INSERT INTO kaya.agent_runs (organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     kind, state, finished_at, served_title, served_sha256)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, 'PLAN'::kaya_agent_run_kind_enum,
                        'SUCCEEDED'::kaya_agent_run_state_enum, now(), ?, ?)
                RETURNING id::text
                """, String.class, tenant.id(), ticketId, agentId, ownerUserId(tenant), TITLE, servedSha256);
        String planId = approvedPlan(ticketId, agentId, planRunId, servedSha256).toString();
        assertEquals(200, assign(ticketId, personId(), agentId).getResponse().getStatus());
        String runId = jdbcTemplate.queryForObject("""
                INSERT INTO kaya.agent_runs (organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     plan_id, kind)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?::uuid, 'BUILD'::kaya_agent_run_kind_enum)
                RETURNING id::text
                """, String.class, tenant.id(), ticketId, agentId, ownerUserId(tenant), planId);
        return new BuildRun(ticketId, planId, runId);
    }

    /**
     * Stores the ticket's AGENT plan as Kaya holds it, version 1 submitted by the run, APPROVED by the
     * tenant's OWNER for {@link #APPROVAL_REPOSITORY}; returns the id a build run and its pull request name as
     * their plan.
     */
    protected UUID approvedPlan(String ticketId, String agentId, String planRunId, String ticketSha256) {
        return AgentPlanFixture.insertApproved(jdbcTemplate, UUID.fromString(tenant.id()),
                UUID.fromString(ticketId), UUID.fromString(agentId), UUID.fromString(planRunId), APPROVAL_REPOSITORY,
                ticketSha256, UUID.fromString(ownerUserId(tenant)));
    }

    /**
     * Adds the bearer token and, when a body is given, the JSON content type: a call of the agent's hosted
     * session. The token names its organization, so the call carries no organization header.
     */
    protected <B extends AbstractMockHttpServletRequestBuilder<B>> B asAgent(String token, B builder, String body) {
        B prepared = builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        return body == null ? prepared : prepared.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    /**
     * Sends a person's call with each credential an agent holds and expects both refused before any handler
     * runs: the agent token is refused on Kaya's web API with 403 AGT_SEC_002, and the machine token, which
     * opens only the machine routes, with 401 KAY_SEC_003.
     *
     * @param call builds a fresh request for each send
     */
    protected void assertRefusedToAgentCredentials(String agentToken, String machineToken,
            Supplier<MockHttpServletRequestBuilder> call, String body) throws Exception {
        mockMvc.perform(asAgent(agentToken, call.get(), body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value(AgentConstant.ACTION_KAYA_ACCESS));
        mockMvc.perform(asAgent(machineToken, call.get(), body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value(MACHINE_TOKEN_REFUSED));
    }

    /**
     * Waits until the routine executor runs and holds no fire round, so a lock a race test holds never also
     * blocks a fire claim that its setup sent after a commit.
     */
    protected void awaitFireRoundsDone() {
        ThreadPoolTaskExecutor executor = assertInstanceOf(ThreadPoolTaskExecutor.class, routineExecutor);
        Awaitility.await().atMost(Duration.ofSeconds(15)).until(() -> executor.getActiveCount() == 0
                && executor.getThreadPoolExecutor().getQueue().isEmpty());
    }

    protected static String jsonIds(String... ids) {
        return ids.length == 0 ? "[]" : "[\"" + String.join("\",\"", ids) + "\"]";
    }

    /**
     * Stores Kaya's copy of the ticket with the agent among its assignees, as an assignment through the ticket
     * routes would, for a test that stores the agent's run without assigning the agent, so no routine fires.
     */
    protected void recordAgentTicket(String ticketId, String agentId) {
        jdbcTemplate.update("""
                INSERT INTO kaya.agent_tickets (ticket_id, ticket_key, title, description, stage, organization_id,
                                                board_id)
                SELECT t.id, t.key, t.title, t.description, t.status::text::kaya_agent_ticket_stage_enum,
                       b.organization_id, t.board_id
                FROM kazan.tickets t
                JOIN kazan.boards b ON b.id = t.board_id
                WHERE t.id = ?::uuid
                ON CONFLICT (ticket_id) DO NOTHING
                """, ticketId);
        jdbcTemplate.update("""
                INSERT INTO kaya.agent_ticket_assignees (ticket_id, agent_user_id)
                VALUES (?::uuid, ?::uuid)
                ON CONFLICT (ticket_id, agent_user_id) DO NOTHING
                """, ticketId, agentId);
    }

    /** The id of the ticket's only run of the agent. */
    protected String runIdOf(String ticketId, String agentId) {
        return jdbcTemplate.queryForObject("SELECT id::text FROM kaya.agent_runs "
                + "WHERE ticket_id = ?::uuid AND agent_user_id = ?::uuid", String.class, ticketId, agentId);
    }

    /** The run's state, fire columns, session and end, as stored. */
    protected Map<String, Object> run(String runId) {
        return jdbcTemplate.queryForMap("SELECT state::text AS state, fire_status::text AS fire_status, fired_at, "
                + "fire_count, session_id, session_url, started_at, deadline_at, finished_at, failure_reason, "
                + "served_title, served_description, served_sha256, workflow_id::text AS workflow_id "
                + "FROM kaya.agent_runs WHERE id = ?::uuid",
                runId);
    }

    /**
     * Leaves the tenant without a current pack version, as an organization that never approved a workflow.
     */
    protected void unpublishAgentWorkflows() {
        AgentWorkflowFixture.unpublishAll(jdbcTemplate, UUID.fromString(tenant.id()));
    }

    /**
     * Approves a new version of the tenant's agents pack in which the workflow has the text; the other
     * workflows keep theirs. Returns the stored workflow file, the row a run records when it is served this
     * text.
     */
    protected String publishAgentWorkflow(String name, String content) {
        return AgentWorkflowFixture.publish(jdbcTemplate, UUID.fromString(tenant.id()),
                UUID.fromString(ownerUserId(tenant)), name, content).toString();
    }

    /** The id of the tenant's current file of the workflow, the one a run started now is served. */
    protected String activeWorkflowId(String name) {
        return jdbcTemplate.queryForObject("""
                SELECT w.id::text FROM kaya.workflows w
                JOIN kaya.packs p ON p.current_version_id = w.version_id
                WHERE p.organization_id = ?::uuid AND w.relative_path = ?
                """, String.class, tenant.id(), name + AgentWorkflowConstant.WORKFLOW_FILE_EXTENSION);
    }

    /** The SHA-256 the brief serves for the stored workflow file. */
    protected String workflowSha256(String workflowId) {
        return jdbcTemplate.queryForObject("SELECT b.sha256 FROM kaya.workflows w JOIN kaya.blobs b "
                + "ON b.id = w.content_blob_id WHERE w.id = ?::uuid", String.class, workflowId);
    }

    /** The number of comments the agent wrote on the ticket that contain the text. */
    protected long agentCommentsContaining(String ticketId, String agentId, String text) {
        return count("SELECT count(*) FROM kazan.comments WHERE ticket_id = ?::uuid AND author_id = ?::uuid "
                + "AND strpos(content, ?) > 0", ticketId, agentId, text);
    }

    protected String ticketStatus(String ticketId) {
        return jdbcTemplate.queryForObject("SELECT status::text FROM kazan.tickets WHERE id = ?::uuid",
                String.class, ticketId);
    }

    /** Whether Kaya's copy of the ticket reads as deleted; fails when agent work keeps no copy of the ticket. */
    protected boolean agentTicketDeleted(String ticketId) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT deleted_at IS NOT NULL FROM kaya.agent_tickets WHERE ticket_id = ?::uuid", Boolean.class,
                ticketId));
    }

    /** Waits until the vendor's answer to the run's fire is stored, which the routine executor does. */
    protected void awaitFired(String runId) {
        Awaitility.await().atMost(Duration.ofSeconds(15))
                .untilAsserted(() -> assertEquals("FIRED", run(runId).get("fire_status"),
                        "the fire of run " + runId + " is recorded"));
    }

    /** The backend id of the session that runs the caller's statements, to see who waits on its locks. */
    protected int backendPid() {
        Integer pid = jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class);
        return pid == null ? 0 : pid;
    }

    /** Waits until the given number of sessions of this database wait on a lock, at most 30 seconds. */
    protected void awaitBlockedSessions(int sessions) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (count("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database() "
                + "AND cardinality(pg_blocking_pids(pid)) > 0") < sessions) {
            assertTrue(System.nanoTime() < deadline, "waiting for " + sessions + " blocked sessions");
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
        }
    }

    /** Holds a lock taker's transaction open until the test releases it, at most a minute. */
    protected static void awaitOrFail(CountDownLatch latch) {
        try {
            if (!latch.await(60, TimeUnit.SECONDS)) {
                throw new IllegalStateException("the test never released its transaction");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /**
     * Runs the lock taker in a transaction of the test, on a thread of the pool, and keeps that transaction
     * open, holding what the taker locked, until the test calls {@link Holder#end()}.
     *
     * @param commit whether the transaction commits at its end; otherwise it rolls back
     */
    protected Holder hold(ExecutorService executor, Runnable lockTaker, boolean commit) throws Exception {
        CountDownLatch taken = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<?> transaction = executor.submit(() -> new TransactionTemplate(transactionManager)
                .executeWithoutResult((TransactionStatus status) -> {
                    lockTaker.run();
                    taken.countDown();
                    awaitOrFail(release);
                    if (!commit) {
                        status.setRollbackOnly();
                    }
                }));
        assertTrue(taken.await(30, TimeUnit.SECONDS), "the test's transaction took its lock");
        return new Holder(transaction, release);
    }

    /** A transaction of the test that holds a lock until {@link #end()}. */
    protected record Holder(Future<?> transaction, CountDownLatch release) {

        /** Ends the transaction, which releases its locks, and waits until it has ended. */
        public void end() throws Exception {
            release.countDown();
            transaction.get(30, TimeUnit.SECONDS);
        }
    }

    /** Starts every call on its own thread and returns their futures in call order. */
    protected static <T> List<Future<T>> startAll(ExecutorService executor, List<Callable<T>> calls) {
        List<Future<T>> futures = new ArrayList<>();
        for (Callable<T> call : calls) {
            futures.add(executor.submit(call));
        }
        return futures;
    }

    /** A pool with one thread for the lock holder and one for each call. */
    protected static ExecutorService pool(int calls) {
        return Executors.newFixedThreadPool(calls + 1);
    }
}
