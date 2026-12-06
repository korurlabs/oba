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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.dojo.entity.BaseEntity;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Represents one asset in an organization's inventory, known by a key such as KAST-03.
 *
 * Bigger picture:
 * Risks are scenarios on assets and controls protect them. The criticality is not
 * stored: it is the median of confidentiality, integrity and availability, derived on
 * every read by
 * {@link com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator}.
 * Number and key come from the organization's asset counter and prefix in
 * {@link ComplianceSetting}, as for controls, so a deleted asset's number is never
 * handed out again. An asset no longer in use is retired with a reason rather than
 * deleted, and one that a risk links to cannot be deleted. Deleting an asset removes
 * the row and its control links.
 *
 * An asset found in Azure or GitHub has a source other than MANUAL and a discovery
 * status; it gets its number, key, owner and C/I/A only when a review puts it IN_SCOPE,
 * so those columns are null until then. The provider columns are refreshed by every
 * sync; the reviewer's columns never are.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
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

    // Organization that owns the asset, set once on create from the checked organization, never from a body.
    @Column(name = "organization_id", nullable = false, updatable = false)
    private UUID organizationId;

    // Number within the organization, from its asset counter, never reused; null for a discovered asset
    // until a review first puts it IN_SCOPE, never changed after.
    @Column(name = "number", nullable = true)
    private Integer number;

    // Key as prefix, hyphen and number with at least two digits (KAST-03), fixed at creation or at the
    // first IN_SCOPE review of a discovered asset, and kept after that.
    @Column(name = "key", length = ComplianceAssetConstant.KEY_MAX_LENGTH, nullable = true)
    private String key;

    // Name the members know the asset by.
    @Column(name = "name", length = ComplianceAssetConstant.NAME_MAX_LENGTH, nullable = false)
    private String name;

    // A role, never a person, so the inventory stays valid when someone changes role.
    @Column(name = "owner_role", length = ComplianceAssetConstant.OWNER_ROLE_MAX_LENGTH, nullable = true)
    private String ownerRole;

    // Where the asset lives, such as a cloud region or an office; optional.
    @Column(name = "location", length = ComplianceAssetConstant.LOCATION_MAX_LENGTH, nullable = true)
    private String location;

    // Optional detail in Markdown.
    @Column(name = "description", length = ComplianceAssetConstant.DESCRIPTION_MAX_LENGTH, nullable = true)
    private String description;

    // Set exactly when the asset is retired; the database checks it.
    @Column(name = "retirement_reason", length = ComplianceAssetConstant.RETIREMENT_REASON_MAX_LENGTH, nullable = true)
    private String retirementReason;

    // --- Discovery: provider columns, refreshed by every sync ---

    /**
     * The provider's stable id: an Azure resource id lower-cased, a subscription as
     * /subscriptions/{id}, or GitHub's numeric id as text. Null exactly for a MANUAL asset.
     */
    @Column(name = "external_id", length = ComplianceDiscoveryConstant.EXTERNAL_ID_MAX_LENGTH, nullable = true,
            updatable = false)
    private String externalId;

    // The provider's name, such as sensey-prod-aks or korurlabs/oba.
    @Column(name = "resource_name", length = ComplianceDiscoveryConstant.RESOURCE_NAME_MAX_LENGTH, nullable = true)
    private String resourceName;

    @Column(name = "subscription_id", nullable = true)
    private UUID subscriptionId;

    // As Azure spells it.
    @Column(name = "resource_group", length = ComplianceDiscoveryConstant.RESOURCE_GROUP_MAX_LENGTH, nullable = true)
    private String resourceGroup;

    @Column(name = "region", length = ComplianceDiscoveryConstant.REGION_MAX_LENGTH, nullable = true)
    private String region;

    // Azure tags, or GitHub topics as keys with empty values.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "tags", columnDefinition = "jsonb", nullable = true)
    private Map<String, String> tags;

    // Short display text, such as "private" or "public · archived".
    @Column(name = "detail", length = ComplianceDiscoveryConstant.DETAIL_MAX_LENGTH, nullable = true)
    private String detail;

    @Column(name = "first_seen_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true,
            updatable = false)
    private Instant firstSeenAt;

    @Column(name = "last_seen_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant lastSeenAt;

    // --- Discovery: review columns, never written by a sync ---

    // Not blank exactly when IGNORED; the database checks it.
    @Column(name = "review_note", length = ComplianceDiscoveryConstant.REVIEW_NOTE_MAX_LENGTH, nullable = true)
    private String reviewNote;

    @Column(name = "reviewed_at", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant reviewedAt;

    // -------------Enums-----------//

    // Where the asset comes from; MANUAL for one a member registered, fixed at creation.
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "source", nullable = false, updatable = false)
    private ComplianceAssetSource source = ComplianceAssetSource.MANUAL;

    // Review state of a discovered asset; null exactly for a MANUAL asset.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "discovery_status", nullable = true)
    private ComplianceAssetDiscoveryStatus discoveryStatus;

    // Kind of provider object; null exactly for a MANUAL asset.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "resource_type", nullable = true, updatable = false)
    private ComplianceAssetResourceType resourceType;

    // Kind of asset, as the inventory groups it.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "category", nullable = false)
    private ComplianceAssetCategory category;

    // How much harm disclosure of the asset would do; one of the three levels the criticality comes from.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "confidentiality", nullable = true)
    private ComplianceAssetLevel confidentiality;

    // How much harm an unwanted change to the asset would do; one of the three levels.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "integrity", nullable = true)
    private ComplianceAssetLevel integrity;

    // How much harm losing access to the asset would do; one of the three levels.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "availability", nullable = true)
    private ComplianceAssetLevel availability;

    // A new asset is in use; a retired one stays in the inventory with its reason.
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private ComplianceAssetStatus status = ComplianceAssetStatus.ACTIVE;

    // -------------Relations-----------//

    // Member who created the asset; null once that user is deleted. No cascade: user lifecycle is independent.
    // Fetch EAGER, as for the other user references in kazan.
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "created_by_id", nullable = true, updatable = false)
    private User createdBy;

    // Member who last saved the asset; null once that user is deleted. No cascade: user lifecycle is independent.
    // Fetch EAGER, as for the other user references in kazan.
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "updated_by_id", nullable = true)
    private User updatedBy;

    /**
     * The keyed asset this discovered asset is part of; set exactly when LINKED. One level:
     * a parent is never LINKED itself. The database references it together with the
     * organization, so a part never crosses organizations.
     *
     * No cascade -- the parent's lifecycle is its own.
     *
     * Fetch: EAGER, as for the other references in kazan.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "part_of_asset_id", nullable = true)
    private ComplianceAsset partOf;

    /**
     * Admin who last reviewed the discovered asset; null before a review, after going back
     * to NEW, and once that user is deleted.
     *
     * No cascade -- user lifecycle is independent of the asset.
     *
     * Fetch: EAGER, as for the other user references in kazan.
     */
    @ManyToOne(fetch = FetchType.EAGER, optional = true)
    @JoinColumn(name = "reviewed_by_id", nullable = true)
    private User reviewedBy;
}
