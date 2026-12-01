package com.korur.oba.apps.kaya.agentwork.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentWorkflowVersion;

/**
 * Repository interface for AgentWorkflowVersion entity database operations.
 */
@Repository
public interface AgentWorkflowVersionRepository extends JpaRepository<AgentWorkflowVersion, UUID> {

    /**
     * Takes a transaction-scoped advisory lock on the key, so the publishes of one workflow of one organization
     * run one after another: each reads the highest version number only after the one before it committed, and
     * two publishes never pick the same number or leave two versions active.
     *
     * @param lockKey the key of the workflow: the prefix, the organization and the name
     * @return always 1
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))) AS publish_lock",
            nativeQuery = true)
    long lockPublishes(@Param("lockKey") String lockKey);

    /**
     * Returns the highest version number of the organization's workflow, or 0 before its first publish.
     */
    @Query("""
            SELECT COALESCE(MAX(v.versionNumber), 0) FROM AgentWorkflowVersion v
            WHERE v.organizationId = :organizationId AND v.name = :name
            """)
    int findMaxVersionNumber(@Param("organizationId") UUID organizationId, @Param("name") String name);

    /**
     * Clears the active flag of the organization's workflow, so the version published next can take it without
     * meeting the one-active-version index.
     *
     * @return the number of versions that were active, 0 or 1
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE AgentWorkflowVersion v SET v.active = false, v.updatedAt = :now
            WHERE v.organizationId = :organizationId AND v.name = :name AND v.active = true
            """)
    int deactivate(@Param("organizationId") UUID organizationId, @Param("name") String name,
                   @Param("now") Instant now);

    /**
     * @param organizationId the organization
     * @param name           the workflow name
     * @return the active version of the organization's workflow, or empty before its first publish
     */
    Optional<AgentWorkflowVersion> findByOrganizationIdAndNameAndActiveTrue(UUID organizationId, String name);

    /**
     * @param organizationId the organization
     * @return the active version of each workflow of the organization, ordered by name
     */
    List<AgentWorkflowVersion> findAllByOrganizationIdAndActiveTrueOrderByNameAsc(UUID organizationId);

    /**
     * @param id             the version
     * @param organizationId the organization
     * @return the version of the organization, active or not
     */
    Optional<AgentWorkflowVersion> findByIdAndOrganizationId(UUID id, UUID organizationId);
}
