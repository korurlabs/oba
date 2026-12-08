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
import org.hibernate.dialect.type.PostgreSQLEnumJdbcType;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.dojo.entity.BaseEntity;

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
 * The version is Hibernate's optimistic lock. Every client write names the version
 * it read, from {@link #getVersion()}, and the write is refused with 409 when the
 * stored version differs, so two admins who edit the same asset cannot overwrite
 * each other unseen.
 *
 * The members who created and last saved the asset are plain user ids, not
 * relations, as in {@link com.korur.oba.apps.kalkan.page.entity.KalkanPage}: the asset
 * domain never walks into the user domain, and a response that shows a name loads the
 * users of a whole page in one call through
 * {@link com.korur.oba.shrine.identity.service.UserQueryService#getUserEntitiesByIds}.
 * The foreign keys stay in the database, which clears an id when its user is deleted.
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

    // Number within the organization, from its asset counter; never reused.
    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    // Key as prefix, hyphen and number with at least two digits (KAST-03), fixed at creation.
    @Column(name = "key", length = ComplianceAssetConstant.KEY_MAX_LENGTH, nullable = false, updatable = false)
    private String key;

    // Name the members know the asset by.
    @Column(name = "name", length = ComplianceAssetConstant.NAME_MAX_LENGTH, nullable = false)
    private String name;

    // A role, never a person, so the inventory stays valid when someone changes role.
    @Column(name = "owner_role", length = ComplianceAssetConstant.OWNER_ROLE_MAX_LENGTH, nullable = false)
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

    // Member who created the asset, as a plain user id; null once that user is deleted, which the foreign key's
    // ON DELETE SET NULL does. The name for a response comes from the user domain's query service.
    @Column(name = "created_by_id", nullable = true, updatable = false)
    private UUID createdById;

    // Member who last saved the asset, as a plain user id; null once that user is deleted. The detail shows this
    // member's name, loaded through the user domain's query service.
    @Column(name = "updated_by_id", nullable = true)
    private UUID updatedById;

    // Optimistic locking counter, bumped by every write of the asset, so a client that edits an older version
    // is refused instead of overwriting a newer change.
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    // -------------Enums-----------//

    // Kind of asset, as the inventory groups it.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "category", nullable = false)
    private ComplianceAssetCategory category;

    // How much harm disclosure of the asset would do; one of the three levels the criticality comes from.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "confidentiality", nullable = false)
    private ComplianceAssetLevel confidentiality;

    // How much harm an unwanted change to the asset would do; one of the three levels.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "integrity", nullable = false)
    private ComplianceAssetLevel integrity;

    // How much harm losing access to the asset would do; one of the three levels.
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "availability", nullable = false)
    private ComplianceAssetLevel availability;

    // A new asset is in use; a retired one stays in the inventory with its reason.
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "status", nullable = false)
    private ComplianceAssetStatus status = ComplianceAssetStatus.ACTIVE;
}
