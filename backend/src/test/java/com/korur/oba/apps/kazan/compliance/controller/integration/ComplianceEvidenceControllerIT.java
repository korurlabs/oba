package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * The evidence endpoints against the migrated database: a create takes the next number
 * and records the collector, each source type carries its display fields, a source
 * that does not match the type or a validity before the collection answers 422, an
 * update can change the type, the control links are replaced, and a delete hides the
 * item while its row, control links and files stay in the database, and the attachment
 * endpoints refuse the files of deleted evidence.
 */
class ComplianceEvidenceControllerIT extends AbstractComplianceRegisterIT {

    private static final String ATTACHMENTS = "/storage/attachments";

    private static MockMultipartFile metadata(String evidenceId, String fileName) {
        return new MockMultipartFile("metadata", "", MediaType.APPLICATION_JSON_VALUE,
                ("[{\"fileName\":\"" + fileName + "\",\"entityType\":\"EVIDENCE\",\"entityId\":\"" + evidenceId
                        + "\"}]").getBytes(StandardCharsets.UTF_8));
    }

    private static MockMultipartFile pdf(String fileName, String content) {
        return new MockMultipartFile("files", fileName, MediaType.APPLICATION_PDF_VALUE,
                content.getBytes(StandardCharsets.UTF_8));
    }

    private void upload(Tenant tenant, String evidenceId) throws Exception {
        mockMvc.perform(in(tenant, multipart(ATTACHMENTS).file(metadata(evidenceId, "report.pdf"))
                        .file(pdf("report.pdf", "%PDF-1.4 audit")),
                jwtOf(tenant.admin().getUser()), null)).andExpect(status().isCreated());
    }

    private long attachmentCount(String evidenceId) {
        return count("SELECT count(*) FROM shrine.attachments WHERE entity_type = 'EVIDENCE' AND entity_id = ?::uuid",
                evidenceId);
    }

