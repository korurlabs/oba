package com.korur.oba.apps.kaya.agentwork.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 2. Third-party
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunFireClaim;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.support.AbstractAgentRunIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The claim of an agent's next fire, on the real database. The claim counts the agent's busy runs and its
 * fires of the last hour, and marks the next run as fired, under a per-agent advisory lock held to the end
 * of its transaction. Two claims at once therefore count one after the other: with one slot or one fire
 * left, exactly one of them claims a run, where two claims that counted at the same moment would both
 * claim one and pass the limit.
 *
 * Each race holds the agent's lock in a transaction of the test until both claims wait on it. The runs are
 * stored directly, so no fire runs on the routine executor meanwhile, and the claims are called on the
 * service, which never calls the vendor.
 */
class AgentRunFireClaimIT extends AbstractAgentRunIT {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private String agentId;
    private UUID organizationId;
    private UUID agentUserId;

    @BeforeEach
    void setUpAgent() throws Exception {
        agentId = fireableAgent();
        organizationId = tenant.organization().getId();
        agentUserId = UUID.fromString(agentId);
    }

    /**
     * With one run of the agent running and two queued, so one of its two busy slots is left, two claims at once claim
     * one run, and the agent ends with exactly two busy runs.
     */
    @Test
    void claimNextFire_twoClaimsAtOnceWithOneSessionSlotLeft_claimsOneRun() throws Exception {
        insertRun(createTicket(personId()), "RUNNING");
        insertRun(createTicket(personId()), "QUEUED");
        insertRun(createTicket(personId()), "QUEUED");

        List<Optional<AgentRunFireClaim>> claims = claimTwiceAtOnce();

        assertEquals(1, claims.stream().filter(Optional::isPresent).count(), "one claim takes the last slot");
        assertEquals(2L, count("SELECT count(*) FROM kaya.agent_runs WHERE agent_user_id = ?::uuid "
                + "AND (state = 'RUNNING' OR (state = 'QUEUED' AND fired_at IS NOT NULL))", agentId),
                "the agent holds two busy runs, its limit");
    }

    /**
     * With 19 fires of the agent in the last hour, one under its budget of 20, and two runs queued, two claims at once
     * claim one run, and the agent ends with 20 fires in the hour.
     */
    @Test
    void claimNextFire_twoClaimsAtOnceWithOneFireLeftInTheHour_claimsOneRun() throws Exception {
        for (int fire = 0; fire < 19; fire++) {
            jdbcTemplate.update("""
                    INSERT INTO kaya.agent_runs (kind, state, fired_at, fire_count, fire_status, finished_at,
                                                         organization_id, agent_user_id, agent_owner_user_id)
                    VALUES ('PLAN'::kaya_agent_run_kind_enum, 'SUCCEEDED'::kaya_agent_run_state_enum,
                            now() - interval '10 minutes', 1, 'FIRED'::shrine_agent_routine_fire_status_enum, now(),
                            ?::uuid, ?::uuid, ?::uuid)
                    """, tenant.id(), agentId, ownerUserId(tenant));
        }
        insertRun(createTicket(personId()), "QUEUED");
        insertRun(createTicket(personId()), "QUEUED");

        List<Optional<AgentRunFireClaim>> claims = claimTwiceAtOnce();

        assertEquals(1, claims.stream().filter(Optional::isPresent).count(), "one claim takes the last fire");
        assertEquals(20L, count("SELECT count(*) FROM kaya.agent_runs WHERE agent_user_id = ?::uuid "
                + "AND fired_at > now() - interval '1 hour'", agentId), "the agent used its fires of the hour");
    }

    /**
     * The fire text is JSON with exactly the format version, the run, its kind and the ticket key. The
     * session parses it by name; the order of the properties is not part of the format.
     */
    @Test
    void claimNextFire_queuedPlanRun_returnsTheFireTextAsJsonNamingTheRunAndTicket() throws Exception {
        String ticketId = createTicket(personId());
        String runId = insertRun(ticketId, "QUEUED");
        String key = jdbcTemplate.queryForObject("SELECT key FROM kazan.tickets WHERE id = ?::uuid", String.class,
                ticketId);

        AgentRunFireClaim claim = agentRunService.claimNextFire(organizationId, agentUserId).orElseThrow();

        assertEquals(runId, claim.runId().toString());
        JsonNode text = JSON.readTree(claim.fireText());
        assertEquals(Set.of("v", "runId", "kind", "ticket"), Set.copyOf(text.propertyNames()));
        assertEquals(AgentRunConstant.FIRE_TEXT_VERSION, text.get("v").intValue());
        assertTrue(text.get("v").isInt());
        assertEquals(runId, text.get("runId").stringValue());
        assertEquals("PLAN", text.get("kind").stringValue());
        assertEquals(key, text.get("ticket").stringValue());
    }

