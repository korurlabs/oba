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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.shrine.identity.entity.User;

/**
 * What the evidence mapper stores and builds: a stripped title, a blank description as
 * none, the source, the collector and the fields only the service may set left unset,
 * and the source with its display fields, collector, editor and controls in the
 * response.
 */
class ComplianceEvidenceMapperUnitTest {

    private final ComplianceEvidenceMapper evidenceMapper = new ComplianceEvidenceMapperImpl();

    private static User user(String firstName, String lastName) {
        User user = User.builder().id(UUID.randomUUID()).build();
        user.getProfile().setFirstName(firstName);
        user.getProfile().setLastName(lastName);
        return user;
    }

    @Test
    void toEntity_paddedTitleAndBlankDescription_stripsAndClearsAndLeavesTheSourceToTheService() {
        ComplianceEvidence evidence = evidenceMapper.toEntity(new ComplianceEvidenceRequest("  Restore test  ", "  ",
                ComplianceEvidenceType.TICKET, null, UUID.randomUUID(), null, LocalDate.of(2026, 12, 1),
                LocalDate.of(2027, 12, 1)));

        assertThat(evidence.getTitle()).isEqualTo("Restore test");
        assertThat(evidence.getDescription()).isNull();
        assertThat(evidence.getType()).isEqualTo(ComplianceEvidenceType.TICKET);
        assertThat(evidence.getTicket()).isNull();
        assertThat(evidence.getCollectedAt()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(evidence.getValidUntil()).isEqualTo(LocalDate.of(2027, 12, 1));
        assertThat(evidence.getOrganizationId()).isNull();
        assertThat(evidence.getNumber()).isZero();
        assertThat(evidence.getKey()).isNull();
        assertThat(evidence.getCollectedBy()).isNull();
        assertThat(evidence.getControls()).isEmpty();
    }

    @Test
    void toResponse_sourceUsersAndControls_mapsThemAll() {
        UUID controlId = UUID.randomUUID();
        Ticket ticket = Ticket.builder().id(UUID.randomUUID()).key("OPS-42").title("Quarterly restore test").build();
        User collector = user("Grace", "Hopper");
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).number(2).key("BW-02")
                .title("Restore test").type(ComplianceEvidenceType.TICKET).ticket(ticket)
                .collectedAt(LocalDate.of(2026, 12, 1)).collectedBy(collector).build();
        ComplianceControlLinkProjection link = mock(ComplianceControlLinkProjection.class);
        when(link.getControlId()).thenReturn(controlId);
        when(link.getControlKey()).thenReturn("KCTL-04");
        when(link.getControlName()).thenReturn("Backups");
        when(link.getOutcome()).thenReturn(ComplianceControlOutcome.PASS);

        ComplianceEvidenceResponse response = evidenceMapper.toResponse(evidence, List.of(link));

        assertThat(response.key()).isEqualTo("BW-02");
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

    @Test
    void updateEntity_newFields_replaceTheTextsAndKeepNumberKeyAndCollector() {
        User collector = user("Grace", "Hopper");
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).number(2).key("BW-02")
                .title("Old").description("Old text").type(ComplianceEvidenceType.FILE)
                .collectedAt(LocalDate.of(2026, 11, 1)).collectedBy(collector).build();

        evidenceMapper.updateEntity(evidence, new ComplianceEvidenceRequest(" New ", " ", ComplianceEvidenceType.FILE,
                null, null, null, LocalDate.of(2026, 12, 1), null));

        assertThat(evidence.getTitle()).isEqualTo("New");
        assertThat(evidence.getDescription()).isNull();
        assertThat(evidence.getCollectedAt()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(evidence.getValidUntil()).isNull();
        assertThat(evidence.getNumber()).isEqualTo(2);
        assertThat(evidence.getKey()).isEqualTo("BW-02");
        assertThat(evidence.getCollectedBy()).isSameAs(collector);
    }

    @Test
    void toResponse_savedEditor_carriesTheEditorFields() {
        User editor = user("Ada", "Lovelace");
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).type(ComplianceEvidenceType.FILE)
                .updatedBy(editor).build();

        ComplianceEvidenceResponse response = evidenceMapper.toResponse(evidence, List.of());

        assertThat(response.updatedById()).isEqualTo(editor.getId());
        assertThat(response.updatedByFirstName()).isEqualTo("Ada");
        assertThat(response.updatedByLastName()).isEqualTo("Lovelace");
        assertThat(response.collectedById()).isNull();
    }

    @Test
    void toResponse_pullRequest_mapsItsTitleNumberAndRepository() {
        PullRequestShare share = PullRequestShare.builder().id(UUID.randomUUID()).title("Collect audit logs")
                .number(207).repositoryFullName("acme/infrastructure").build();
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).number(3).key("BW-03")
                .title("Log shipping").type(ComplianceEvidenceType.PULL_REQUEST).pullRequest(share)
                .collectedAt(LocalDate.of(2026, 12, 1)).build();

        ComplianceEvidenceResponse response = evidenceMapper.toResponse(evidence, List.of());

        assertThat(response.pullRequestId()).isEqualTo(share.getId());
        assertThat(response.pullRequestTitle()).isEqualTo("Collect audit logs");
        assertThat(response.pullRequestNumber()).isEqualTo(207);
        assertThat(response.pullRequestRepository()).isEqualTo("acme/infrastructure");
        assertThat(response.ticketKey()).isNull();
        assertThat(response.backupRunName()).isNull();
    }

    @Test
    void toResponse_backupRun_mapsItsNameAndCompletion() {
        Instant completedAt = Instant.parse("2026-12-05T02:00:00Z");
        BackupRun run = BackupRun.builder().id(UUID.randomUUID()).externalName("vm-prod-01-2026-12-05")
                .completedAt(completedAt).build();
        ComplianceEvidence evidence = ComplianceEvidence.builder().id(UUID.randomUUID()).number(4).key("BW-04")
                .title("Nightly backup").type(ComplianceEvidenceType.BACKUP_RUN).backupRun(run)
                .collectedAt(LocalDate.of(2026, 12, 5)).build();

        ComplianceEvidenceResponse response = evidenceMapper.toResponse(evidence, List.of());

        assertThat(response.backupRunId()).isEqualTo(run.getId());
        assertThat(response.backupRunName()).isEqualTo("vm-prod-01-2026-12-05");
        assertThat(response.backupRunCompletedAt()).isEqualTo(completedAt);
        assertThat(response.pullRequestTitle()).isNull();
        assertThat(response.ticketTitle()).isNull();
    }
}
