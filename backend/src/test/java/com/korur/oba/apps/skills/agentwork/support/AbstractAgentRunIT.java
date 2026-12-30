package com.korur.oba.apps.skills.agentwork.support;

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
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunTicketText;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.support.DutyFixture;
import com.korur.oba.apps.kazan.ticket.support.TicketFullPutBody;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Base of the agent run integration tests: per test an organization with a board and a sprint, a
 * release of every loop workflow, agents that may be fired (a routine, the Kazan and Skills
 * grants, and the tenant's OWNER as their ACTIVE human owner), tickets created and changed through the
 * real endpoints as the OWNER, and the run rows read back from the database.
 *
 * An agent's session calls its runs with the machine token an admin registered for the agent, on the
 * machine routes under {@link #AGENT_RUNS}; a person controls the runs of a ticket with a JWT on the routes
 * under {@link #ticketRunsPath(String)}.
 *
 * The vendor client is a spy that answers every fire as started with {@link #SESSION_URL} and no session id,
 * as a fire before Skills stored one, so a test may start the run from any session and no test calls Anthropic;
 * everything else is the real application, the fire after the commit on the routine
 * executor included. The race tests hold a lock in a transaction of their own and wait until sessions
 * are blocked on it, so that the sessions under test meet at the lock. Background work of the application can
 * wait there too, so a race test asserts one order only where no such work can change it.
 */
public abstract class AbstractAgentRunIT extends AbstractAgentIT {

    protected static final String SECRET = "sk-ant-routine-secret-0123456789";
    protected static final String SESSION_URL = "https://claude.ai/code/session_fired";
    protected static final String TITLE = "Ticket";
    protected static final String AGENT_RUNS = "/skills/delivery/agent-runs/";
    protected static final String AGENT_ACTION_REFUSED = "AGT_SEC_002";
    protected static final String MACHINE_TOKEN_REFUSED = "SKL_SEC_003";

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
        doReturn(new RoutineFireResult(RoutineFireStatus.FIRED, 200, null, SESSION_URL))
                .when(anthropicRoutineClient).fire(anyString(), anyString(), anyString());
        publishAgentWorkflows(tenant);
    }

    /**
     * A ROUTINE agent with a routine, owned by the tenant's OWNER, so a person's assignment fires it. It holds
     * Kazan for its tickets and Skills for the machine routes its session calls.
     */
    protected String fireableAgent() throws Exception {
        String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN",
                "SKILLS");
        giveAgentToTenantOwner(tenant, agentId);
        mockMvc.perform(in(tenant, put("/organizations/" + tenant.id() + "/agents/" + agentId + "/routine"),
                        ownerJwt(tenant), "{\"routineId\":\"" + ROUTINE_ID + "\",\"routineSecret\":\"" + SECRET + "\"}"))
                .andExpect(status().isOk());
        return agentId;
    }

    /**
     * Registers a Skills machine for the user as the tenant's OWNER and returns its token, shown once. For an
     * agent it is the credential its hosted session calls its runs with.
     */
    protected String issueMachineToken(String userId) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/skills/machines"), ownerJwt(tenant),
                        "{\"machineName\":\"cloud-" + uniqueSuffix() + "\",\"userId\":\"" + userId + "\"}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.token");
    }

    /** The route of a person's calls on the ticket's agent work: the read, decisions, Start, sends, run control. */
    protected String ticketRunsPath(String ticketId) {
        return "/skills/runs/boards/" + boardId + "/tickets/" + ticketId;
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

    /**
     * Updates the ticket as the OWNER the way a client does: it reads the ticket, sends every field back and
     * replaces only the fields of the given JSON object, then returns the answer, whatever it is.
     */
    protected MvcResult updateTicket(String ticketId, String changes) throws Exception {
        String path = "/kazan/boards/" + boardId + "/tickets/" + ticketId;
        MvcResult stored = mockMvc.perform(in(tenant, get(path), ownerJwt(tenant), null))
                .andExpect(status().isOk()).andReturn();
        String body = TicketFullPutBody.of(stored.getResponse().getContentAsString(), changes);
        return mockMvc.perform(in(tenant, put(path), ownerJwt(tenant), body)).andReturn();
    }

    /** Moves the ticket to the status as the OWNER through the status endpoint and returns the answer. */
    protected MvcResult updateTicketStatus(String ticketId, String ticketStatus) throws Exception {
        return mockMvc.perform(in(tenant, put("/kazan/boards/" + boardId + "/tickets/" + ticketId + "/status"),
                ownerJwt(tenant), "{\"status\":\"" + ticketStatus + "\"}")).andReturn();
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
        String servedSha256 = AgentRunTicketText.sha256(TITLE, null);
        String planRunId = jdbcTemplate.queryForObject("""
                INSERT INTO skills.agent_runs (organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     kind, state, finished_at, served_title, served_sha256)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, 'PLAN'::skills_agent_run_kind_enum,
                        'SUCCEEDED'::skills_agent_run_state_enum, now(), ?, ?)
                RETURNING id::text
                """, String.class, tenant.id(), ticketId, agentId, ownerUserId(tenant), TITLE, servedSha256);
        String planId = approvedPlan(ticketId, agentId, planRunId, servedSha256).toString();
        assertEquals(200, assign(ticketId, personId(), agentId).getResponse().getStatus());
        String runId = jdbcTemplate.queryForObject("""
                INSERT INTO skills.agent_runs (organization_id, ticket_id, agent_user_id, agent_owner_user_id,
                                                     plan_id, kind)
                VALUES (?::uuid, ?::uuid, ?::uuid, ?::uuid, ?::uuid, 'BUILD'::skills_agent_run_kind_enum)
                RETURNING id::text
                """, String.class, tenant.id(), ticketId, agentId, ownerUserId(tenant), planId);
        return new BuildRun(ticketId, planId, runId);
    }

    /**
     * Stores the ticket's AGENT plan as Skills holds it, version 1 submitted by the run, APPROVED by the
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
     * runs: the agent token is refused on Skills' web API with 403 AGT_SEC_002, and the machine token, which
     * opens only the machine routes, with 401 SKL_SEC_003.
     *
     * @param call builds a fresh request for each send
     */
    protected void assertRefusedToAgentCredentials(String agentToken, String machineToken,
            Supplier<MockHttpServletRequestBuilder> call, String body) throws Exception {
        mockMvc.perform(asAgent(agentToken, call.get(), body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value(AgentConstant.ACTION_SKILLS_ACCESS));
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
     * Puts the agent among the ticket's assignees straight into the ticket app's table, without the assignment event
     * the ticket routes publish, for a test that stores the agent's run itself, so no routine fires.
     */
    protected void assignAgentWithoutEvent(String ticketId, String agentId) {
        jdbcTemplate.update("INSERT INTO kazan.ticket_assignees (id, ticket_id, user_id) VALUES (?, ?::uuid, ?::uuid)",
                UUID.randomUUID(), ticketId, agentId);
    }

    /**
     * Stores a run of a new duty of the agent in the given state, without an event, so nothing fires it; returns its
     * id. The tenant's OWNER is the agent's owner and the duty's approver.
     */
    protected String insertDutyRun(String agentId, AgentRunState state) {
        UUID organizationId = UUID.fromString(tenant.id());
        UUID agentUserId = UUID.fromString(agentId);
        UUID ownerId = UUID.fromString(ownerUserId(tenant));
        UUID dutyId = DutyFixture.insertDuty(jdbcTemplate, organizationId, agentUserId, ownerId);
        return insertDutyRun(dutyId, agentId, state);
    }

    // Stores a run of the given duty for the agent in the given state, without an event; returns its id.
    protected String insertDutyRun(UUID dutyId, String agentId, AgentRunState state) {
        return DutyFixture.insertRun(jdbcTemplate, UUID.fromString(tenant.id()), dutyId, UUID.fromString(agentId),
                UUID.fromString(ownerUserId(tenant)), state).toString();
    }

    // Stores an ACTIVE duty of the agent in a repository of its own whose release delivers the duty's workflow;
    // returns the duty's id.
    protected UUID insertActiveDuty(String agentId) {
        UUID organizationId = UUID.fromString(tenant.id());
        UUID ownerId = UUID.fromString(ownerUserId(tenant));
        UUID repositoryId = DutyFixture.insertRepository(jdbcTemplate, organizationId);
        AgentWorkflowFixture.publishIn(jdbcTemplate, organizationId, ownerId, repositoryId,
                List.of(DutyFixture.WORKFLOW_NAME));
        return DutyFixture.insertDuty(jdbcTemplate, organizationId, UUID.fromString(agentId), ownerId,
                DutyStatus.ACTIVE, repositoryId);
    }

    // A run of the given duty for the agent that has been running for an hour.
    protected UUID aRunningDutyRun(UUID runOrganizationId, UUID runDutyId, UUID agentUserId) {
        UUID runId = DutyFixture.insertRun(jdbcTemplate, runOrganizationId, runDutyId, agentUserId,
                UUID.fromString(ownerUserId(tenant)), AgentRunState.RUNNING);
        jdbcTemplate.update("UPDATE skills.agent_runs SET started_at = now() - interval '1 hour' WHERE id = ?", runId);
        return runId;
    }

    // An active duty of the other organization that names the agent of this one and may start one ticket a week, so
    // only its organization can refuse it.
    protected UUID aDutyOfAnotherOrganization(Tenant otherTenant, UUID agentUserId) {
        UUID otherOrganizationId = otherTenant.organization().getId();
        UUID foreignDutyId = DutyFixture.insertDuty(jdbcTemplate, otherOrganizationId, agentUserId,
                otherTenant.owner().getUser().getId(), DutyStatus.ACTIVE,
                DutyFixture.insertRepository(jdbcTemplate, otherOrganizationId));
        DutyFixture.updateMaxTicketStartsPerWeek(jdbcTemplate, foreignDutyId, 1);
        return foreignDutyId;
    }

    // Makes the agent a MEMBER of the board, the lowest role that gets work there.
    protected void addAgentToBoard(UUID joinedBoardId, UUID agentUserId) {
        jdbcTemplate.update("INSERT INTO kazan.board_members (id, role, board_id, user_id) "
                + "VALUES (?, 'MEMBER'::kazan_board_member_role_enum, ?, ?)", UUID.randomUUID(), joinedBoardId,
                agentUserId);
    }

    // A ticket in TODO that the user made just now, with nobody on it.
    protected UUID aTicketOf(UUID creatorUserId, UUID ticketBoardId) {
        UUID ticketId = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.tickets (id, title, key, type, status, mission_rank, board_id, created_by_id)
                VALUES (?, 'Sample ticket', ?, 'FEATURE'::kazan_ticket_type_enum, 'TODO'::kazan_ticket_status_enum,
                        'M'::kazan_mission_rank_enum, ?, ?)
                """, ticketId, "KEY-" + ticketId, ticketBoardId, creatorUserId);
        return ticketId;
    }

    // The users on the ticket now; a removed assignee is left out.
    protected List<UUID> assignees(UUID ticketId) {
        return jdbcTemplate.queryForList(
                "SELECT user_id FROM kazan.ticket_assignees WHERE ticket_id = ? AND deleted = FALSE", UUID.class,
                ticketId);
    }

    // Every run of the ticket, in any state.
    protected List<UUID> runs(UUID ticketId) {
        return jdbcTemplate.queryForList("SELECT id FROM skills.agent_runs WHERE ticket_id = ?", UUID.class, ticketId);
    }

    // The text of every comment on the ticket.
    protected List<String> comments(UUID ticketId) {
        return jdbcTemplate.queryForList("SELECT content FROM kazan.comments WHERE ticket_id = ?", String.class,
                ticketId);
    }

    // A refused or undone start leaves the ticket without an assignee, a run and a comment.
    protected void assertNothingStarted(UUID ticketId) {
        assertEquals(List.of(), assignees(ticketId), "nobody is on the ticket");
        assertEquals(List.of(), runs(ticketId), "the ticket has no run");
        assertEquals(List.of(), comments(ticketId), "the ticket has no comment");
    }

    /** The id of the ticket's only run of the agent. */
    protected String runIdOf(String ticketId, String agentId) {
        return jdbcTemplate.queryForObject("SELECT id::text FROM skills.agent_runs "
                + "WHERE ticket_id = ?::uuid AND agent_user_id = ?::uuid", String.class, ticketId, agentId);
    }

    /** The run's state, fire columns, session and end, as stored. */
    protected Map<String, Object> run(String runId) {
        return jdbcTemplate.queryForMap("SELECT state::text AS state, fire_status::text AS fire_status, fired_at, "
                + "fire_count, session_id, session_url, started_at, deadline_at, finished_at, failure_reason, "
                + "served_title, served_description, served_sha256 "
                + "FROM skills.agent_runs WHERE id = ?::uuid",
                runId);
    }

    /**
     * Leaves the tenant's repositories without a release, as an organization that never approved a workflow.
     */
    protected void unpublishAgentWorkflows() {
        AgentWorkflowFixture.unpublishAll(jdbcTemplate, UUID.fromString(tenant.id()));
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

    /**
     * Purpose:
     * Waits until a session of this database waits for the given session, at most 30 seconds.
     *
     * Bigger picture:
     * {@link #awaitBlockedSessions} counts every blocked session, so background work that waits on another
     * lock can end its wait too early. This wait only ends for a session that the given one blocks.
     * PostgreSQL also names a session that is ahead in the queue as a blocker, so the backend id returned
     * here can be passed in again to wait for the next session behind it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param blockerPid the backend id of the session the other one waits for
     * @return the backend id of a waiting session; any one of them when several wait
     */
    protected int awaitSessionBlockedBy(int blockerPid) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        // At first nobody waits, and later several sessions can wait at once, so the answer is read as a list.
        List<Integer> waitingPids = findSessionsBlockedBy(blockerPid);
        // Ask again until a session waits, and name the blocker when none ever does.
        while (waitingPids.isEmpty()) {
            assertTrue(System.nanoTime() < deadline, "waiting for a session blocked by backend " + blockerPid);
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
            waitingPids = findSessionsBlockedBy(blockerPid);
        }
        return waitingPids.getFirst();
    }

    private List<Integer> findSessionsBlockedBy(int blockerPid) {
        return jdbcTemplate.queryForList("SELECT pid FROM pg_stat_activity WHERE datname = current_database() "
                + "AND ? = ANY (pg_blocking_pids(pid))", Integer.class, blockerPid);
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
