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
 * Repository interface for {@link ComplianceControl} entity database operations.
 *
 * Every lookup takes the organization of the request, so a control of another
 * organization reads as absent. The list of the controls API goes through
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceControlSpecification}
 * with the same order. The list queries sort in the database:
 * category is a PostgreSQL enum, which sorts in declaration order, and an
 * ascending sort puts null, the uncategorized controls, last. A control owns its
 * links to the assets it protects; the asset side reads them through the queries here.
 */
@Repository
public interface ComplianceControlRepository
        extends JpaRepository<ComplianceControl, UUID>, JpaSpecificationExecutor<ComplianceControl> {

    /**
     * Finds a control of the organization by ID.
     *
     * @param id             ID of the control
     * @param organizationId ID of the organization of the request
     * @return the control, or empty when the organization has no such control
     */
    Optional<ComplianceControl> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Loads a control of the organization with a row lock held until the
     * transaction ends, so two replaces of its requirement links run one after
     * the other.
     *
     * @param id             ID of the control
     * @param organizationId ID of the organization of the request
     * @return the locked control, or empty when the organization has no such control
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ComplianceControl c WHERE c.id = :id AND c.organizationId = :organizationId")
    Optional<ComplianceControl> findByIdAndOrganizationIdForUpdate(@Param("id") UUID id,
                                                                  @Param("organizationId") UUID organizationId);

    /**
     * Reads the links of the organization's controls to these requirements together
     * with the key, name and outcome of each linked control, in one query, ordered
     * by control number.
     *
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
     * Finds all controls of the organization in display order: category, then
     * number. The number is unique within the organization, so the order is total.
     *
     * @param organizationId ID of the organization
     * @return the organization's controls
     */
    List<ComplianceControl> findByOrganizationIdOrderByCategoryAscNumberAsc(UUID organizationId);

    /**
     * Checks whether the organization already has a control with this name.
     *
     * @param organizationId ID of the organization
     * @param name           name to look for
     * @return true when the name is taken
     */
    boolean existsByOrganizationIdAndName(UUID organizationId, String name);

    /**
     * Checks whether another control of the organization has this name, for an edit.
     *
     * @param organizationId ID of the organization
     * @param name           name to look for
     * @param id             ID of the control being edited, which is left out
     * @return true when another control has the name
     */
    boolean existsByOrganizationIdAndNameAndIdNot(UUID organizationId, String name, UUID id);

    /**
     * Finds the organization's controls linked to an asset.
     *
     * @param organizationId ID of the organization of the request
     * @param assetId        ID of the asset
     * @return the controls linked to the asset
     */
    List<ComplianceControl> findByOrganizationIdAndAssets_Id(UUID organizationId, UUID assetId);

    /**
     * Finds the organization's controls among these IDs, by control number, so a
     * replace of evidence links can tell which IDs are no control of the organization.
     *
     * @param organizationId ID of the organization of the request
     * @param ids            IDs of the controls
     * @return the controls found, by number
     */
    List<ComplianceControl> findByOrganizationIdAndIdInOrderByNumberAsc(UUID organizationId, Collection<UUID> ids);

    /**
     * Reads the control links of these assets with the control's fields, in one query,
     * ordered by control number.
     *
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
     * Reads the IDs of the assets a control of the organization is linked to. The
     * asset's organization is part of the filter, so an asset of another organization
     * is left out.
     *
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
