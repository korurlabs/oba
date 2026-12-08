package com.korur.oba.apps.kazan.backup.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

/**
 * Purpose:
 * A backup source whose run is live compliance evidence cannot be deleted: the delete
 * answers 409 KAZ_STA_027 and keeps the source, its runs and the evidence. Once the
 * evidence is deleted, the same delete soft deletes the source and its runs, and the
 * hidden evidence row keeps pointing at the hidden run. An evidence write that waits on
 * the source row while a delete commits reads the run again after the lock and is
 * refused, so live evidence never points at a hidden run.
 *
 * Bigger picture:
 * A backup run cited as evidence proves a backup control to an auditor, so the proof
 * must stay readable for as long as the evidence is live, also under concurrent writes.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class BackupSourceEvidenceIT extends AbstractBackupSourceIT {

    // The evidence collection of the compliance API.
    private static final String EVIDENCE_PATH = "/kazan/compliance/evidence";

    // Runs the parallel source delete in a transaction of its own, outside the request under test.
    @Autowired
    private PlatformTransactionManager transactionManager;

    /**
     * Purpose:
     * Waits until a session of this database waits on a lock the given backend holds.
     *
     * Bigger picture:
     * The evidence request runs on another thread; only PostgreSQL can tell that it reached
     * the source row lock, so the test releases the delete at the right moment and not by a
     * fixed sleep.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param holderPid the backend process ID of the transaction that holds the lock
     */
    private void awaitBlockedBy(int holderPid) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (count("SELECT count(*) FROM pg_stat_activity WHERE ? = ANY (pg_blocking_pids(pid))", holderPid) == 0) {
            assertTrue(System.nanoTime() < deadline, "waiting for a session blocked by backend " + holderPid);
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
        }
    }

    /**
     * Purpose:
     * Holds the parallel transaction open until the test releases it, at most a minute.
     *
     * Bigger picture:
     * A test that fails before the release must not leave a transaction holding the source
     * row, which would block every later test on the shared database.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param latch the latch the test counts down to release the transaction
     */
    private static void awaitOrFail(CountDownLatch latch) {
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
     * Purpose:
     * Proves that an evidence write waiting on the source row while a delete commits is
     * refused with 422 KAZ_VAL_074 and stores nothing.
     *
     * Bigger picture:
     * The delete and the evidence write serialize on the source row, and the evidence path
     * reads the run again after the lock, so live evidence never cites a run that a delete
     * hid.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request or a parallel task fails
     */
    @Test
    void createEvidence_waitsOnTheSourceRowWhileADeleteCommits_answers422AndStoresNoEvidence() throws Exception {
        // 1. Store a source with one run
        Tenant tenant = newTenant();
        UUID organizationId = tenant.organization().getId();
        UUID sourceId = insertSource(organizationId, insertConnection(organizationId), "Production DB");
        UUID runId = insertRun(organizationId, sourceId, "run-1", Instant.parse("2026-12-01T02:00:00Z"));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        MvcResult result;
        try {
            CountDownLatch locked = new CountDownLatch(1);
            CountDownLatch commit = new CountDownLatch(1);
            AtomicInteger holderPid = new AtomicInteger();

            // 2. Hold the source row as a delete that passed its evidence check, then hide source and runs
            Future<?> deleter = pool.submit(() -> new TransactionTemplate(transactionManager)
                    .executeWithoutResult((TransactionStatus transaction) -> {
                        holderPid.set(jdbcTemplate.queryForObject("SELECT pg_backend_pid()", Integer.class));
                        jdbcTemplate.queryForObject("SELECT id FROM kazan.backup_sources WHERE id = ? FOR UPDATE",
                                UUID.class, sourceId);
                        locked.countDown();
                        awaitOrFail(commit);
                        jdbcTemplate.update("UPDATE kazan.backup_sources SET deleted = TRUE WHERE id = ?", sourceId);
                        jdbcTemplate.update("UPDATE kazan.backup_runs SET deleted = TRUE WHERE source_id = ?",
                                sourceId);
                    }));
            assertTrue(locked.await(30, TimeUnit.SECONDS), "the parallel delete holds the source row");

            // 3. Send the evidence write and release the delete once the write waits on the row
            Future<MvcResult> creation = pool.submit(() -> mockMvc.perform(in(tenant, post(EVIDENCE_PATH),
                    jwtOf(tenant.admin().getUser()), "{\"title\":\"Nightly backup\",\"type\":\"BACKUP_RUN\","
                            + "\"backupRunId\":\"" + runId + "\",\"collectedAt\":\"2026-12-01\"}")).andReturn());
            awaitBlockedBy(holderPid.get());
            commit.countDown();
            deleter.get(60, TimeUnit.SECONDS);
            result = creation.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        // 4. Expect the refusal and no stored evidence
        assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(422);
        assertThat(read(result, "$.error.code")).isEqualTo("KAZ_VAL_074");
        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence WHERE backup_run_id = ?", runId))
                .isZero();
    }

    /**
     * Purpose:
     * Proves that a source whose run is live evidence answers 409 KAZ_STA_027, and that
     * once the evidence is deleted the source and its runs are soft deleted while the
     * hidden evidence row keeps its run reference.
     *
     * Bigger picture:
     * Deleted evidence stays readable for the audit trail, so its run row must stay too;
     * a new evidence item on the hidden run is refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if a request fails
     */
    @Test
    void deleteSource_runIsLiveEvidence_answers409_andOnceTheEvidenceIsDeletedHidesSourceAndRuns()
            throws Exception {
        Tenant tenant = newTenant();
        UUID organizationId = tenant.organization().getId();
        UUID sourceId = insertSource(organizationId, insertConnection(organizationId), "Production DB");
        UUID runId = insertRun(organizationId, sourceId, "run-1", Instant.parse("2026-12-01T02:00:00Z"));
        MvcResult created = mockMvc.perform(in(tenant, post(EVIDENCE_PATH), jwtOf(tenant.admin().getUser()),
                        "{\"title\":\"Nightly backup\",\"type\":\"BACKUP_RUN\",\"backupRunId\":\"" + runId
                                + "\",\"collectedAt\":\"2026-12-01\"}"))
                .andExpect(status().isCreated()).andReturn();
        String evidenceId = read(created, "$.data.id");

        mockMvc.perform(in(tenant, delete(SOURCES_PATH + "/" + sourceId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_027"))
                .andExpect(jsonPath("$.error.errorValues.sourceId").value(sourceId.toString()));
        assertThat(count("SELECT count(*) FROM kazan.backup_runs WHERE id = ? AND NOT deleted", runId)).isEqualTo(1);

        mockMvc.perform(in(tenant, delete(EVIDENCE_PATH + "/" + evidenceId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, delete(SOURCES_PATH + "/" + sourceId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ? AND deleted", sourceId)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM kazan.backup_runs WHERE id = ? AND deleted", runId)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence WHERE id = ?::uuid AND deleted "
                + "AND backup_run_id = ?", evidenceId, runId)).isEqualTo(1);
        mockMvc.perform(in(tenant, post(EVIDENCE_PATH), jwtOf(tenant.admin().getUser()),
                        "{\"title\":\"Nightly backup\",\"type\":\"BACKUP_RUN\",\"backupRunId\":\"" + runId
                                + "\",\"collectedAt\":\"2026-12-01\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_074"));
    }

    /**
     * Purpose:
     * Proves that evidence on a run of another source does not block the delete.
     *
     * Bigger picture:
     * The evidence check is scoped to the runs of the source being deleted, so one cited
     * server does not freeze every other source of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if a request fails
     */
    @Test
    void deleteSource_evidenceOfAnotherSource_doesNotBlockTheDelete() throws Exception {
        Tenant tenant = newTenant();
        UUID organizationId = tenant.organization().getId();
        UUID connectionId = insertConnection(organizationId);
        UUID kept = insertSource(organizationId, connectionId, "Kept DB");
        UUID doomed = insertSource(organizationId, connectionId, "Old DB");
        UUID runId = insertRun(organizationId, kept, "run-1", Instant.parse("2026-12-01T02:00:00Z"));
        mockMvc.perform(in(tenant, post(EVIDENCE_PATH), jwtOf(tenant.admin().getUser()),
                "{\"title\":\"Nightly backup\",\"type\":\"BACKUP_RUN\",\"backupRunId\":\"" + runId
                        + "\",\"collectedAt\":\"2026-12-01\"}")).andExpect(status().isCreated());

        mockMvc.perform(in(tenant, delete(SOURCES_PATH + "/" + doomed), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());
    }

    /**
     * Purpose:
     * Proves that a run still in progress or failed cannot be cited as evidence, and that a completed run can.
     *
     * Bigger picture:
     * Evidence must show a backup that finished, so the status stored at write time decides; the refusal is a 409
     * KAZ_STA_036 that names the run and its status, and stores nothing.
     *
     * @docType STANDARD
     * @since 2026-12-08
     * @throws Exception if a request fails
     */
    @Test
    void createEvidence_runNotCompleted_answers409AndStoresNothing_completedRunIsAccepted() throws Exception {
        Tenant tenant = newTenant();
        UUID organizationId = tenant.organization().getId();
        UUID sourceId = insertSource(organizationId, insertConnection(organizationId), "Production DB");
        Instant started = Instant.parse("2026-12-01T02:00:00Z");
        UUID failedRun = insertRun(organizationId, sourceId, "failed-run", "SCHEDULED", "FAILED", started);
        UUID runningRun = insertRun(organizationId, sourceId, "running-run", "MANUAL", "IN_PROGRESS", started);
        UUID completedRun = insertRun(organizationId, sourceId, "completed-run", started.plusSeconds(60));

        mockMvc.perform(in(tenant, post(EVIDENCE_PATH), jwtOf(tenant.admin().getUser()),
                        "{\"title\":\"Nightly backup\",\"type\":\"BACKUP_RUN\",\"backupRunId\":\"" + failedRun
                                + "\",\"collectedAt\":\"2026-12-01\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_036"))
                .andExpect(jsonPath("$.error.errorValues.status").value("FAILED"));
        mockMvc.perform(in(tenant, post(EVIDENCE_PATH), jwtOf(tenant.admin().getUser()),
                        "{\"title\":\"Nightly backup\",\"type\":\"BACKUP_RUN\",\"backupRunId\":\"" + runningRun
                                + "\",\"collectedAt\":\"2026-12-01\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_036"))
                .andExpect(jsonPath("$.error.errorValues.status").value("IN_PROGRESS"));
        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence WHERE backup_run_id IN (?, ?)",
                failedRun, runningRun)).isZero();

        mockMvc.perform(in(tenant, post(EVIDENCE_PATH), jwtOf(tenant.admin().getUser()),
                        "{\"title\":\"Nightly backup\",\"type\":\"BACKUP_RUN\",\"backupRunId\":\"" + completedRun
                                + "\",\"collectedAt\":\"2026-12-01\"}"))
                .andExpect(status().isCreated());
    }
}