    @Test
    void createEvidence_file_takesTheKeyAndRecordsTheCollector() throws Exception {
        Tenant tenant = newTenant();
        String adminId = tenant.admin().getUser().getId().toString();

        postAsAdmin(tenant, EVIDENCE, evidenceBody("FILE", null, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.key").value("KEVD-01"))
                .andExpect(jsonPath("$.data.type").value("FILE"))
                .andExpect(jsonPath("$.data.collectedAt").value("2026-12-01"))
                .andExpect(jsonPath("$.data.collectedById").value(adminId))
                .andExpect(jsonPath("$.data.pullRequestId").doesNotExist());
    }

    @Test
    void createEvidence_pullRequestShare_carriesItsDisplayFields() throws Exception {
        Tenant tenant = newTenant();
        UUID share = insertShare(tenant);

        postAsAdmin(tenant, EVIDENCE, evidenceBody("PULL_REQUEST", "pullRequestId", share))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.pullRequestId").value(share.toString()))
                .andExpect(jsonPath("$.data.pullRequestTitle").value("A change"))
                .andExpect(jsonPath("$.data.pullRequestNumber").value(7))
                .andExpect(jsonPath("$.data.pullRequestRepository").value("acme/app"));
    }

    @Test
    void createEvidence_backupRun_carriesItsDisplayFields() throws Exception {
        Tenant tenant = newTenant();
        BackupRunIds run = insertRun(tenant);

        postAsAdmin(tenant, EVIDENCE, evidenceBody("BACKUP_RUN", "backupRunId", run.runId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.backupRunId").value(run.runId().toString()))
                .andExpect(jsonPath("$.data.backupRunName").value("run-1"))
                .andExpect(jsonPath("$.data.backupRunCompletedAt").exists());
    }

    @Test
    void createEvidence_sourceOfAnotherType_answers422AndTakesNoNumber() throws Exception {
        Tenant tenant = newTenant();

        postAsAdmin(tenant, EVIDENCE, evidenceBody("FILE", "ticketId", UUID.randomUUID()))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_074"))
                .andExpect(jsonPath("$.error.errorValues.type").value("FILE"));
        postAsAdmin(tenant, EVIDENCE, evidenceBody("TICKET", null, null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_074"));

        postAsAdmin(tenant, EVIDENCE, evidenceBody("FILE", null, null)).andExpect(jsonPath("$.data.key").value("KEVD-01"));
    }

    @Test
    void createEvidence_validUntilBeforeTheCollection_answers422() throws Exception {
        Tenant tenant = newTenant();

        postAsAdmin(tenant, EVIDENCE, "{\"title\":\"t\",\"type\":\"FILE\",\"collectedAt\":\"2026-12-01\","
                + "\"validUntil\":\"2026-11-30\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_075"));
    }

    @Test
    void updateEvidence_newType_replacesTheSource() throws Exception {
        Tenant tenant = newTenant();
        String evidence = createdId(postAsAdmin(tenant, EVIDENCE,
                evidenceBody("PULL_REQUEST", "pullRequestId", insertShare(tenant))));
        BackupRunIds run = insertRun(tenant);

        mockMvc.perform(in(tenant, put(EVIDENCE + "/" + evidence), jwtOf(tenant.admin().getUser()),
                        evidenceBody("BACKUP_RUN", "backupRunId", run.runId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("KEVD-01"))
                .andExpect(jsonPath("$.data.type").value("BACKUP_RUN"))
                .andExpect(jsonPath("$.data.backupRunId").value(run.runId().toString()))
                .andExpect(jsonPath("$.data.pullRequestId").doesNotExist());
    }

    @Test
    void setEvidenceControls_replacesTheControlsAndTheListFiltersByThem() throws Exception {
        Tenant tenant = newTenant();
        String evidence = createFileEvidence(tenant);
        createFileEvidence(tenant);
        String first = createControl(tenant, "Backups");
        String second = createControl(tenant, "Logging");
        mockMvc.perform(in(tenant, put(EVIDENCE + "/" + evidence + "/controls"), jwtOf(tenant.admin().getUser()),
                "{\"controlIds\":" + idArray(first) + "}")).andExpect(status().isOk());

        mockMvc.perform(in(tenant, put(EVIDENCE + "/" + evidence + "/controls"), jwtOf(tenant.admin().getUser()),
                        "{\"controlIds\":" + idArray(second) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controls.length()").value(1))
                .andExpect(jsonPath("$.data.controls[0].id").value(second));

        mockMvc.perform(in(tenant, get(EVIDENCE + "?controlId=" + second), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(evidence));
    }

    @Test
    void deleteEvidence_hidesTheItemAndKeepsItsRowControlLinksAndFiles() throws Exception {
        Tenant tenant = newTenant();
        String evidence = createFileEvidence(tenant);
        String control = createControl(tenant, "Backups");
        mockMvc.perform(in(tenant, put(EVIDENCE + "/" + evidence + "/controls"), jwtOf(tenant.admin().getUser()),
                "{\"controlIds\":" + idArray(control) + "}")).andExpect(status().isOk());
        upload(tenant, evidence);
        assertThat(attachmentCount(evidence)).isEqualTo(1);

        mockMvc.perform(in(tenant, delete(EVIDENCE + "/" + evidence), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        assertThat(attachmentCount(evidence)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence WHERE id = ?::uuid AND deleted", evidence))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence_controls WHERE evidence_id = ?::uuid",
                evidence)).isEqualTo(1);
        mockMvc.perform(in(tenant, get(EVIDENCE), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(in(tenant, get(EVIDENCE + "?controlId=" + control), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(in(tenant, put(EVIDENCE + "/" + evidence), jwtOf(tenant.admin().getUser()),
                        evidenceBody("FILE", null, null)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_028"));
    }

    @Test
    void attachmentsOfDeletedEvidence_listUploadAndDeleteAnswer404() throws Exception {
        Tenant tenant = newTenant();
        String evidence = createFileEvidence(tenant);
        upload(tenant, evidence);
        String attachmentId = jdbcTemplate.queryForObject("SELECT id::text FROM shrine.attachments "
                + "WHERE entity_type = 'EVIDENCE' AND entity_id = ?::uuid", String.class, UUID.fromString(evidence));
        mockMvc.perform(in(tenant, delete(EVIDENCE + "/" + evidence), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        mockMvc.perform(in(tenant, get(ATTACHMENTS + "?entityType=EVIDENCE&entityId=" + evidence),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_028"));
        mockMvc.perform(in(tenant, multipart(ATTACHMENTS).file(metadata(evidence, "second.pdf"))
                                .file(pdf("second.pdf", "%PDF-1.4 second")),
                        jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_028"));
        mockMvc.perform(in(tenant, delete(ATTACHMENTS + "/" + attachmentId), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_028"));

        assertThat(attachmentCount(evidence)).isEqualTo(1);
    }

    @Test
    void evidenceFiles_memberReadsThem() throws Exception {
        Tenant tenant = newTenant();
        String evidence = createFileEvidence(tenant);
        upload(tenant, evidence);

        mockMvc.perform(in(tenant, get(ATTACHMENTS + "?entityType=EVIDENCE&entityId=" + evidence),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
    }
}
