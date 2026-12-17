package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
 * while its row, control links and files stay in the database, the attachment endpoints refuse the files of
 * deleted evidence, drill evidence cites only a drill ticket of the organization and keeps the drill's control, and
 * TICKET evidence refuses a drill ticket.
 *
 * Bigger picture:
 * Evidence is what proves to a certification auditor that a control works, so an item an audit cited must never
 * be lost, and its source must be a real record of the organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-08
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

    // -------------------------------------------------------------------------
    // Tests
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Editing evidence")
    class UpdateEvidence {

        @Test
        @DisplayName("A new type re-points the item at the new source and clears the old one, while the key audits cited stays")
        void newType_replacesTheSourceAndKeepsTheKey() throws Exception {
            // Arrange: a new organization with PULL_REQUEST evidence and a backup run.
            Tenant tenant = newTenant();
            String evidence = createdId(postAsAdmin(tenant, EVIDENCE,
                    evidenceBody("PULL_REQUEST", "pullRequestId", insertShare(tenant))));
            BackupRunIds run = insertRun(tenant);

            // Act: the admin changes the item to BACKUP_RUN evidence on the run.
            ResultActions edit = mockMvc.perform(in(tenant, put(EVIDENCE + "/" + evidence),
                    jwtOf(tenant.admin().getUser()), evidenceUpdateBody("BACKUP_RUN", "backupRunId", run.runId(),
                            "[]", 0)));

            // Assert: the item keeps KEVD-01, carries the run and no longer names the pull request.
            edit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.key").value("KEVD-01"))
                    .andExpect(jsonPath("$.data.type").value("BACKUP_RUN"))
                    .andExpect(jsonPath("$.data.backupRunId").value(run.runId().toString()))
                    .andExpect(jsonPath("$.data.pullRequestId").doesNotExist());
        }

        @Test
        @DisplayName("The control list in an edit replaces the linked controls, and the list filtered by a control finds exactly its evidence")
        void controlListInTheEdit_replacesTheControlsAndTheListFiltersByThem() throws Exception {
            // Arrange: a new organization with two file items, two controls, and the first item linked to the first control.
            Tenant tenant = newTenant();
            String evidence = createFileEvidence(tenant);
            createFileEvidence(tenant);
            String firstControl = createControl(tenant, "Backups");
            String secondControl = createControl(tenant, "Logging");
            long linkedVersion = versionIn(putAsAdmin(tenant, EVIDENCE + "/" + evidence,
                    evidenceUpdateBody("FILE", null, null, idArray(firstControl), 0)));

            // Act
            // The admin swaps the first control for the second.
            ResultActions edit = putAsAdmin(tenant, EVIDENCE + "/" + evidence,
                    evidenceUpdateBody("FILE", null, null, idArray(secondControl), linkedVersion));
            // The member lists the evidence of the second control.
            ResultActions evidenceOfTheSecondControl = mockMvc.perform(in(tenant,
                    get(EVIDENCE + "?controlId=" + secondControl), jwtOf(tenant.member().getUser()), null));

            // Assert: the item links only the second control, and the filtered list finds only this item.
            edit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.controls.length()").value(1))
                    .andExpect(jsonPath("$.data.controls[0].id").value(secondControl));
            evidenceOfTheSecondControl.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].id").value(evidence));
        }
    }

    @Nested
    @DisplayName("Deleting evidence")
    class DeleteEvidence {

        @Test
        @DisplayName("A deleted item is hidden from every list and from edits, while its row, control link and file stay for the audit trail")
        void deletedItem_isHiddenAndKeepsItsRowControlLinksAndFiles() throws Exception {
            // Arrange: a new organization with a file item linked to a control and holding one file.
            Tenant tenant = newTenant();
            String evidence = createFileEvidence(tenant);
            String control = createControl(tenant, "Backups");
            putAsAdmin(tenant, EVIDENCE + "/" + evidence, evidenceUpdateBody("FILE", null, null, idArray(control), 0))
                    .andExpect(status().isOk());
            upload(tenant, evidence);
            assertThat(attachmentCount(evidence)).isEqualTo(1);

            // Act: the admin deletes the item.
            ResultActions deletion = mockMvc.perform(in(tenant, delete(EVIDENCE + "/" + evidence),
                    jwtOf(tenant.admin().getUser()), null));

            // Assert
            // The delete passes, and the file, the row marked deleted and the control link stay.
            deletion.andExpect(status().isOk());
            assertThat(attachmentCount(evidence)).isEqualTo(1);
            assertThat(count("SELECT count(*) FROM kazan.compliance_evidence WHERE id = ?::uuid AND deleted",
                    evidence)).isEqualTo(1);
            assertThat(count("SELECT count(*) FROM kazan.compliance_evidence_controls WHERE evidence_id = ?::uuid",
                    evidence)).isEqualTo(1);
            // The plain list and the list of the control no longer show it.
            mockMvc.perform(in(tenant, get(EVIDENCE), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
            mockMvc.perform(in(tenant, get(EVIDENCE + "?controlId=" + control), jwtOf(tenant.member().getUser()),
                            null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(0));
            // A later edit answers 404 KAZ_NOT_028.
            mockMvc.perform(in(tenant, put(EVIDENCE + "/" + evidence), jwtOf(tenant.admin().getUser()),
                            evidenceUpdateBody("FILE", null, null, "[]", 1)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAZ_NOT_028"));
        }
    }

    @Nested
    @DisplayName("Working with the files of evidence")
    class EvidenceFiles {

        @Test
        @DisplayName("The files of deleted evidence can no longer be listed, uploaded or deleted, and the stored file stays")
        void filesOfDeletedEvidence_areRefusedAndKept() throws Exception {
            // Arrange: a new organization with a file item holding one file, which the admin then deletes.
            Tenant tenant = newTenant();
            String evidence = createFileEvidence(tenant);
            upload(tenant, evidence);
            String attachmentId = jdbcTemplate.queryForObject("SELECT id::text FROM shrine.attachments "
                    + "WHERE entity_type = 'EVIDENCE' AND entity_id = ?::uuid", String.class,
                    UUID.fromString(evidence));
            mockMvc.perform(in(tenant, delete(EVIDENCE + "/" + evidence), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk());

            // Act
            // The member lists the item's files.
            ResultActions fileList = mockMvc.perform(in(tenant,
                    get(ATTACHMENTS + "?entityType=EVIDENCE&entityId=" + evidence), jwtOf(tenant.member().getUser()),
                    null));
            // The admin uploads a second file to the item.
            ResultActions upload = mockMvc.perform(in(tenant, multipart(ATTACHMENTS)
                            .file(metadata(evidence, "second.pdf")).file(pdf("second.pdf", "%PDF-1.4 second")),
                    jwtOf(tenant.admin().getUser()), null));
            // The admin deletes the stored file.
            ResultActions fileDeletion = mockMvc.perform(in(tenant, delete(ATTACHMENTS + "/" + attachmentId),
                    jwtOf(tenant.admin().getUser()), null));

            // Assert: each request answers 404 KAZ_NOT_028, and the stored file is still there.
            fileList.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAZ_NOT_028"));
            upload.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAZ_NOT_028"));
            fileDeletion.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAZ_NOT_028"));
            assertThat(attachmentCount(evidence)).isEqualTo(1);
        }

        @Test
        @DisplayName("A member reads the files of an evidence item, because evidence files are part of the register members read")
        void memberListsTheFiles_seesThem() throws Exception {
            // Arrange: a new organization with a file item holding one file.
            Tenant tenant = newTenant();
            String evidence = createFileEvidence(tenant);
            upload(tenant, evidence);

            // Act: the member lists the item's files.
            ResultActions fileList = mockMvc.perform(in(tenant,
                    get(ATTACHMENTS + "?entityType=EVIDENCE&entityId=" + evidence), jwtOf(tenant.member().getUser()),
                    null));

            // Assert: the one file is listed.
            fileList.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1));
        }
    }

    /**
     * Purpose:
     * Pins the create of every evidence type: the next number and the collector, the display fields of each source,
     * the refusals of a mismatched source or a validity before the collection, and that ticket evidence accepts only
     * a ticket on a board the caller is on, refusing a ticket on another board exactly like one that does not exist.
     *
     * Bigger picture:
     * An auditor asks who collected each proof and when, and organization admins are not members of every board, so
     * evidence must not reveal a ticket, or even that it exists, to an admin the board would refuse.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Creating evidence")
    class CreateEvidence {

        @Test
        @DisplayName("A file item takes KEVD-01, keeps its collection date and records the admin as the collector, because an auditor asks who collected it and when")
        void fileItem_takesTheFirstKeyAndRecordsTheCollector() throws Exception {
            // Arrange: a new organization and the ID of its admin.
            Tenant tenant = newTenant();
            String adminId = tenant.admin().getUser().getId().toString();

            // Act: the admin creates a FILE item.
            ResultActions creation = postAsAdmin(tenant, EVIDENCE, evidenceBody("FILE", null, null));

            // Assert: the item has the first key, the collection date, the admin as collector and no pull request.
            creation.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.key").value("KEVD-01"))
                    .andExpect(jsonPath("$.data.type").value("FILE"))
                    .andExpect(jsonPath("$.data.collectedAt").value("2026-12-01"))
                    .andExpect(jsonPath("$.data.collectedById").value(adminId))
                    .andExpect(jsonPath("$.data.pullRequestId").doesNotExist());
        }

        @Test
        @DisplayName("Pull request evidence shows the shared pull request's title, number and repository without copying it")
        void pullRequestShare_carriesItsDisplayFields() throws Exception {
            // Arrange: a new organization with a shared pull request.
            Tenant tenant = newTenant();
            UUID share = insertShare(tenant);

            // Act: the admin creates PULL_REQUEST evidence on the share.
            ResultActions creation = postAsAdmin(tenant, EVIDENCE,
                    evidenceBody("PULL_REQUEST", "pullRequestId", share));

            // Assert: the item answers the share ID with its title, number and repository.
            creation.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.pullRequestId").value(share.toString()))
                    .andExpect(jsonPath("$.data.pullRequestTitle").value("A change"))
                    .andExpect(jsonPath("$.data.pullRequestNumber").value(7))
                    .andExpect(jsonPath("$.data.pullRequestRepository").value("acme/app"));
        }

        @Test
        @DisplayName("Backup run evidence shows which run proves the backup control and when it completed")
        void backupRun_carriesItsDisplayFields() throws Exception {
            // Arrange: a new organization with a completed backup run.
            Tenant tenant = newTenant();
            BackupRunIds run = insertRun(tenant);

            // Act: the admin creates BACKUP_RUN evidence on the run.
            ResultActions creation = postAsAdmin(tenant, EVIDENCE, evidenceBody("BACKUP_RUN", "backupRunId",
                    run.runId()));

            // Assert: the item answers the run ID with its name and completion time.
            creation.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.backupRunId").value(run.runId().toString()))
                    .andExpect(jsonPath("$.data.backupRunName").value("run-1"))
                    .andExpect(jsonPath("$.data.backupRunCompletedAt").exists());
        }

        @Test
        @DisplayName("A source that does not match the type is refused with 422, and the refusal leaves no gap in the numbering")
        void sourceOfAnotherType_isRefusedAndTakesNoNumber() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act
            // The admin creates a FILE item with a ticket, and a TICKET item without one.
            ResultActions fileWithATicket = postAsAdmin(tenant, EVIDENCE, evidenceBody("FILE", "ticketId",
                    UUID.randomUUID()));
            ResultActions ticketWithoutATicket = postAsAdmin(tenant, EVIDENCE, evidenceBody("TICKET", null, null));
            // The admin then creates a valid FILE item.
            ResultActions validItem = postAsAdmin(tenant, EVIDENCE, evidenceBody("FILE", null, null));

            // Assert: both mismatches are refused with 422 KAZ_VAL_074, and the valid item still takes KEVD-01.
            fileWithATicket.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_074"))
                    .andExpect(jsonPath("$.error.errorValues.type").value("FILE"));
            ticketWithoutATicket.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_074"));
            validItem.andExpect(jsonPath("$.data.key").value("KEVD-01"));
        }

        @Test
        @DisplayName("A validity date before the collection date is refused with 422, since evidence cannot expire before it was collected")
        void validUntilBeforeTheCollection_isRefused() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin creates an item collected on 2026-12-01 and valid until 2026-11-30.
            ResultActions creation = postAsAdmin(tenant, EVIDENCE, "{\"title\":\"t\",\"type\":\"FILE\","
                    + "\"collectedAt\":\"2026-12-01\",\"validUntil\":\"2026-11-30\"}");

            // Assert: the request is refused with 422 KAZ_VAL_075.
            creation.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_075"));
        }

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

    /**
     * Purpose:
     * Pins the create of DRILL evidence: a drill ticket the admin can see is accepted and stored as a DRILL item that
     * cites the ticket, while a ticket of another type and a drill ticket of another organization answer 422
     * KAZ_VAL_087 and take no number.
     *
     * Bigger picture:
     * A drill is proven by evidence a person records after running it, so only a drill ticket of the organization
     * may back that evidence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    @Nested
    @DisplayName("Creating drill evidence")
    class CreateDrillEvidence {

        /**
         * Creates a runbook, a board, a sprint and a DRILL ticket through the Kazan API as the tenant's admin, so
         * the admin is on the ticket's board, and answers the ticket ID.
         */
        private UUID createDrillTicketOnTheAdminsBoard(Tenant tenant) throws Exception {
            return createDrillTicketOnTheAdminsBoard(tenant, null);
        }

        /**
         * Creates the DRILL ticket of {@link #createDrillTicketOnTheAdminsBoard(Tenant)}, testing the given control
         * when it is not null, and answers the ticket ID.
         */
        private UUID createDrillTicketOnTheAdminsBoard(Tenant tenant, String controlId) throws Exception {
            // 1. A runbook, which a procedure test runs.
            String runbookId = createdId(postAsAdmin(tenant, "/kazan/runbooks",
                    "{\"title\":\"Backup restore\","
                    + "\"controlIds\":[],\"assetIds\":[],\"steps\":[{\"title\":\"Restore\",\"instructions\":"
                            + "\"Restore the latest backup.\",\"expectedOutcome\":\"Rows match.\"}]}"));
            // 2. A board with a prefix no other test uses; its creator, the admin, becomes its member.
            String prefix = "R" + uniqueSuffix().substring(0, 8).toUpperCase();
            String boardId = read(postAsAdmin(tenant, "/kazan/boards",
                            "{\"name\":\"Board " + prefix + "\",\"prefix\":\"" + prefix + "\"}")
                    .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
            // 3. A sprint to hold the ticket.
            String sprintId = read(postAsAdmin(tenant, "/kazan/boards/" + boardId + "/sprints",
                            "{\"name\":\"Sprint\"}")
                    .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
            // 4. The drill ticket in that sprint.
            String ticketId = read(mockMvc.perform(in(tenant, post("/kazan/boards/" + boardId + "/tickets"),
                            jwtOf(tenant.admin().getUser()),
                            "{\"title\":\"Backup restore drill\",\"type\":\"DRILL\",\"priority\":\"MEDIUM\","
                                    + "\"status\":\"TODO\",\"missionRank\":\"M\",\"sprintId\":\"" + sprintId + "\","
                                    + controlField(controlId)
                                    + "\"drill\":{\"type\":\"PROCEDURE_TEST\",\"runbookId\":\"" + runbookId
                                    + "\"}}"))
                    .andExpect(status().is2xxSuccessful()).andReturn(), "$.data.id");
            return UUID.fromString(ticketId);
        }

        /**
         * Answers the controlId member of a ticket body ending in a comma, or nothing without a control.
         */
        private String controlField(String controlId) {
            if (controlId == null) {
                return "";
            }
            return "\"controlId\":\"" + controlId + "\",";
        }

        @Test
        @DisplayName("A drill ticket the admin can see is stored as DRILL evidence that cites it with its key and title")
        void drillTicketOfTheOrganization_isAccepted() throws Exception {
            // Arrange: a drill ticket on a board the admin is on.
            Tenant tenant = newTenant();
            UUID ticketId = createDrillTicketOnTheAdminsBoard(tenant);

            // Act: the admin records the drill as evidence.
            String evidenceId = createdId(postAsAdmin(tenant, EVIDENCE, evidenceBody("DRILL", "ticketId", ticketId))
                    .andExpect(jsonPath("$.data.type").value("DRILL"))
                    .andExpect(jsonPath("$.data.ticketId").value(ticketId.toString()))
                    .andExpect(jsonPath("$.data.ticketKey").exists())
                    .andExpect(jsonPath("$.data.ticketTitle").value("Backup restore drill")));

            // Assert: the stored row is a DRILL item that cites the ticket and no other source.
            assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM kazan.compliance_evidence "
                            + "WHERE id = ?::uuid AND type::text = 'DRILL' AND ticket_id = ?::uuid "
                            + "AND pull_request_id IS NULL AND backup_run_id IS NULL", Long.class, evidenceId,
                    ticketId)).isEqualTo(1L);
        }

        @Test
        @DisplayName("A ticket that is no drill and a drill ticket of another organization are refused with KAZ_VAL_087 and take no number")
        void nonDrillOrForeignTicket_isRefusedAndTakesNoNumber() throws Exception {
            // Arrange
            // A feature ticket the admin can see.
            Tenant tenant = newTenant();
            UUID featureTicketId = createTicketOnTheMembersBoard(tenant);
            joinBoardOfTicket(featureTicketId, tenant.admin().getUser().getId());
            // A drill ticket of another organization.
            UUID foreignDrillTicketId = createDrillTicketOnTheAdminsBoard(newTenant());

            // Act and Assert: the feature ticket answers 422 KAZ_VAL_087 naming DRILL and the ticket.
            postAsAdmin(tenant, EVIDENCE, evidenceBody("DRILL", "ticketId", featureTicketId))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_087"))
                    .andExpect(jsonPath("$.error.errorValues.type").value("DRILL"))
                    .andExpect(jsonPath("$.error.errorValues.sourceId").value(featureTicketId.toString()));

            // Act and Assert: the foreign drill ticket gets the same answer.
            postAsAdmin(tenant, EVIDENCE, evidenceBody("DRILL", "ticketId", foreignDrillTicketId))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_087"))
                    .andExpect(jsonPath("$.error.errorValues.type").value("DRILL"))
                    .andExpect(jsonPath("$.error.errorValues.sourceId").value(foreignDrillTicketId.toString()));

            // Assert: the refused creates left no evidence and took no number.
            postAsAdmin(tenant, EVIDENCE, evidenceBody("FILE", null, null))
                    .andExpect(jsonPath("$.data.key").value("KEVD-01"));
        }

        @Test
        @DisplayName("A drill ticket cited as TICKET evidence is refused with KAZ_VAL_091 and takes no number")
        void drillTicketAsTicketEvidence_isRefusedAndTakesNoNumber() throws Exception {
            // Arrange: a drill ticket the admin can see.
            Tenant tenant = newTenant();
            UUID ticketId = createDrillTicketOnTheAdminsBoard(tenant);

            // Act and Assert: the drill must be proven as DRILL evidence instead.
            postAsAdmin(tenant, EVIDENCE, evidenceBody("TICKET", "ticketId", ticketId))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_091"))
                    .andExpect(jsonPath("$.error.errorValues.type").value("TICKET"))
                    .andExpect(jsonPath("$.error.errorValues.sourceId").value(ticketId.toString()));

            // Assert: the refused create took no number.
            postAsAdmin(tenant, EVIDENCE, evidenceBody("FILE", null, null))
                    .andExpect(jsonPath("$.data.key").value("KEVD-01"));
        }

        @Test
        @DisplayName("An edit of DRILL evidence that leaves out the drill's control is refused with KAZ_VAL_092, one that lists it is saved")
        void drillEvidenceEdit_mustKeepTheDrillControl() throws Exception {
            // Arrange: a drill ticket testing a control, and DRILL evidence citing it.
            Tenant tenant = newTenant();
            String controlId = createControl(tenant, "Backups");
            String otherControlId = createControl(tenant, "Logging");
            UUID ticketId = createDrillTicketOnTheAdminsBoard(tenant, controlId);
            String evidenceId = createdId(postAsAdmin(tenant, EVIDENCE, evidenceBody("DRILL", "ticketId", ticketId)));

            // Act and Assert: a control list without the drill's control is refused, naming that control.
            putAsAdmin(tenant, EVIDENCE + "/" + evidenceId,
                    evidenceUpdateBody("DRILL", "ticketId", ticketId, idArray(otherControlId), 0))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_092"))
                    .andExpect(jsonPath("$.error.errorValues.controlId").value(controlId));

            // Act and Assert: a list that holds the drill's control is saved.
            putAsAdmin(tenant, EVIDENCE + "/" + evidenceId,
                    evidenceUpdateBody("DRILL", "ticketId", ticketId, idArray(controlId, otherControlId), 0))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.controls.length()").value(2));
        }
    }
}
