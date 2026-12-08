package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDrillConstant;
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDrillObjective;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDrillType;
import com.korur.oba.dojo.entity.SoftDeleteBaseEntity;

/**
 * Purpose:
 * One drill of an organization, known by a key such as KDRL-03: a scheduled exercise of a realistic scenario that
 * tests the treatment of one risk by working one playbook, with the objectives a run must show, the agent that
 * executes its runs and the person who follows them.
 *
 * Bigger picture:
 * Number and key come from the organization's drill key sequence and prefix ({@code KeySequenceKind.DRILL}), as
 * for risks, and stay unique within the organization with deleted rows included, so neither is ever handed out twice.
 * The risk and playbook are plain IDs whose composite foreign keys keep them in the drill's organization; the
 * delete of a risk or playbook a live drill names is refused by their services, since the soft delete of either
 * never reaches the foreign key. The objectives are a JSONB list, not a child table: a drill run copies them at
 * Start, so a later edit never changes a run. Assignee and reviewer are copied to each run at Start too.
 *
 * The version is Hibernate's optimistic lock. Every update names the version it read, and the write is refused with
 * 409 when the stored version differs, so two admins who edit the same drill cannot overwrite each other unseen.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Entity
@Table(name = "compliance_drills", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceDrill extends SoftDeleteBaseEntity {

    // -------------Atts-----------//

    // Organization that owns the drill, set once from the request's checked organization.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Number within the organization from its drill counter; never reused, deleted rows included.
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    // Prefix, hyphen and number with at least two digits (KDRL-03), fixed at creation.
    @Column(name = "key", length = ComplianceDrillConstant.KEY_MAX_LENGTH, nullable = false, updatable = false)
    private String key;

    // Short name of the drill; the database refuses a blank one.
    @Column(name = "title", length = ComplianceDrillConstant.TITLE_MAX_LENGTH, nullable = false)
    private String title;

    // Markdown: the situation the drill rehearses; the database refuses a blank one.
    @Column(name = "scenario", length = ComplianceDrillConstant.SCENARIO_MAX_LENGTH, nullable = false)
    private String scenario;

    // Risk of the organization whose treatment the drill tests, as a plain ID.
    @Column(name = "risk_id", nullable = false)
    private UUID riskId;

    // Playbook of the organization the drill exercises, as a plain ID.
    @Column(name = "playbook_id", nullable = false)
    private UUID playbookId;

    // What a run must show, each with the control it proves; 1 to 20, the database refuses an empty list.
    @Builder.Default
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "objectives", columnDefinition = "jsonb", nullable = false)
    private List<ComplianceDrillObjective> objectives = new ArrayList<>();

    // Agent user that executes a run, checked as fireable on every write.
    @Column(name = "assignee_id", nullable = false)
    private UUID assigneeId;

    // Person who follows a run and may cancel it, checked as an active member on every write.
    @Column(name = "reviewer_id", nullable = false)
    private UUID reviewerId;

    // Months between two drills, 1 to 36, or null for a one-off drill.
    @Column(name = "interval_months", nullable = true)
    private Integer intervalMonths;

    // Date-only day the next run is due, or null; overdue when before today in UTC.
    @Column(name = "next_due_on", nullable = true)
    private LocalDate nextDueOn;

    // Member who created the drill, as a plain user id; null once that user is deleted.
    @Column(name = "created_by_id", nullable = true, updatable = false)
    private UUID createdById;

    // Member who last saved the drill, as a plain user id; null once that user is deleted.
    @Column(name = "updated_by_id", nullable = true)
    private UUID updatedById;

    // Optimistic locking counter, bumped by every write, so a client that edits an older version is refused instead
    // of overwriting a newer change.
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    // -------------Enums-----------//

    // Kind of exercise the drill is.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "type", nullable = false)
    private ComplianceDrillType type;
}
