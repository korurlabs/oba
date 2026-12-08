package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.CompliancePlaybookConstant;
import com.korur.oba.apps.kazan.compliance.dto.embedded.CompliancePlaybookStep;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * One playbook of an organization, known by a key such as KPBK-07: an ordered list of
 * steps an agent performs, each with its instructions, an optional shell command and
 * the outcome that passes it.
 *
 * Bigger picture:
 * A drill rehearses a playbook against a risk, and a vulnerability may name the
 * playbook that answers it. Number and key come from the organization's playbook
 * key sequence and prefix ({@code KeySequenceKind.PLAYBOOK}), as for risks, and stay unique within
 * the organization with deleted rows included, so neither is ever handed out twice.
 * The steps are a JSONB list, not a child table: a drill run copies them at Start, so a
 * later edit never changes a run, and a playbook has no step history of its own.
 * A playbook is soft deleted, as a {@link ComplianceRisk} is, and a delete is refused
 * while a drill or a vulnerability still names it.
 *
 * The version is Hibernate's optimistic lock. Every update names the version it read,
 * and the write is refused with 409 when the stored version differs, so two admins who
 * edit the same playbook cannot overwrite each other unseen.
 *
 * The members who created and last saved the playbook are plain user ids, not
 * relations, as on {@link ComplianceRisk}; the foreign keys clear an id when its user is
 * deleted.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Entity
@Table(name = "compliance_playbooks", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class CompliancePlaybook extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    // Organization that owns the playbook, set once from the request's checked organization.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Number within the organization from its playbook counter; never reused, deleted rows included.
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    // Prefix, hyphen and number with at least two digits (KPBK-07), fixed at creation.
    @Column(name = "key", length = CompliancePlaybookConstant.KEY_MAX_LENGTH, nullable = false, updatable = false)
    private String key;

    // Short name of the playbook; the database refuses a blank one.
    @Column(name = "title", length = CompliancePlaybookConstant.TITLE_MAX_LENGTH, nullable = false)
    private String title;

    // Markdown: purpose, scope and preconditions of the playbook.
    @Column(name = "description", length = CompliancePlaybookConstant.DESCRIPTION_MAX_LENGTH, nullable = true)
    private String description;

    // The steps in the order the agent works them; 1 to 50, the database refuses an empty list.
    @Builder.Default
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "steps", columnDefinition = "jsonb", nullable = false)
    private List<CompliancePlaybookStep> steps = new ArrayList<>();

    // Member who created the playbook, as a plain user id; null once that user is deleted.
    @Column(name = "created_by_id", nullable = true, updatable = false)
    private UUID createdById;

    // Member who last saved the playbook, as a plain user id; null once that user is deleted.
    @Column(name = "updated_by_id", nullable = true)
    private UUID updatedById;

    // Optimistic locking counter, bumped by every write, so a client that edits an older version is refused instead
    // of overwriting a newer change.
    @Version
    @Column(name = "version", nullable = false)
    private long version;
}
