package com.korur.oba.apps.otak.fact.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;

/**
 * Repository interface for {@link FactVersion} entity database operations.
 *
 * Organization scoping: every method declared here takes the organization id, so a version of
 * another organization is not found.
 *
 * The loads take no lock. A write that depends on the status of a version first locks its fact
 * through {@link FactRepository} and loads the version only after that, because Hibernate does not
 * refresh a version it already holds.
 */
@Repository
public interface FactVersionRepository extends JpaRepository<FactVersion, UUID>, JpaSpecificationExecutor<FactVersion> {

    /**
     * Finds one version within an organization.
     *
     * @param id             the identifier of the version
     * @param organizationId the organization that owns the version
     * @return the version, or empty when the organization has no version with the id
     */
    Optional<FactVersion> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Finds the open proposal or the approved version of a fact within an organization.
     *
     * Only for {@link FactStatus#PROPOSED} and {@link FactStatus#APPROVED}, of which a unique index
     * allows one version per fact. A fact can have many {@link FactStatus#RETIRED} versions, and
     * more than one match throws an
     * {@link org.springframework.dao.IncorrectResultSizeDataAccessException}.
     *
     * @param factId         the identifier of the fact
     * @param organizationId the organization that owns the fact
     * @param status         PROPOSED or APPROVED, never RETIRED
     * @return the version, or empty when the fact has none in the status or is not of the organization
     */
    @Query("""
            SELECT v FROM FactVersion v
            WHERE v.fact.id = :factId
              AND v.organizationId = :organizationId
              AND v.status = :status
            """)
    Optional<FactVersion> findByFactIdAndOrganizationIdAndStatus(@Param("factId") UUID factId,
                                                                 @Param("organizationId") UUID organizationId,
                                                                 @Param("status") FactStatus status);
}
