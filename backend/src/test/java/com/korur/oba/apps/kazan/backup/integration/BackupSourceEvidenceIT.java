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
 * A backup source whose run is live compliance evidence cannot be deleted: the delete
 * answers 409 KAZ_STA_027 and keeps the source, its runs and the evidence. Once the
 * evidence is deleted, the same delete soft deletes the source and its runs, and the
 * hidden evidence row keeps pointing at the hidden run. An evidence write that waits on
 * the source row while a delete commits reads the run again after the lock and is
 * refused, so live evidence never points at a hidden run.
 */
class BackupSourceEvidenceIT extends AbstractBackupSourceIT {

    private static final String EVIDENCE_PATH = "/kazan/compliance/evidence";

    @Autowired
    private PlatformTransactionManager transactionManager;

    /** Waits until a session of this database waits on a lock the given backend holds. */
    private void awaitBlockedBy(int holderPid) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (count("SELECT count(*) FROM pg_stat_activity WHERE ? = ANY (pg_blocking_pids(pid))", holderPid) == 0) {
            assertTrue(System.nanoTime() < deadline, "waiting for a session blocked by backend " + holderPid);
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(20));
        }
    }

    /** Holds the parallel transaction open until the test releases it, at most a minute. */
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

    @Test
    void createEvidence_waitsOnTheSourceRowWhileADeleteCommits_answers422AndStoresNoEvidence() throws Exception {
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
            // Plays a source delete that passed its evidence check: it holds the source row,
            // then hides the source and its runs and commits.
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

        assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString()).isEqualTo(422);
        assertThat(read(result, "$.error.code")).isEqualTo("KAZ_VAL_074");
        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence WHERE backup_run_id = ?", runId))
                .isZero();
    }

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
}
