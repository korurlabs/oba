package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * Purpose:
 * Represents one security control of an organization, known by a key such as
 * KCTL-23, and the requirements of the frameworks it serves.
 *
 * Bigger picture:
 * Weight, category and outcome feed the organization's {@link ComplianceScore};
 * the status is workflow only and never enters the score. The name is unique
 * within the organization, which a unique constraint enforces. A deleted control
 * has no history worth keeping, so rows are deleted outright: the score
 * history in {@link ComplianceScoreSnapshot} keeps no link to a control.
 *
 * The number comes from the organization's counter in {@link com.korur.oba.apps.kazan.keysequence.entity.KeySequence},
 * and the key is the prefix in force at creation plus that number, so a later
 * prefix change leaves existing keys as they are. Number and key are unique within
 * the organization, and the counter only goes up, so a deleted control's number is
 * never handed out again.
 *
 * The requirement links are unidirectional: a requirement is global seed data and
 * never navigates to the controls of an organization. They have no cascade, since
 * requirements are written by migrations only; deleting the control deletes its
 * join rows.
 *
 * The version is Hibernate's optimistic lock. Every client write names the version
 * it read, and {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator#ensureVersion}
 * refuses an older one, so two admins who edit the same control cannot overwrite
 * each other unseen. A change of the requirement set bumps it too, since the
 * control owns the join rows.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@Entity
@Table(name = "compliance_controls", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceControl extends BaseEntity {

    // -------------Atts-----------//

    // Organization that owns the control, set once on create from the checked organization, never from a body.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Number within the organization, from 1, taken from the organization's counter.
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    // Key as prefix, hyphen and number with at least two digits (KCTL-01), fixed at creation.
    @Column(name = "key", length = 32, nullable = false, updatable = false)
    private String key;

    // Name the members know the control by, unique within the organization.
    @Column(name = "name", length = 255, nullable = false)
    private String name;

    // Optional detail on what the control covers.
    @Column(name = "description", length = 5000, nullable = true)
    private String description;

    // What a passing answer looks like, so whoever performs the control can judge it.
    @Column(name = "expected", length = 5000, nullable = false)
    private String expected;

    // Share of the control in the score, from 1 to 100; the database checks the range.
    @Column(name = "weight", nullable = false)
    private int weight;

    // Optimistic locking counter, bumped by every write of the control or its requirement links, so a client
    // that edits an older version is refused instead of overwriting a newer change.
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    // -------------Enums-----------//

    // Null for an uncategorized control, which counts only towards the overall score.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "category", nullable = true)
    private ComplianceControlCategory category;

    // Result of the last check, which feeds the score; a new control starts as to do.
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "outcome", nullable = false)
    private ComplianceControlOutcome outcome = ComplianceControlOutcome.TODO;

    // Workflow progress of the control, kept out of the score.
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private ComplianceControlStatus status = ComplianceControlStatus.NOT_STARTED;

    // -------------Relations-----------//

    // Requirements the control serves, across frameworks; one control counts for every framework it satisfies.
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "compliance_control_requirements", schema = "kazan",
            joinColumns = @JoinColumn(name = "control_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "requirement_id", nullable = false))
    private Set<ComplianceRequirement> requirements = new HashSet<>();

    // Assets the control protects; unidirectional, since the asset side reads its controls by query.
    // No cascade: an asset is written through its own service; deleting the control deletes the join rows.
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "compliance_control_assets", schema = "kazan",
            joinColumns = @JoinColumn(name = "control_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "asset_id", nullable = false))
    private Set<ComplianceAsset> assets = new HashSet<>();
}
