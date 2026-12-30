package com.korur.oba.apps.skills.session.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 4. Internal
import com.korur.oba.apps.skills.session.scheduler.SessionRetentionScheduler;
import com.korur.oba.apps.skills.support.AbstractSessionIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The daily cleanup: a session is deleted once its last event is older than its own organization's
 * retention, whatever the retention of the other organizations, and a session of an agent not before a
 * year after its last event. The scheduler runs over the database shared by all tests, so every session
 * here is dated relative to now and the other tests' sessions (recent, in organizations with the default
 * 180 days) are never old enough to be touched.
 */
class SessionRetentionSchedulerIT extends AbstractSessionIT {

    @Autowired
    private SessionRetentionScheduler scheduler;

    private void setRetention(Tenant tenant, int days) {
        jdbcTemplate.update("INSERT INTO skills.organization_settings (organization_id, retention_days) VALUES (?::uuid, ?) "
                + "ON CONFLICT (organization_id) DO UPDATE SET retention_days = EXCLUDED.retention_days", tenant.id(), days);
    }

    private void setAge(String session, int days) {
        jdbcTemplate.update("UPDATE skills.sessions SET last_event_at = now() - make_interval(days => ?) WHERE session_id = ?",
                days, session);
    }

    /** A machine an ADMIN registered for a new ROUTINE agent of the tenant, which records the agent's runs. */
    private Machine agentMachine(Tenant tenant) throws Exception {
        String agentId = createAgent(tenant, "agent " + uniqueSuffix(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC,
                "SKILLS");
        return registerMachineForUser(tenant, agentId, "cloud");
    }

    private long childRows(String sessionRowId) {
        long rows = 0;
        for (String table : new String[] {"session_events", "session_links", "session_handoff_snapshots"}) {
            rows += count("SELECT count(*) FROM skills." + table + " WHERE session_id = ?::uuid", sessionRowId);
        }
        return rows;
    }

    @Test
    void run_deletesOnlySessionsPastTheOrganizationsRetention() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine laptop = registerMachine(tenant, ada, "laptop");
        setRetention(tenant, 30);
        String remote = remote();
        String expired = ingestSession(laptop, remote, 2);
        String justInside = ingestSession(laptop, remote, 2);
        String fresh = ingestSession(laptop, remote, 2);
        setAge(expired, 31);
        setAge(justInside, 29);
        // The events of a test batch are dated from a fixed day, so the fresh session is dated from now too.
        setAge(fresh, 0);

        scheduler.deleteExpiredSessions();

        assertEquals(0L, sessionCount(expired));
        assertEquals(1L, sessionCount(justInside));
        assertEquals(1L, sessionCount(fresh));
    }

    @Test
    void run_neverDeletesAnotherOrganizationsSession() throws Exception {
        Tenant strict = newTenant();
        Tenant lenient = newTenant();
        Person ada = signIn(strict, "ada");
        Person bob = signIn(lenient, "bob");
        setRetention(strict, 30);
        setRetention(lenient, 400);
        String strictSession = ingestSession(registerMachine(strict, ada, "laptop"), remote(), 2);
        String lenientSession = ingestSession(registerMachine(lenient, bob, "laptop"), remote(), 2);
        setAge(strictSession, 100);
        setAge(lenientSession, 100);

        scheduler.deleteExpiredSessions();

        assertEquals(0L, sessionCount(strictSession));
        assertEquals(1L, sessionCount(lenientSession));
        mockMvc.perform(in(lenient, get("/skills/sessions/" + lenientSession), bob.jwt(), null)).andExpect(status().isOk());
    }

    @Test
    void run_countsFromTheLastEventNotFromTheStart() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine laptop = registerMachine(tenant, ada, "laptop");
        setRetention(tenant, 30);
        String session = ingestSession(laptop, remote(), 2);
        jdbcTemplate.update("UPDATE skills.sessions SET started_at = now() - interval '90 days', last_event_at = now() - interval '1 day' "
                + "WHERE session_id = ?", session);

        scheduler.deleteExpiredSessions();

