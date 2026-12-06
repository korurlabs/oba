package com.korur.oba.apps.kazan.compliance.entity;

// 1. Framework-level

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Entity representing one asset in an organization's inventory, known by a key
 * such as KAST-03.
 *
 * The criticality is not stored: it is the median of confidentiality, integrity and
 * availability, derived on every read by the asset criticality calculator.
 * Number and key come from the organization's asset counter and prefix in
 * {@link ComplianceSetting}, as for controls, so a deleted asset's number is never
 * handed out again. An asset no longer in use is retired with a reason rather than
 * deleted, and one that a risk links to cannot be deleted. Deleting an asset removes
 * the row and its control links.
 */
@Entity
@Table(name = "compliance_assets", schema = "kazan")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ComplianceAsset extends BaseEntity {

    // -------------Atts-----------//

    /**
     * Organization that owns the asset, set once on create from the request's
     * checked organization and never from a body.
     */
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    /**
     * Sequential number within the organization, from its asset counter; never reused.
     */
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    /**
     * Key as prefix, hyphen and number with at least two digits (KAST-03), fixed at creation.
     */
    @Column(name = "key", length = ComplianceAssetConstant.KEY_MAX_LENGTH, nullable = false, updatable = false)
    private String key;

    @Column(name = "name", length = ComplianceAssetConstant.NAME_MAX_LENGTH, nullable = false)
    private String name;

    // A role, never a person, so the inventory stays valid when someone changes role.
    @Column(name = "owner_role", length = ComplianceAssetConstant.OWNER_ROLE_MAX_LENGTH, nullable = false)
    private String ownerRole;

    @Column(name = "location", length = ComplianceAssetConstant.LOCATION_MAX_LENGTH, nullable = true)
    private String location;

    // Markdown.
    @Column(name = "description", length = ComplianceAssetConstant.DESCRIPTION_MAX_LENGTH, nullable = true)
    private String description;

    // Set exactly when the asset is retired; the database checks it.
    @Column(name = "retirement_reason", length = ComplianceAssetConstant.RETIREMENT_REASON_MAX_LENGTH, nullable = true)
    private String retirementReason;

    // -------------Enums-----------//

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "category", nullable = false)
    private ComplianceAssetCategory category;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "confidentiality", nullable = false)
    private ComplianceAssetLevel confidentiality;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "integrity", nullable = false)
    private ComplianceAssetLevel integrity;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "availability", nullable = false)
    private ComplianceAssetLevel availability;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private ComplianceAssetStatus status = ComplianceAssetStatus.ACTIVE;

    // -------------Relations-----------//

    /**
     * Member who created the asset; null once that user is deleted.
     *
     * No cascade -- user lifecycle is independent of the asset.
     *
     * Fetch: EAGER, as for the other user references in kazan.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "created_by_id", nullable = true, updatable = false)
    private User createdBy;

    /**
     * Member who last saved the asset; null once that user is deleted.
     *
     * No cascade -- user lifecycle is independent of the asset.
     *
     * Fetch: EAGER, as for the other user references in kazan.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "updated_by_id", nullable = true)
    private User updatedBy;
}
