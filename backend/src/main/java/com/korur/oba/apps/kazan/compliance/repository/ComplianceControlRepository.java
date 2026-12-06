package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party
import jakarta.persistence.LockModeType;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRequirementControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;

/**
 * Purpose:
 * Reads and writes the organization's {@link ComplianceControl}s, and reads their
 * links to the requirements of the frameworks.
 *
 * Bigger picture:
 * Every lookup takes the organization of the request, so a control of another
 * organization reads as absent. The list of the controls API goes through
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceControlSpecification}
 * with the same order. The list queries sort in the database: category is a
 * PostgreSQL enum, which sorts in declaration order, and an ascending sort puts null,
 * the uncategorized controls, last. A control owns its links to the assets it
 * protects; the asset side reads them through the queries here. Checks run through
 * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@Repository
public interface ComplianceControlRepository
        extends JpaRepository<ComplianceControl, UUID>, JpaSpecificationExecutor<ComplianceControl> {

    /**
     * Purpose:
     * Finds a control of the organization by ID.
     *
     * Bigger picture:
     * The organization in the lookup makes a control of another organization read as
     * absent, so callers answer not found instead of leaking its existence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param id ID of the control
     * @param organizationId ID of the organization of the request
     * @return the control, or empty when the organization has no such control
     */
    Optional<ComplianceControl> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Loads a control of the organization with a row lock held until the transaction
     * ends.
     *
     * Bigger picture:
     * Two replaces of the same control's requirement links then run one after the
     * other, so neither works from a link set the other is changing. Called through
     * {@link com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator#ensureControlExistsForUpdate}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param id ID of the control
     * @param organizationId ID of the organization of the request
     * @return the locked control, or empty when the organization has no such control
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ComplianceControl c WHERE c.id = :id AND c.organizationId = :organizationId")
    Optional<ComplianceControl> findByIdAndOrganizationIdForUpdate(@Param("id") UUID id,
                                                                  @Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Reads the links of the organization's controls to these requirements, together
     * with the key, name and outcome of each linked control, ordered by control number.
     *
     * Bigger picture:
     * One query for a whole requirement list, so the Statement of Applicability shows
     * linked controls and derives each status without a query per row. Each entry is a
     * {@link ComplianceRequirementControlLinkProjection}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId ID of the organization
     * @param requirementIds IDs of the requirements
     * @return one entry per link
     */
    @Query("""
            SELECT r.id AS requirementId, c.id AS controlId, c.key AS controlKey, c.name AS controlName,
                c.outcome AS outcome
            FROM ComplianceControl c
            JOIN c.requirements r
            WHERE c.organizationId = :organizationId AND r.id IN :requirementIds
            ORDER BY c.number ASC
            """)
    List<ComplianceRequirementControlLinkProjection> findRequirementLinks(
            @Param("organizationId") UUID organizationId, @Param("requirementIds") Collection<UUID> requirementIds);

    /**
     * Purpose:
     * Finds all controls of the organization in display order: category, then number.
     *
     * Bigger picture:
     * The number is unique within the organization, so the order is total and the
     * score and its breakdown always list the controls the same way.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId ID of the organization
     * @return the organization's controls
     */
    List<ComplianceControl> findByOrganizationIdOrderByCategoryAscNumberAsc(UUID organizationId);

    /**
     * Purpose:
     * Checks whether the organization already has a control with this name.
     *
     * Bigger picture:
     * Backs the unique name rule of a create, checked before the insert.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId ID of the organization
     * @param name name to look for
     * @return true when the name is taken
     */
    boolean existsByOrganizationIdAndName(UUID organizationId, String name);

    /**
     * Purpose:
     * Checks whether another control of the organization has this name.
     *
     * Bigger picture:
     * Backs the unique name rule of an edit, leaving the edited control itself out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId ID of the organization
     * @param name name to look for
     * @param id ID of the control being edited, which is left out
     * @return true when another control has the name
     */
    boolean existsByOrganizationIdAndNameAndIdNot(UUID organizationId, String name, UUID id);

    /**
     * Purpose:
     * Finds the organization's controls linked to an asset.
     *
     * Bigger picture:
     * Lets the asset side reach the controls that protect it, since the control owns
     * the link.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId ID of the organization of the request
     * @param assetId        ID of the asset
     * @return the controls linked to the asset
     */
    List<ComplianceControl> findByOrganizationIdAndAssets_Id(UUID organizationId, UUID assetId);

    /**
     * Purpose:
     * Finds the organization's controls among these IDs, by control number.
     *
     * Bigger picture:
     * Lets a replace of evidence links tell which IDs are no control of the
     * organization, so evidence never proves a foreign or deleted control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId ID of the organization of the request
     * @param ids            IDs of the controls
     * @return the controls found, by number
     */
    List<ComplianceControl> findByOrganizationIdAndIdInOrderByNumberAsc(UUID organizationId, Collection<UUID> ids);

    /**
     * Purpose:
     * Reads the control links of these assets with the control's fields, in one query,
     * ordered by control number.
     *
     * Bigger picture:
     * Feeds the controls of every asset of an asset list page at once, instead of one
     * lazy load per asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId ID of the organization of the request
     * @param assetIds       IDs of the assets
     * @return one entry per link, owned by the asset
     */
    @Query("""
            SELECT a.id AS ownerId, c.id AS controlId, c.key AS controlKey, c.name AS controlName,
                c.outcome AS outcome
            FROM ComplianceControl c
            JOIN c.assets a
            WHERE c.organizationId = :organizationId AND a.organizationId = :organizationId AND a.id IN :assetIds
            ORDER BY c.number ASC
            """)
    List<ComplianceControlLinkProjection> findAssetLinksByAssetIds(@Param("organizationId") UUID organizationId,
                                                         @Param("assetIds") Collection<UUID> assetIds);

    /**
     * Purpose:
     * Reads the IDs of the assets a control of the organization is linked to.
     *
     * Bigger picture:
     * The asset's organization is part of the filter, so an asset of another
     * organization is left out even if a link to it existed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId ID of the organization of the request
     * @param controlId      ID of the control
     * @return the linked asset IDs
     */
    @Query("""
            SELECT a.id FROM ComplianceControl c
            JOIN c.assets a
            WHERE c.organizationId = :organizationId AND a.organizationId = :organizationId AND c.id = :controlId
            """)
    List<UUID> findAssetIds(@Param("organizationId") UUID organizationId, @Param("controlId") UUID controlId);
}
