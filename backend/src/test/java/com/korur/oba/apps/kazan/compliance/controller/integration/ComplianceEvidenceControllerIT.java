package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
 * Purpose:
 * Pins the evidence endpoints against the migrated database: a create takes the next number and records the
 * collector, each source type carries its display fields, a source that does not match the type or a validity before
 * the collection answers 422, an update can change the type, the control links are replaced, a delete hides the item
 * while its row, control links and files stay in the database, and the attachment endpoints refuse the files of
 * deleted evidence.
 *
 * Bigger picture:
 * Evidence is what proves to a certification auditor that a control works, so an item an audit cited must never
 * be lost, and its source must be a real record of the organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
class ComplianceEvidenceControllerIT extends AbstractComplianceRegisterIT {

    // Endpoint of the Shrine attachments that hold evidence files.
    private static final String ATTACHMENTS = "/storage/attachments";

    /**
     * Purpose:
     * Builds the metadata part of an upload that attaches one file to the given evidence item.
     *
     * Bigger picture:
     * Evidence files go through the shared Shrine attachment endpoint, which names the owner in the metadata.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidenceId ID of the evidence item
     * @param fileName name of the file
     * @return the metadata part
     */
    private static MockMultipartFile metadata(String evidenceId, String fileName) {
        return new MockMultipartFile("metadata", "", MediaType.APPLICATION_JSON_VALUE,
                ("[{\"fileName\":\"" + fileName + "\",\"entityType\":\"EVIDENCE\",\"entityId\":\"" + evidenceId
                        + "\"}]").getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Purpose:
     * Builds a PDF file part with the given name and content.
     *
     * Bigger picture:
     * A PDF is the usual form of an exported report kept as evidence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param fileName name of the file
     * @param content the file content
     * @return the file part
     */
    private static MockMultipartFile pdf(String fileName, String content) {
        return new MockMultipartFile("files", fileName, MediaType.APPLICATION_PDF_VALUE,
                content.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Purpose:
     * Uploads one PDF to the evidence item as the admin and expects 201.
     *
     * Bigger picture:
     * The delete and access tests need an item that already holds a file.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param evidenceId ID of the evidence item
     * @throws Exception if the request cannot be performed
     */
    private void upload(Tenant tenant, String evidenceId) throws Exception {
        mockMvc.perform(in(tenant, multipart(ATTACHMENTS).file(metadata(evidenceId, "report.pdf"))
                        .file(pdf("report.pdf", "%PDF-1.4 audit")),
                jwtOf(tenant.admin().getUser()), null)).andExpect(status().isCreated());
    }

    /**
     * Purpose:
     * Counts the attachment rows of the evidence item.
     *
     * Bigger picture:
     * Files of evidence must survive a delete, so the tests count the rows in the database.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidenceId ID of the evidence item
     * @return the number of attachment rows
     */
    private long attachmentCount(String evidenceId) {
        return count("SELECT count(*) FROM shrine.attachments WHERE entity_type = 'EVIDENCE' AND entity_id = ?::uuid",
                evidenceId);
    }

    /**
     * Purpose:
     * Pins that a FILE item takes KEVD-01, keeps the collection date, records the admin as the collector and
     * carries no pull request.
     *
     * Bigger picture:
     * An auditor asks who collected a piece of evidence and when, so both are stored with the item.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that PULL_REQUEST evidence answers the share ID with its title, number and repository.
     *
     * Bigger picture:
     * The register shows which change proves the control without copying the pull request into the evidence row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that BACKUP_RUN evidence answers the run ID with its name and completion time.
     *
     * Bigger picture:
     * A backup run proves a backup control, and the register shows which run and when it completed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that a FILE item with a ticket and a TICKET item without one answer 422 KAZ_VAL_074, and that
     * the next valid item still takes KEVD-01.
     *
     * Bigger picture:
     * The type says what proves the control, so the source must match it, and a refused create must not leave a
     * gap in the numbering.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

        postAsAdmin(tenant, EVIDENCE, evidenceBody("FILE", null, null))
                .andExpect(jsonPath("$.data.key").value("KEVD-01"));
    }

    /**
     * Purpose:
     * Pins that a validity date before the collection date answers 422 KAZ_VAL_075.
     *
     * Bigger picture:
     * Evidence cannot expire before it was collected, so such dates are refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createEvidence_validUntilBeforeTheCollection_answers422() throws Exception {
        Tenant tenant = newTenant();

        postAsAdmin(tenant, EVIDENCE, "{\"title\":\"t\",\"type\":\"FILE\",\"collectedAt\":\"2026-12-01\","
                + "\"validUntil\":\"2026-11-30\"}")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_075"));
    }

    /**
     * Purpose:
     * Pins that changing PULL_REQUEST evidence to BACKUP_RUN stores the run, clears the share and keeps KEVD-01.
     *
     * Bigger picture:
     * An item may be re-pointed at a better proof, while its key stays the one audits cited.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void updateEvidence_newType_replacesTheSource() throws Exception {
        Tenant tenant = newTenant();
        String evidence = createdId(postAsAdmin(tenant, EVIDENCE,
                evidenceBody("PULL_REQUEST", "pullRequestId", insertShare(tenant))));
        BackupRunIds run = insertRun(tenant);

        mockMvc.perform(in(tenant, put(EVIDENCE + "/" + evidence), jwtOf(tenant.admin().getUser()),
                        evidenceUpdateBody("BACKUP_RUN", "backupRunId", run.runId(), "[]", 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("KEVD-01"))
                .andExpect(jsonPath("$.data.type").value("BACKUP_RUN"))
                .andExpect(jsonPath("$.data.backupRunId").value(run.runId().toString()))
                .andExpect(jsonPath("$.data.pullRequestId").doesNotExist());
    }

    /**
     * Purpose:
     * Pins that an update replaces the controls with the list in its body, swapping the first control for the
     * second, and that the list filtered by the second control finds only this item.
     *
     * Bigger picture:
     * Auditors look up the evidence of a control, so the links must be exactly the last list sent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void updateEvidence_controlIdsInTheBody_replaceTheControlsAndTheListFiltersByThem() throws Exception {
        Tenant tenant = newTenant();
        String evidence = createFileEvidence(tenant);
        createFileEvidence(tenant);
        String first = createControl(tenant, "Backups");
        String second = createControl(tenant, "Logging");
        long linked = versionIn(putAsAdmin(tenant, EVIDENCE + "/" + evidence,
                evidenceUpdateBody("FILE", null, null, idArray(first), 0)));

        putAsAdmin(tenant, EVIDENCE + "/" + evidence, evidenceUpdateBody("FILE", null, null, idArray(second), linked))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controls.length()").value(1))
                .andExpect(jsonPath("$.data.controls[0].id").value(second));

        mockMvc.perform(in(tenant, get(EVIDENCE + "?controlId=" + second), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(evidence));
    }

    /**
     * Purpose:
     * Pins that a delete hides the item from every list and from updates (404 KAZ_NOT_028), while its row
     * stays marked deleted with its control link and its file.
     *
     * Bigger picture:
     * Evidence an audit relied on must stay retrievable in the database, so a delete is a soft delete.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void deleteEvidence_hidesTheItemAndKeepsItsRowControlLinksAndFiles() throws Exception {
        Tenant tenant = newTenant();
        String evidence = createFileEvidence(tenant);
        String control = createControl(tenant, "Backups");
        putAsAdmin(tenant, EVIDENCE + "/" + evidence, evidenceUpdateBody("FILE", null, null, idArray(control), 0))
                .andExpect(status().isOk());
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
                        evidenceUpdateBody("FILE", null, null, "[]", 1)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_028"));
    }

    /**
     * Purpose:
     * Pins that listing, uploading and deleting files of a deleted evidence item answer 404 KAZ_NOT_028, and
     * that the stored file stays.
     *
     * Bigger picture:
     * Files of deleted evidence must neither be reached through the attachment endpoints nor lost.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that a member lists the files of an evidence item.
     *
     * Bigger picture:
     * Members read the register, and evidence files are part of it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that ticket evidence accepts only a ticket on a board the caller is on, and that a ticket on another
     * board is refused exactly like a ticket that does not exist.
     *
     * Bigger picture:
     * Organization admins are not members of every board, so evidence must not reveal a ticket, or even that it
     * exists, to an admin the board would refuse.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Creating ticket evidence")
    class CreateEvidence {

        /**
         * Purpose:
         * Pins that an admin who is not on the ticket's board gets the same 422 KAZ_VAL_074 with the same error
         * values as for an unknown ticket, and that the refused create takes no number.
         *
         * Bigger picture:
         * Two different answers would let an admin probe which ticket IDs exist on boards they cannot see.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("An admin who is not on the board is refused like for an unknown ticket")
        void ticketOnABoardTheAdminIsNotOn_isRefusedLikeAnUnknownTicket() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            UUID hiddenTicketId = createTicketOnTheMembersBoard(tenant);
            UUID unknownTicketId = UUID.randomUUID();

            // Act and Assert: the ticket on the hidden board answers 422 KAZ_VAL_074 naming the type and the ID.
            postAsAdmin(tenant, EVIDENCE, evidenceBody("TICKET", "ticketId", hiddenTicketId))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_074"))
                    .andExpect(jsonPath("$.error.errorValues.type").value("TICKET"))
                    .andExpect(jsonPath("$.error.errorValues.sourceId").value(hiddenTicketId.toString()));

            // Act and Assert: an unknown ticket gets the same answer.
            postAsAdmin(tenant, EVIDENCE, evidenceBody("TICKET", "ticketId", unknownTicketId))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_074"))
                    .andExpect(jsonPath("$.error.errorValues.type").value("TICKET"))
                    .andExpect(jsonPath("$.error.errorValues.sourceId").value(unknownTicketId.toString()));

            // Assert: the refused creates left no evidence and took no number.
            postAsAdmin(tenant, EVIDENCE, evidenceBody("FILE", null, null))
                    .andExpect(jsonPath("$.data.key").value("KEVD-01"));
        }

        /**
         * Purpose:
         * Pins that an admin on the ticket's board creates the evidence with the ticket's key and title, and that the
         * owner, who is not on the board, reads the item with the ticket ID only.
         *
         * Bigger picture:
         * The evidence register is open to every member, but the ticket's key and title stay with its board.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("An admin on the board is accepted, and a reader off the board sees only the ticket ID")
        void ticketOnTheAdminsBoard_isAcceptedWithItsKeyAndTitle() throws Exception {
            // Arrange
            Tenant tenant = newTenant();
            UUID ticketId = createTicketOnTheMembersBoard(tenant);
            joinBoardOfTicket(ticketId, tenant.admin().getUser().getId());

            // Act: the board member admin creates the ticket evidence.
            String evidenceId = createdId(postAsAdmin(tenant, EVIDENCE, evidenceBody("TICKET", "ticketId", ticketId))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.ticketId").value(ticketId.toString()))
                    .andExpect(jsonPath("$.data.ticketKey").exists())
                    .andExpect(jsonPath("$.data.ticketTitle").value("Rotate keys")));

            // Assert: the owner, who is not on the board, reads the item without the ticket's key and title.
            mockMvc.perform(in(tenant, get(EVIDENCE + "/" + evidenceId), jwtOf(tenant.owner().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.ticketId").value(ticketId.toString()))
                    .andExpect(jsonPath("$.data.ticketKey").doesNotExist())
                    .andExpect(jsonPath("$.data.ticketTitle").doesNotExist());
        }
    }
}