    // A fire would start a session with no workflow to follow, so the run fails before it is fired.
    /**
     * With the organization's repositories left without a release, the claim of a queued PLAN run fires nothing: the
     * run is stored FAILED with reason WORKFLOW_NOT_PUBLISHED and no fire time, and the agent comments on the ticket
     * that the release does not deliver the plan workflow.
     */
    @Test
    void claimNextFire_workflowNotPublished_failsTheRunUnfiredAndCommentsOnItsTicket() throws Exception {
        String ticketId = createTicket(personId());
        String runId = insertRun(ticketId, "QUEUED");
        unpublishAgentWorkflows();

        Optional<AgentRunFireClaim> claim = agentRunService.claimNextFire(organizationId, agentUserId);

        assertTrue(claim.isEmpty(), "nothing is fired: " + claim);
        Map<String, Object> stored = run(runId);
        assertEquals("FAILED", stored.get("state"));
        assertEquals("WORKFLOW_NOT_PUBLISHED", stored.get("failure_reason"));
        assertNull(stored.get("fired_at"));
        assertEquals(1L, agentCommentsContaining(ticketId, agentId,
                "the current release of its repository in the Agents app does not deliver .agents/workflows/agent-run-plan.md"));
    }

    @Test
    @DisplayName("A queued duty run is passed over for the newer run of a ticket, and stays QUEUED and unfired")
    void queuedDutyRun_isPassedOverForTheNewerTicketRun() throws Exception {
        // Arrange
        // A duty run of the agent was queued first, and a run on a ticket after it.
        String dutyRunId = insertDutyRun(agentId, AgentRunState.QUEUED);
        String ticketRunId = insertRun(createTicket(personId()), "QUEUED");

        // Act
        // The agent's next run is claimed.
        AgentRunFireClaim claim = agentRunService.claimNextFire(organizationId, agentUserId).orElseThrow();
        // The agent has a second slot, so one more run is asked for while only the duty run is left.
        Optional<AgentRunFireClaim> claimWithOnlyTheDutyRunLeft =
                agentRunService.claimNextFire(organizationId, agentUserId);

        // Assert
        // The ticket run gets the turn, and nothing is fired after it.
        assertEquals(ticketRunId, claim.runId().toString());
        assertTrue(claimWithOnlyTheDutyRunLeft.isEmpty(), "the duty run is not fired");
        // The duty run still waits and was never fired.
        Map<String, Object> dutyRun = run(dutyRunId);
        assertEquals("QUEUED", dutyRun.get("state"));
        assertNull(dutyRun.get("fired_at"));
        assertEquals(0, dutyRun.get("fire_count"));
    }

    /**
     * Holds the agent's fire lock in a transaction of the test, starts two claims, waits until both wait on
     * the lock, and releases it; returns what each claim answered.
     */
    private List<Optional<AgentRunFireClaim>> claimTwiceAtOnce() throws Exception {
        ExecutorService executor = pool(2);
        List<Optional<AgentRunFireClaim>> claims = new ArrayList<>();
        try {
            Holder fireLock = hold(executor, () -> jdbcTemplate.queryForList(
                    "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                    AgentRunConstant.FIRE_LOCK_KEY_PREFIX + agentId), true);
            List<Future<Optional<AgentRunFireClaim>>> pending = startAll(executor,
                    List.<Callable<Optional<AgentRunFireClaim>>>of(
                            () -> agentRunService.claimNextFire(organizationId, agentUserId),
                            () -> agentRunService.claimNextFire(organizationId, agentUserId)));
            awaitBlockedSessions(2);
            fireLock.end();
            for (Future<Optional<AgentRunFireClaim>> claim : pending) {
                claims.add(claim.get(60, TimeUnit.SECONDS));
            }
        } finally {
            executor.shutdownNow();
        }
        return claims;
    }

    /**
     * Stores a PLAN run of the agent on the ticket, with the agent assigned to the ticket, without an event, so
     * nothing fires it; returns its id.
     */
    private String insertRun(String ticketId, String state) {
        assignAgentWithoutEvent(ticketId, agentId);
        return jdbcTemplate.queryForObject("""
                INSERT INTO kaya.agent_runs (kind, state, organization_id, ticket_id, agent_user_id,
                                                     agent_owner_user_id)
                VALUES ('PLAN'::kaya_agent_run_kind_enum, ?::kaya_agent_run_state_enum,
                        ?::uuid, ?::uuid, ?::uuid, ?::uuid)
                RETURNING id::text
                """, String.class, state, tenant.id(), ticketId, agentId, ownerUserId(tenant));
    }
}
