package com.korur.oba.apps.kazan.backup.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

/**
 * A backup source whose run is live compliance evidence cannot be deleted: the delete
 * answers 409 KAZ_STA_027 and keeps the source, its runs and the evidence. Once the
 * evidence is deleted, the same delete soft deletes the source and its runs, and the
 * hidden evidence row keeps pointing at the hidden run.
 */
class BackupSourceEvidenceIT extends AbstractBackupSourceIT {

    private static final String EVIDENCE_PATH = "/kazan/compliance/evidence";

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
