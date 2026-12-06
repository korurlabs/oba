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
 * Entity representing one security control of an organization, known by a key
 * such as KCTL-23.
 *
 * Weight, category and outcome feed the organization's {@link ComplianceScore};
 * the status is workflow only and never enters the score. The name is unique
 * within the organization, which a unique constraint enforces. A deleted control
 * has no history worth keeping, so rows are deleted outright: the score
 * history in {@link ComplianceScoreSnapshot} keeps no link to a control.
 *
 * The number comes from the organization's counter in {@link ComplianceSetting},
 * and the key is the prefix in force at creation plus that number, so a later
 * prefix change leaves existing keys as they are. Number and key are unique within
 * the organization, and the counter only goes up, so a deleted control's number is
 * never handed out again.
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

    /**
     * Organization that owns the control, set once on create from the request's
     * checked organization and never from a body.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Number within the organization, from 1, taken from the organization's counter.
     */
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    /**
     * Key as prefix, hyphen and number with at least two digits (KCTL-01), fixed at creation.
     */
    @Column(name = "key", length = 32, nullable = false, updatable = false)
    private String key;

    @Column(name = "name", length = 255, nullable = false)
    private String name;

    @Column(name = "description", length = 5000, nullable = true)
    private String description;

    // What a passing answer looks like, so whoever performs the control can judge it.
    @Column(name = "expected", length = 5000, nullable = false)
    private String expected;

    // Share of the control in the score, from 1 to 100; the database checks the range.
    @Column(name = "weight", nullable = false)
    private int weight;

    // -------------Enums-----------//

    // Null for an uncategorized control, which counts only towards the overall score.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "category", nullable = true)
    private ComplianceControlCategory category;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "outcome", nullable = false)
    private ComplianceControlOutcome outcome = ComplianceControlOutcome.TODO;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private ComplianceControlStatus status = ComplianceControlStatus.NOT_STARTED;

    // -------------Relations-----------//

    /**
     * Requirements the control serves, across frameworks. Unidirectional: a
     * requirement is global seed data and never navigates to the controls of an
     * organization. No cascade, since requirements are written by migrations only;
     * deleting the control deletes its join rows.
     */
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "compliance_control_requirements", schema = "kazan",
            joinColumns = @JoinColumn(name = "control_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "requirement_id", nullable = false))
    private Set<ComplianceRequirement> requirements = new HashSet<>();

    /**
     * Assets of the organization the control protects. Unidirectional: the asset
     * side reads its controls through repository queries. No cascade, since an
     * asset is written through its own service; deleting the control deletes its
     * join rows.
     */
    @Builder.Default
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "compliance_control_assets", schema = "kazan",
            joinColumns = @JoinColumn(name = "control_id", nullable = false),
            inverseJoinColumns = @JoinColumn(name = "asset_id", nullable = false))
    private Set<ComplianceAsset> assets = new HashSet<>();
}
