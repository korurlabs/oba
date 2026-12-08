package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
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
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Purpose:
 * Reads and writes the organization's evidence, and reads its links to controls.
 *
 * Bigger picture:
 * Every method takes the organization of the request, so evidence of another
 * organization reads as absent. The list of the evidence API, and the evidence of a
 * control, go through
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceEvidenceSpecification}.
 * Evidence owns its links to controls. Evidence is soft deleted: every query here
 * leaves deleted rows out through the Hibernate soft-delete restriction, so the
 * control links of deleted evidence stay in the join table unread. Evidence is
 * deleted with deleteByIdWithoutRelations, never with delete(entity), which would
 * also remove its join rows.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Repository
public interface ComplianceEvidenceRepository
        extends SoftDeleteRepository<ComplianceEvidence, UUID>, JpaSpecificationExecutor<ComplianceEvidence> {

    /**
     * Purpose:
     * Finds live evidence of the organization by ID.
     *
     * Bigger picture:
     * Evidence of another organization or deleted evidence reads as absent, so
     * callers answer not found instead of leaking its existence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param id             ID of the evidence
     * @param organizationId ID of the organization of the request
     * @return the evidence; empty when absent, deleted or of another organization
     */
    Optional<ComplianceEvidence> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Reads the control links of these evidence items with the control's fields, in
     * one query, ordered by control number.
     *
     * Bigger picture:
     * Fills the controls of many evidence items at once; deleted evidence among the
     * IDs yields no links.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId ID of the organization of the request
     * @param evidenceIds    IDs of the evidence items
     * @return one entry per link, owned by the evidence
     */
    @Query("""
            SELECT e.id AS ownerId, c.id AS controlId, c.key AS controlKey, c.name AS controlName,
                c.outcome AS outcome
            FROM ComplianceEvidence e
            JOIN e.controls c
            WHERE e.organizationId = :organizationId AND c.organizationId = :organizationId AND e.id IN :evidenceIds
            ORDER BY c.number ASC
            """)
    List<ComplianceControlLinkProjection> findControlLinksByEvidenceIds(@Param("organizationId") UUID organizationId,
                                                              @Param("evidenceIds") Collection<UUID> evidenceIds);

    /**
     * Purpose:
     * Checks whether live evidence of the organization refers to a run of the backup source.
     *
     * Bigger picture:
     * Backs the check the backup domain asks before it deletes a source and its runs. Evidence keeps the run as a plain
     * id, so the runs of the source are found by a subquery on the run table instead of a relation. Evidence and runs
     * are soft deleted, and a query leaves deleted rows of both out, so only live evidence on a live run blocks the
     * delete.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId ID of the organization of the request
     * @param sourceId ID of the backup source
     * @return true when at least one evidence item refers to one of its runs
     */
    @Query("""
            SELECT COUNT(e) > 0
            FROM ComplianceEvidence e
            WHERE e.organizationId = :organizationId
              AND e.backupRunId IN (SELECT r.id FROM BackupRun r WHERE r.sourceId = :sourceId)
            """)
    boolean existsByOrganizationIdAndBackupRunSourceId(@Param("organizationId") UUID organizationId,
                                                       @Param("sourceId") UUID sourceId);

    /**
     * Purpose:
     * Checks whether live evidence of the organization of the given type cites the ticket.
     *
     * Bigger picture:
     * A finished drill ticket proves its controls once: the drill completion asks this before it records the
     * ticket's evidence, so a ticket that is reopened and closed again, or that a person already cited, gets no
     * second item. Deleted evidence no longer proves anything and does not count.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId ID of the organization of the ticket
     * @param ticketId       ID of the ticket
     * @param type           the evidence type, TICKET for a ticket
     * @return true when at least one live evidence item of the type cites the ticket
     */
    boolean existsByOrganizationIdAndTicketIdAndType(UUID organizationId, UUID ticketId, ComplianceEvidenceType type);
}
