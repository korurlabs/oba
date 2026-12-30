package com.korur.oba.apps.skills.pack.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.pack.entity.Pack;

/**
 * Reads and writes {@link Pack} rows, always within one organization. A lookup by id also finds a
 * deleted pack, which history reads need; the list, the name lookups and the child walk see only
 * packs that are not deleted.
 */
@Repository
public interface PackRepository extends JpaRepository<Pack, UUID>, JpaSpecificationExecutor<Pack> {

    Optional<Pack> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<Pack> findByOrganizationIdAndDeletedAtIsNullOrderByNameAsc(UUID organizationId);

    /**
     * Reads the ids of the organization's required packs without loading the packs, so a caller
     * that locks them afterwards reads each pack fresh under its lock rather than an instance the
     * persistence context kept from before.
     *
     * @param organizationId the organization
     * @return the pack ids, ordered by pack name
     */
    @Query("SELECT p.id FROM Pack p WHERE p.organizationId = :organizationId AND p.required = true ORDER BY p.name ASC")
    List<UUID> findRequiredIdsByOrganizationId(@Param("organizationId") UUID organizationId);

    List<Pack> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    List<Pack> findByOrganizationIdAndParentPackIdInAndDeletedAtIsNull(UUID organizationId, Collection<UUID> parentPackIds);

    long countByOrganizationId(UUID organizationId);

    Optional<Pack> findByOrganizationIdAndNameAndDeletedAtIsNull(UUID organizationId, String name);

    boolean existsByOrganizationIdAndNameAndDeletedAtIsNull(UUID organizationId, String name);
}
