package com.korur.oba.shrine.document.entity.importrun;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.document.dto.embedded.importrun.DocumentImportReport;
import com.korur.oba.shrine.document.enums.importrun.DocumentImportMode;
import com.korur.oba.shrine.document.enums.importrun.DocumentImportStatus;

/**
 * Purpose:
 * Entity representing one import of the SharePoint library into documents, a row of
 * shrine.document_import_runs, with the report it produced.
 *
 * Bigger picture:
 * A run is kept whatever its outcome, so an administrator can read why a copy stopped. The
 * organization and the starting user are plain ids, so this domain loads no identity entities; the
 * organization foreign key still holds. At most one run per organization is RUNNING, enforced by a
 * partial unique index. Written through
 * {@link com.korur.oba.shrine.document.repository.importrun.DocumentImportRunRepository}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
@Entity
@Table(name = "document_import_runs", schema = "shrine")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder
public class DocumentImportRun extends BaseEntity {

    // -------------Atts-----------//

    // Organization the run imports into, set once on create.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // User who started the run; the folders it creates are created by this user.
    @Column(name = "started_by_id", nullable = false, updatable = false)
    private UUID startedById;

    // When the run left RUNNING; null while it runs.
    @Column(name = "finished_at")
    private Instant finishedAt;

    // The report; null while the run is RUNNING.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "report", columnDefinition = "jsonb")
    private DocumentImportReport report;

    // -------------Enums-----------//

    // What the run does, set once on create.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "mode", nullable = false, updatable = false)
    private DocumentImportMode mode;

    // Lifecycle of the run.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private DocumentImportStatus status;
}
