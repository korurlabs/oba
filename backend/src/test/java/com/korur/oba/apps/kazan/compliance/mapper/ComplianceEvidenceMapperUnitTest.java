package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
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
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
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
    private static User user(String firstName, String lastName) {
        User user = User.builder().id(UUID.randomUUID()).build();
        user.getProfile().setFirstName(firstName);
        user.getProfile().setLastName(lastName);
        return user;
    }

    /**
     * Purpose:
     * Checks that the title is stripped, a blank description is stored as none, the dates are copied, and source,
     * organization, number, key, collector and controls stay unset.
     *
     * Bigger picture:
     * The service resolves the source within the organization and sets the collector and key, so the request can only
     * name them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toEntity_paddedTitleAndBlankDescription_stripsAndClearsAndLeavesTheSourceToTheService() {
        ComplianceEvidence evidence = evidenceMapper.toEntity(new ComplianceEvidenceCreateRequest(
                "  Restore test  ", "  ", ComplianceEvidenceType.TICKET, null, UUID.randomUUID(), null,
                LocalDate.of(2026, 12, 1), LocalDate.of(2027, 12, 1)));

        assertThat(evidence.getTitle()).isEqualTo("Restore test");
        assertThat(evidence.getDescription()).isNull();
        assertThat(evidence.getType()).isEqualTo(ComplianceEvidenceType.TICKET);
        assertThat(evidence.getTicketId()).isNull();
        assertThat(evidence.getCollectedAt()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(evidence.getValidUntil()).isEqualTo(LocalDate.of(2027, 12, 1));
        assertThat(evidence.getOrganizationId()).isNull();
        assertThat(evidence.getNumber()).isZero();
        assertThat(evidence.getKey()).isNull();
        assertThat(evidence.getCollectedById()).isNull();
        assertThat(evidence.getControls()).isEmpty();
        assertThat(evidence.getVersion()).isZero();
    }

    /**
     * Purpose:
     * Checks that the list row carries the ticket source as an id, the collector's name and the linked controls, with
     * the other sources and the editor empty.
     *
     * Bigger picture:
     * One response shows where the evidence came from, who collected it and which controls it supports.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toListResponse_sourceUsersAndControls_mapsThemAll() {
        UUID controlId = UUID.randomUUID();
        Ticket ticket = Ticket.builder().id(UUID.randomUUID()).key("OPS-42").title("Quarterly restore test").build();
        User collector = user("Grace", "Hopper");
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).number(2).key("KEVD-02")
                .title("Restore test").type(ComplianceEvidenceType.TICKET).ticketId(ticket.getId())
                .collectedAt(LocalDate.of(2026, 12, 1)).collectedById(collector.getId()).build();
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getControlId()).thenReturn(controlId);
        when(link.getControlKey()).thenReturn("KCTL-04");
        when(link.getControlName()).thenReturn("Backups");
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);

        ComplianceEvidenceListResponse response = evidenceMapper.toListResponse(evidence, collector, null, null,
                ticket, null, List.of(link));

        assertThat(response.key()).isEqualTo("KEVD-02");
        assertThat(response.ticketId()).isEqualTo(ticket.getId());
        assertThat(response.ticketKey()).isEqualTo("OPS-42");
        assertThat(response.ticketTitle()).isEqualTo("Quarterly restore test");
        assertThat(response.pullRequestId()).isNull();
        assertThat(response.pullRequestTitle()).isNull();
        assertThat(response.pullRequestNumber()).isNull();
        assertThat(response.pullRequestRepository()).isNull();
        assertThat(response.backupRunId()).isNull();
        assertThat(response.backupRunName()).isNull();
        assertThat(response.backupRunCompletedAt()).isNull();
        assertThat(response.collectedById()).isEqualTo(collector.getId());
        assertThat(response.collectedByFirstName()).isEqualTo("Grace");
        assertThat(response.collectedByLastName()).isEqualTo("Hopper");
        assertThat(response.updatedById()).isNull();
        assertThat(response.controls()).hasSize(1);
        assertThat(response.controls().get(0).id()).isEqualTo(controlId);
    }

    /**
     * Purpose:
     * Checks that an update replaces the texts and dates, keeps the number, the key and the collector, and leaves the
     * control links alone.
     *
     * Bigger picture:
     * The key identifies the evidence for good, and the collector records who first gathered it, so an edit changes
     * neither. The control links are replaced by the service against the organization's own controls, so the mapper
     * must not touch them. The version in the request is only checked by the validator; Hibernate alone bumps the
     * stored one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void updateEntity_newFields_replaceTheTextsAndKeepNumberKeyAndCollector() {
        User collector = user("Grace", "Hopper");
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).number(2).key("KEVD-02")
                .title("Old").description("Old text").type(ComplianceEvidenceType.FILE)
                .collectedAt(LocalDate.of(2026, 11, 1)).collectedById(collector.getId()).version(2).build();

        evidenceMapper.updateEntity(evidence, new ComplianceEvidenceUpdateRequest(" New ", " ",
                ComplianceEvidenceType.FILE, null, null, null, LocalDate.of(2026, 12, 1), null,
                List.of(UUID.randomUUID()), 7L));

        assertThat(evidence.getTitle()).isEqualTo("New");
        assertThat(evidence.getDescription()).isNull();
        assertThat(evidence.getCollectedAt()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(evidence.getValidUntil()).isNull();
        assertThat(evidence.getNumber()).isEqualTo(2);
        assertThat(evidence.getKey()).isEqualTo("KEVD-02");
        assertThat(evidence.getCollectedById()).isEqualTo(collector.getId());
        assertThat(evidence.getControls()).isEmpty();
        assertThat(evidence.getVersion()).isEqualTo(2L);
    }

    /**
     * Purpose:
     * Checks that the detail response carries the id and name of the last editor and the version.
     *
     * Bigger picture:
     * Auditors see who last changed a piece of evidence next to who collected it, and the edit screen sends the
     * version back with its update.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toDetailResponse_savedEditor_carriesTheEditorFieldsAndTheVersion() {
        User editor = user("Ada", "Lovelace");
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).type(ComplianceEvidenceType.FILE)
                .updatedById(editor.getId()).version(5).build();
        ComplianceEvidenceListResponse row = evidenceMapper.toListResponse(evidence, null, editor, null, null, null,
                List.of());

        ComplianceEvidenceDetailResponse response = evidenceMapper.toDetailResponse(row, evidence);

        assertThat(response.updatedById()).isEqualTo(editor.getId());
        assertThat(response.updatedByFirstName()).isEqualTo("Ada");
        assertThat(response.updatedByLastName()).isEqualTo("Lovelace");
        assertThat(response.collectedById()).isNull();
        assertThat(response.controlIds()).isEmpty();
        assertThat(response.version()).isEqualTo(5L);
    }

    /**
     * Purpose:
     * Checks that the detail response carries the IDs of the evidence's stored control links, sorted by text.
     *
     * Bigger picture:
     * The edit screen sends the list back unchanged as the full control set of the update, so it must hold every
     * stored link in a stable order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toDetailResponse_storedControls_carriesSortedControlIds() {
        UUID low = UUID.fromString("00000000-0000-4000-8000-000000000001");
        UUID high = UUID.fromString("ffffffff-0000-4000-8000-000000000001");
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).type(ComplianceEvidenceType.FILE)
                .build();
        evidence.getControls().add(ComplianceControl.builder().id(high).build());
        evidence.getControls().add(ComplianceControl.builder().id(low).build());

        ComplianceEvidenceDetailResponse response = evidenceMapper.toDetailResponse(
                evidenceMapper.toListResponse(evidence, null, null, null, null, null, List.of()), evidence);

        assertThat(response.controlIds()).containsExactly(low, high);
    }

    /**
     * Purpose:
     * Checks that a PULL_REQUEST item carries the title, number and repository of its pull request, and no fields of
     * the other source types.
     *
     * Bigger picture:
     * The evidence register shows which change proves a control without a second request, and a field of another
     * source type would point the auditor at a source the item does not have.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toListResponse_pullRequest_mapsItsTitleNumberAndRepository() {
        PullRequestShare share = PullRequestShare.builder().id(UUID.randomUUID()).title("Collect audit logs")
                .number(207).repositoryFullName("acme/infrastructure").build();
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).number(3).key("KEVD-03")
                .title("Log shipping").type(ComplianceEvidenceType.PULL_REQUEST).pullRequestShareId(share.getId())
                .collectedAt(LocalDate.of(2026, 12, 1)).build();

        ComplianceEvidenceListResponse response = evidenceMapper.toListResponse(evidence, null, null, share, null,
                null, List.of());

        assertThat(response.pullRequestId()).isEqualTo(share.getId());
        assertThat(response.pullRequestTitle()).isEqualTo("Collect audit logs");
        assertThat(response.pullRequestNumber()).isEqualTo(207);
        assertThat(response.pullRequestRepository()).isEqualTo("acme/infrastructure");
        assertThat(response.ticketKey()).isNull();
        assertThat(response.backupRunName()).isNull();
    }

    /**
     * Purpose:
     * Checks that a BACKUP_RUN item carries the name and completion time of its backup run, and no fields of the
     * other source types.
     *
     * Bigger picture:
     * A backup run proves a backup control only for the moment it completed, so the register shows when, next to the
     * run's name at its provider.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void toListResponse_backupRun_mapsItsNameAndCompletion() {
        Instant completedAt = Instant.parse("2026-12-05T02:00:00Z");
        BackupRun run = BackupRun.builder().id(UUID.randomUUID()).externalName("vm-prod-01-2026-12-05")
                .completedAt(completedAt).build();
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).number(4).key("KEVD-04")
                .title("Nightly backup").type(ComplianceEvidenceType.BACKUP_RUN).backupRunId(run.getId())
                .collectedAt(LocalDate.of(2026, 12, 5)).build();

        ComplianceEvidenceListResponse response = evidenceMapper.toListResponse(evidence, null, null, null, null,
                run, List.of());

        assertThat(response.backupRunId()).isEqualTo(run.getId());
        assertThat(response.backupRunName()).isEqualTo("vm-prod-01-2026-12-05");
        assertThat(response.backupRunCompletedAt()).isEqualTo(completedAt);
        assertThat(response.pullRequestTitle()).isNull();
        assertThat(response.ticketTitle()).isNull();
    }
}
