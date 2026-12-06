package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;

/**
 * Repository interface for {@link ComplianceAsset} entity database operations.
 *
 * Every lookup takes the organization of the request, so an asset of another
 * organization reads as absent. The list of the assets API goes through
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceAssetSpecification}.
 */
@Repository
public interface ComplianceAssetRepository
        extends JpaRepository<ComplianceAsset, UUID>, JpaSpecificationExecutor<ComplianceAsset> {

    /**
     * Finds an asset of the organization by ID.
     *
     * @param id             ID of the asset
     * @param organizationId ID of the organization of the request
     * @return the asset, or empty when the organization has no such asset
     */
    Optional<ComplianceAsset> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Finds the assets of the organization among these IDs, so the IDs of another
     * organization or of no asset are the ones missing from the result.
     *
     * @param organizationId ID of the organization of the request
     * @param ids            IDs of the assets
     * @return the organization's assets among the IDs, by number
     */
    List<ComplianceAsset> findByOrganizationIdAndIdInOrderByNumberAsc(UUID organizationId, Collection<UUID> ids);
}
