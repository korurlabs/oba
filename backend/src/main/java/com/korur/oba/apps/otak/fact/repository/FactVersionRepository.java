package com.korur.oba.apps.otak.fact.repository;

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
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;

/**
 * Purpose:
 * Stores each {@link FactVersion}. Every method declared here is scoped to the organization id it takes.
 *
 * Bigger picture:
 * The loads take no lock. A write that depends on the status of a version locks its fact through {@link FactRepository}
 * before it loads the version, because Hibernate does not refresh one it already holds.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Repository
public interface FactVersionRepository extends JpaRepository<FactVersion, UUID>, JpaSpecificationExecutor<FactVersion> {

    /**
     * Finds one version within an organization.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param id             the identifier of the version
     * @param organizationId the organization that owns the version
     * @return the version, or empty when the organization has no version with the id
     */
    Optional<FactVersion> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Finds the proposed or approved version of a fact: a unique index allows one of each. {@link FactStatus#RETIRED}
     * can match several and then throws {@link org.springframework.dao.IncorrectResultSizeDataAccessException}.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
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

    /**
     * Finds all versions of several facts in one query, in every status, so a list of facts does not read the versions
     * of each fact separately. The organization is checked on the versions too, so the ids alone never give access.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     * @param organizationId the organization that owns the facts
     * @param factIds        the identifiers of the facts, not empty
     * @return the versions, highest version number first; versions of different facts are mixed
     */
    @Query("""
            SELECT v FROM FactVersion v
            WHERE v.organizationId = :organizationId
              AND v.fact.id IN :factIds
            ORDER BY v.versionNumber DESC
            """)
    List<FactVersion> findByOrganizationIdAndFactIdIn(@Param("organizationId") UUID organizationId,
                                                      @Param("factIds") Collection<UUID> factIds);
}
