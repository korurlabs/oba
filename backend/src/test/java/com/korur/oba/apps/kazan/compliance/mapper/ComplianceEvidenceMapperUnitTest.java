package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins what the evidence mapper stores and builds: a stripped title, a blank description as none, the source, the
 * collector and the fields only the service may set left unset, and the source with its display fields, collector,
 * editor and controls in the response.
 *
 * Bigger picture:
 * Evidence is what an organization shows its auditor for a control, so its source and its collector must come from the
 * service, which checks that they belong to the organization, never straight from the request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceEvidenceMapperUnitTest {

    // The generated mapper needs no Spring context, so the test builds it directly.
    private final ComplianceEvidenceMapper evidenceMapper = new ComplianceEvidenceMapperImpl();

    /**
     * Purpose:
     * Builds a user with a name, as the collector or last editor of evidence.
     *
     * Bigger picture:
     * The response shows the user's name, which lives on the user's profile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param firstName the first name of the user
     * @param lastName the last name of the user
     * @return the user with a random id
     */
    private static User aNamedUser(String firstName, String lastName) {
        User user = User.builder().id(UUID.randomUUID()).build();
        user.getProfile().setFirstName(firstName);
        user.getProfile().setLastName(lastName);
        return user;
    }

    /**
     * Purpose:
     * Mocks one row of the control link join of evidence, with the passing Backups control.
     *
     * Bigger picture:
     * The mapper reads control links as projections, so a mock stands in for the query row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param controlId the id of the linked control
     * @return the mocked link row
     */
    private static ComplianceControlLinkProjection aPassingBackupsControlLink(UUID controlId) {
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getControlId()).thenReturn(controlId);
        when(link.getControlKey()).thenReturn("KCTL-04");
        when(link.getControlName()).thenReturn("Backups");
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);
        return link;
    }

    @Nested
    @DisplayName("Turning a create request into new evidence")
    class ToEntity {

        @Test
        @DisplayName("Texts and dates are copied as sent, while the source, organization, number, key, collector and controls are left to the service, which checks them against the organization")
        void paddedTitleAndBlankDescription_areCopiedAndTheSourceIsLeftToTheService() {
            // Arrange: a ticket evidence request with a padded title, a blank description and a ticket id.
            ComplianceEvidenceCreateRequest createRequest = new ComplianceEvidenceCreateRequest("  Restore test  ",
                    "  ", ComplianceEvidenceType.TICKET, null, UUID.randomUUID(), null, LocalDate.of(2026, 12, 1),
                    LocalDate.of(2027, 12, 1));

            // Act: the request is mapped to new evidence.
            ComplianceEvidence newEvidence = evidenceMapper.toEntity(createRequest);

            // Assert: the texts, type and dates are copied, and every field the service sets stays unset.
            assertThat(newEvidence.getTitle()).isEqualTo("  Restore test  ");
            assertThat(newEvidence.getDescription()).isEqualTo("  ");
            assertThat(newEvidence.getType()).isEqualTo(ComplianceEvidenceType.TICKET);
            assertThat(newEvidence.getTicketId()).isNull();
            assertThat(newEvidence.getCollectedAt()).isEqualTo(LocalDate.of(2026, 12, 1));
            assertThat(newEvidence.getValidUntil()).isEqualTo(LocalDate.of(2027, 12, 1));
            assertThat(newEvidence.getOrganizationId()).isNull();
            assertThat(newEvidence.getNumber()).isZero();
            assertThat(newEvidence.getKey()).isNull();
            assertThat(newEvidence.getCollectedById()).isNull();
            assertThat(newEvidence.getControls()).isEmpty();
            assertThat(newEvidence.getVersion()).isZero();
        }
    }

    @Nested
    @DisplayName("Building a row of the evidence register")
    class ToListResponse {

        @Test
        @DisplayName("A row shows where the evidence came from, who collected it and which controls it supports, with the other sources and the editor empty")
        void ticketEvidenceWithCollectorAndControl_showsSourceCollectorAndControls() {
            // Arrange: ticket evidence collected by Grace and linked to the passing Backups control.
            UUID controlId = UUID.randomUUID();
            Ticket ticket = Ticket.builder().id(UUID.randomUUID()).key("OPS-42").title("Quarterly restore test")
                    .build();
            User collector = aNamedUser("Grace", "Hopper");
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).number(2).key("KEVD-02")
                    .title("Restore test").type(ComplianceEvidenceType.TICKET).ticketId(ticket.getId())
                    .collectedAt(LocalDate.of(2026, 12, 1)).collectedById(collector.getId()).build();

            // Act: the register row of the evidence is built.
            ComplianceEvidenceListResponse evidenceRow = evidenceMapper.toListResponse(evidence, collector, null, null,
                    ticket, null, List.of(aPassingBackupsControlLink(controlId)));

            // Assert: the ticket source with its key and title, the collector and the control are shown; the other
            // sources and the editor are empty.
            assertThat(evidenceRow.key()).isEqualTo("KEVD-02");
            assertThat(evidenceRow.ticketId()).isEqualTo(ticket.getId());
            assertThat(evidenceRow.ticketKey()).isEqualTo("OPS-42");
            assertThat(evidenceRow.ticketTitle()).isEqualTo("Quarterly restore test");
            assertThat(evidenceRow.pullRequestId()).isNull();
            assertThat(evidenceRow.pullRequestTitle()).isNull();
            assertThat(evidenceRow.pullRequestNumber()).isNull();
            assertThat(evidenceRow.pullRequestRepository()).isNull();
            assertThat(evidenceRow.backupRunId()).isNull();
            assertThat(evidenceRow.backupRunName()).isNull();
            assertThat(evidenceRow.backupRunCompletedAt()).isNull();
            assertThat(evidenceRow.collectedById()).isEqualTo(collector.getId());
            assertThat(evidenceRow.collectedByFirstName()).isEqualTo("Grace");
            assertThat(evidenceRow.collectedByLastName()).isEqualTo("Hopper");
            assertThat(evidenceRow.updatedById()).isNull();
            assertThat(evidenceRow.controls()).hasSize(1);
            assertThat(evidenceRow.controls().get(0).id()).isEqualTo(controlId);
        }

        @Test
        @DisplayName("A pull request item shows the title, number and repository of its pull request, and no field of another source type")
        void pullRequestEvidence_showsItsTitleNumberAndRepository() {
            // Arrange: pull request evidence pointing at a share of a pull request.
            PullRequestShare share = PullRequestShare.builder().id(UUID.randomUUID()).title("Collect audit logs")
                    .number(207).repositoryFullName("acme/infrastructure").build();
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).number(3).key("KEVD-03")
                    .title("Log shipping").type(ComplianceEvidenceType.PULL_REQUEST).pullRequestShareId(share.getId())
                    .collectedAt(LocalDate.of(2026, 12, 1)).build();

            // Act: the register row of the evidence is built.
            ComplianceEvidenceListResponse evidenceRow = evidenceMapper.toListResponse(evidence, null, null, share,
                    null, null, List.of());

            // Assert: the pull request is shown with its title, number and repository; the ticket and backup run
            // fields are empty.
            assertThat(evidenceRow.pullRequestId()).isEqualTo(share.getId());
            assertThat(evidenceRow.pullRequestTitle()).isEqualTo("Collect audit logs");
            assertThat(evidenceRow.pullRequestNumber()).isEqualTo(207);
            assertThat(evidenceRow.pullRequestRepository()).isEqualTo("acme/infrastructure");
            assertThat(evidenceRow.ticketKey()).isNull();
            assertThat(evidenceRow.backupRunName()).isNull();
        }

        @Test
        @DisplayName("A backup run item shows the name and completion time of its run, since it proves a backup control only for that moment")
        void backupRunEvidence_showsItsNameAndCompletion() {
            // Arrange: backup run evidence pointing at a run that completed in the night.
            Instant completedAt = Instant.parse("2026-12-05T02:00:00Z");
            BackupRun run = BackupRun.builder().id(UUID.randomUUID()).externalName("vm-prod-01-2026-12-05")
                    .completedAt(completedAt).build();
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).number(4).key("KEVD-04")
                    .title("Nightly backup").type(ComplianceEvidenceType.BACKUP_RUN).backupRunId(run.getId())
                    .collectedAt(LocalDate.of(2026, 12, 5)).build();

            // Act: the register row of the evidence is built.
            ComplianceEvidenceListResponse evidenceRow = evidenceMapper.toListResponse(evidence, null, null, null,
                    null, run, List.of());

            // Assert: the run is shown with its name and completion time; the pull request and ticket fields are
            // empty.
            assertThat(evidenceRow.backupRunId()).isEqualTo(run.getId());
            assertThat(evidenceRow.backupRunName()).isEqualTo("vm-prod-01-2026-12-05");
            assertThat(evidenceRow.backupRunCompletedAt()).isEqualTo(completedAt);
            assertThat(evidenceRow.pullRequestTitle()).isNull();
            assertThat(evidenceRow.ticketTitle()).isNull();
        }
    }

    @Nested
    @DisplayName("Applying an edit to stored evidence")
    class UpdateEntity {

        @Test
        @DisplayName("An edit replaces the texts and dates but keeps the number, the key, the collector, the control links, which only the service replaces, and the stored version, which only Hibernate bumps")
        void newFields_replaceTheTextsAndKeepNumberKeyCollectorAndControls() {
            // Arrange: stored file evidence collected by Grace, and an edit with new texts, a new date and
            // a control id.
            User collector = aNamedUser("Grace", "Hopper");
            ComplianceEvidence storedEvidence = ComplianceEvidence.builder().id(UUID.randomUUID()).number(2)
                    .key("KEVD-02").title("Old").description("Old text").type(ComplianceEvidenceType.FILE)
                    .collectedAt(LocalDate.of(2026, 11, 1)).collectedById(collector.getId()).version(2).build();
            ComplianceEvidenceUpdateRequest updateRequest = new ComplianceEvidenceUpdateRequest(" New ", " ",
                    ComplianceEvidenceType.FILE, null, null, null, LocalDate.of(2026, 12, 1), null,
                    List.of(UUID.randomUUID()), 7L);

            // Act: the edit is applied to the stored evidence.
            evidenceMapper.updateEntity(storedEvidence, updateRequest);

            // Assert: the texts and dates change; the number, key, collector, control links and stored version stay.
            assertThat(storedEvidence.getTitle()).isEqualTo(" New ");
            assertThat(storedEvidence.getDescription()).isEqualTo(" ");
            assertThat(storedEvidence.getCollectedAt()).isEqualTo(LocalDate.of(2026, 12, 1));
            assertThat(storedEvidence.getValidUntil()).isNull();
            assertThat(storedEvidence.getNumber()).isEqualTo(2);
            assertThat(storedEvidence.getKey()).isEqualTo("KEVD-02");
            assertThat(storedEvidence.getCollectedById()).isEqualTo(collector.getId());
            assertThat(storedEvidence.getControls()).isEmpty();
            assertThat(storedEvidence.getVersion()).isEqualTo(2L);
        }
    }

    @Nested
    @DisplayName("Building the detail of evidence")
    class ToDetailResponse {

        @Test
        @DisplayName("The detail shows who last changed the evidence, so auditors see it next to who collected it, and the version the edit screen sends back")
        void savedEditor_isShownWithIdAndNameAndTheVersion() {
            // Arrange: file evidence last edited by Ada.
            User editor = aNamedUser("Ada", "Lovelace");
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID())
                    .type(ComplianceEvidenceType.FILE).updatedById(editor.getId()).version(5).build();

            // Act: the detail of the evidence is built without a collector.
            ComplianceEvidenceDetailResponse evidenceDetail = evidenceMapper.toDetailResponse(evidence, null, editor,
                    null, null, null, List.of(), List.of());

            // Assert: the editor and the version are shown; the collector and the control IDs are empty.
            assertThat(evidenceDetail.updatedById()).isEqualTo(editor.getId());
            assertThat(evidenceDetail.updatedByFirstName()).isEqualTo("Ada");
            assertThat(evidenceDetail.updatedByLastName()).isEqualTo("Lovelace");
            assertThat(evidenceDetail.collectedById()).isNull();
            assertThat(evidenceDetail.controlIds()).isEmpty();
            assertThat(evidenceDetail.version()).isEqualTo(5L);
        }

        @Test
        @DisplayName("The control IDs keep the order the caller sorted them in, so the edit screen sends back the same list")
        void givenControlIds_keepTheCallersOrder() {
            // Arrange: the caller sorted two control IDs.
            UUID firstControlId = UUID.randomUUID();
            UUID secondControlId = UUID.randomUUID();
            ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID())
                    .type(ComplianceEvidenceType.FILE).build();

            // Act: the detail of the evidence is built with those IDs.
            ComplianceEvidenceDetailResponse evidenceDetail = evidenceMapper.toDetailResponse(evidence, null, null,
                    null, null, null, List.of(), List.of(firstControlId, secondControlId));

            // Assert: the IDs keep the caller's order.
            assertThat(evidenceDetail.controlIds()).containsExactly(firstControlId, secondControlId);
        }
    }
}
