package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceRequirementControlLink;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControlRequirement;

/**
 * Repository interface for {@link ComplianceControlRequirement} entity database
 * operations.
 *
 * Every method takes the organization of the request, so another organization's
 * links are never read or written.
 */
@Repository
public interface ComplianceControlRequirementRepository
        extends JpaRepository<ComplianceControlRequirement, ComplianceControlRequirement.Id> {

    /**
     * Reads the organization's links to these requirements together with the key,
     * name and outcome of each linked control, in one query, ordered by control number.
     *
     * @param organizationId ID of the organization
     * @param requirementIds IDs of the requirements
     * @return one entry per link
     */
    @Query("""
            SELECT new com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceRequirementControlLink(
                l.requirementId, c.id, c.key, c.name, c.outcome)
            FROM ComplianceControlRequirement l
            JOIN ComplianceControl c ON c.id = l.controlId AND c.organizationId = l.organizationId
            WHERE l.organizationId = :organizationId AND l.requirementId IN :requirementIds
            ORDER BY c.number ASC
            """)
    List<ComplianceRequirementControlLink> findControlLinks(@Param("organizationId") UUID organizationId,
                                                            @Param("requirementIds") Collection<UUID> requirementIds);

    /**
     * Finds the IDs of the requirements of one framework that a control of the
     * organization is linked to.
     *
     * @param organizationId ID of the organization
     * @param controlId      ID of the control
     * @param frameworkId    ID of the framework
     * @return the linked requirement IDs
     */
    @Query("""
            SELECT l.requirementId FROM ComplianceControlRequirement l
            WHERE l.organizationId = :organizationId AND l.controlId = :controlId
            AND l.requirementId IN (SELECT r.id FROM ComplianceRequirement r WHERE r.framework.id = :frameworkId)
            """)
    List<UUID> findRequirementIds(@Param("organizationId") UUID organizationId, @Param("controlId") UUID controlId,
                                  @Param("frameworkId") UUID frameworkId);

    /**
     * Inserts a link unless it exists, so a concurrent replace that added the same
     * link first is not an error and an existing link keeps its created_by.
     *
     * @return 1 when the link was inserted, 0 when it existed
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO kazan.compliance_control_requirements (organization_id, control_id, requirement_id, created_by)
            VALUES (:organizationId, :controlId, :requirementId, :userId)
            ON CONFLICT (control_id, requirement_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("organizationId") UUID organizationId, @Param("controlId") UUID controlId,
                       @Param("requirementId") UUID requirementId, @Param("userId") UUID userId);

    /**
     * Deletes the links of a control of the organization to these requirements.
     *
     * @return the number of links deleted
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            DELETE FROM ComplianceControlRequirement l
            WHERE l.organizationId = :organizationId AND l.controlId = :controlId AND l.requirementId IN :requirementIds
            """)
    int deleteLinks(@Param("organizationId") UUID organizationId, @Param("controlId") UUID controlId,
                    @Param("requirementIds") Collection<UUID> requirementIds);
}