        assertEquals(1L, sessionCount(session));
    }

    @Test
    void run_removesTheSessionsEventsLinksAndHandoffsWithIt() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine laptop = registerMachine(tenant, ada, "laptop");
        setRetention(tenant, 30);
        String session = ingestSession(laptop, remote(), 4, batch -> {
            section(batch, "summary").put("ticket", "SKILLS-7");
            withHandoffs(batch, handoff("f/planning.md", "# P\n\n**Status:** DONE\n", "2026-10-20T09:10:00Z"));
        });
        String sessionRowId = jdbcTemplate.queryForObject("SELECT id::text FROM skills.sessions WHERE session_id = ?", String.class, session);
        assertEquals(true, childRows(sessionRowId) >= 6);
        setAge(session, 45);

        scheduler.deleteExpiredSessions();

        assertEquals(0L, childRows(sessionRowId));
    }

    @Test
    void run_keepsTheUsersAuditEntriesAndTheUser() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine laptop = registerMachine(tenant, ada, "laptop");
        setRetention(tenant, 30);
        String session = ingestSession(laptop, remote(), 2);
        setAge(session, 45);
        long audits = count("SELECT count(*) FROM skills.user_audit_entries WHERE user_id = ?::uuid", ada.userId());

        scheduler.deleteExpiredSessions();

        assertEquals(0L, sessionCount(session));
        assertEquals(audits, count("SELECT count(*) FROM skills.user_audit_entries WHERE user_id = ?::uuid", ada.userId()));
        assertEquals(1L, count("SELECT count(*) FROM shrine.users WHERE id = ?::uuid", ada.userId()));
        assertEquals(1L, count("SELECT count(*) FROM skills.machines WHERE id = ?::uuid", laptop.machineId()));
    }

    @Test
    void run_withNothingExpired_deletesNothingOfTheOrganization() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine laptop = registerMachine(tenant, ada, "laptop");
        String session = ingestSession(laptop, remote(), 2);

        scheduler.deleteExpiredSessions();

        assertEquals(1L, sessionCount(session));
    }

    @Test
    void run_keepsAnAgentsSessionAYearWhateverTheOrganizationsShorterRetention() throws Exception {
        Tenant tenant = newTenant();
        Machine laptop = registerMachine(tenant, signIn(tenant, "ada"), "laptop");
        Machine cloud = agentMachine(tenant);
        setRetention(tenant, 90);
        String remote = remote();
        String humanSession = ingestSession(laptop, remote, 2);
        String agentSession = ingestSession(cloud, remote, 2);
        String agentJustInside = ingestSession(cloud, remote, 2);
        String oldAgentSession = ingestSession(cloud, remote, 2);
        setAge(humanSession, 200);
        setAge(agentSession, 200);
        setAge(agentJustInside, 364);
        setAge(oldAgentSession, 400);

        scheduler.deleteExpiredSessions();

        assertEquals(0L, sessionCount(humanSession));
        assertEquals(1L, sessionCount(agentSession));
        assertEquals(1L, sessionCount(agentJustInside));
        assertEquals(0L, sessionCount(oldAgentSession));
    }

    @Test
    void run_keepsAnAgentsSessionAsLongAsALongerOrganizationRetention() throws Exception {
        Tenant tenant = newTenant();
        Machine cloud = agentMachine(tenant);
        setRetention(tenant, 500);
        String remote = remote();
        String keptSession = ingestSession(cloud, remote, 2);
        String expiredSession = ingestSession(cloud, remote, 2);
        setAge(keptSession, 400);
        setAge(expiredSession, 501);

        scheduler.deleteExpiredSessions();

        assertEquals(1L, sessionCount(keptSession));
        assertEquals(0L, sessionCount(expiredSession));
    }

    @Test
    void run_keepsTheFloorForTheSessionsOfADeletedAgent() throws Exception {
        Tenant tenant = newTenant();
        Machine cloud = agentMachine(tenant);
        setRetention(tenant, 30);
        String session = ingestSession(cloud, remote(), 2);
        setAge(session, 200);
        jdbcTemplate.update("UPDATE shrine.users SET deleted = true WHERE id = (SELECT user_id FROM skills.sessions "
                + "WHERE session_id = ?)", session);

        scheduler.deleteExpiredSessions();

        assertEquals(1L, sessionCount(session));
    }

    @Test
    void run_judgesASessionByTheRetentionSetAtThatMoment() throws Exception {
        Tenant tenant = newTenant();
        Person ada = signIn(tenant, "ada");
        Machine laptop = registerMachine(tenant, ada, "laptop");
        String session = ingestSession(laptop, remote(), 2);
        setAge(session, 60);

        scheduler.deleteExpiredSessions();
        assertEquals(1L, sessionCount(session));

        setRetention(tenant, 30);
        scheduler.deleteExpiredSessions();
        assertEquals(0L, sessionCount(session));
    }
}
