package com.korur.oba.apps.kazan.compliance.repository;

// 1. Framework-level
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
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskVulnerabilityLinkProjection;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Purpose:
 * Reads and writes the organization's risks, and reads their links to assets,
 * requirements and vulnerabilities.
 *
 * Bigger picture:
 * Every method takes the organization of the request, so a risk of another
 * organization reads as absent. The list of the risks API goes through
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceRiskSpecification}.
 * The risk owns its links; the queries below read them from either side in one
 * query each, for many risks at once. Risks and vulnerabilities are soft deleted:
 * every query here leaves deleted rows out through the Hibernate soft-delete
 * restriction, so the links of a deleted risk or vulnerability stay in the join
 * tables unread. A risk is deleted with deleteByIdWithoutRelations, never with
 * delete(entity), which would also remove its join rows.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Repository
public interface ComplianceRiskRepository
        extends SoftDeleteRepository<ComplianceRisk, UUID>, JpaSpecificationExecutor<ComplianceRisk> {

    /**
     * Purpose:
     * Finds a live risk of the organization by ID.
     *
     * Bigger picture:
     * A risk of another organization or a deleted one reads as absent, so callers
     * answer not found instead of leaking its existence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param id             ID of the risk
     * @param organizationId ID of the organization of the request
     * @return the risk; empty when absent, deleted or of another organization
     */
    Optional<ComplianceRisk> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds a live risk of the organization by its ID and locks its row until the transaction ends.
     *
     * Bigger picture:
     * A risk edit and a risk review both take this lock before their version check, so two writes based on the same
     * version run one after the other: the second sees the version the first raised and is refused with 409, never with
     * a failed optimistic lock at commit. A risk deleted while the caller waited for the lock reads as empty, because
     * PostgreSQL checks the soft-delete restriction again on the locked row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param id             the risk ID
     * @param organizationId the organization of the request
     * @return the locked risk, empty when the organization has no live risk with that ID
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ComplianceRisk r WHERE r.id = :id AND r.organizationId = :organizationId")
    Optional<ComplianceRisk> findByIdAndOrganizationIdForUpdate(@Param("id") UUID id,
            @Param("organizationId") UUID organizationId);

    /**
     * Purpose:
     * Finds the organization's live risks linked to an asset.
     *
     * Bigger picture:
     * An asset delete names the risks that block it; a deleted risk no longer
     * blocks, and its link row goes with the asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId ID of the organization of the request
     * @param assetId        ID of the asset
     * @return the live risks linked to the asset
     */
    List<ComplianceRisk> findByOrganizationIdAndAssets_Id(UUID organizationId, UUID assetId);

    /**
     * Purpose:
     * Reads the asset links of these risks with both sides, ordered by asset number.
     *
     * Bigger picture:
     * Fills the assets of many risks in one query; a deleted risk among the IDs
     * yields no links.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId ID of the organization of the request
     * @param riskIds        IDs of the risks
     * @return one entry per link
     */
    @Query("""
            SELECT r.id AS riskId, r.key AS riskKey, r.title AS riskTitle, r.score AS riskScore,
                a.id AS assetId, a.key AS assetKey, a.name AS assetName,
                a.confidentiality AS confidentiality, a.integrity AS integrity,
                a.availability AS availability
            FROM ComplianceRisk r
            JOIN r.assets a
            WHERE r.organizationId = :organizationId AND a.organizationId = :organizationId AND r.id IN :riskIds
            ORDER BY a.number ASC
            """)
    List<ComplianceRiskAssetLinkProjection> findAssetLinksByRiskIds(@Param("organizationId") UUID organizationId,
                                                          @Param("riskIds") Collection<UUID> riskIds);

    /**
     * Purpose:
     * Reads the risk links of these assets with both sides, ordered by risk number.
     *
     * Bigger picture:
     * Fills the risks of many assets in one query; links of deleted risks are left
     * out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId ID of the organization of the request
     * @param assetIds       IDs of the assets
     * @return one entry per link
     */
    @Query("""
            SELECT r.id AS riskId, r.key AS riskKey, r.title AS riskTitle, r.score AS riskScore,
                a.id AS assetId, a.key AS assetKey, a.name AS assetName,
                a.confidentiality AS confidentiality, a.integrity AS integrity,
                a.availability AS availability
            FROM ComplianceRisk r
            JOIN r.assets a
            WHERE r.organizationId = :organizationId AND a.organizationId = :organizationId AND a.id IN :assetIds
            ORDER BY r.number ASC
            """)
    List<ComplianceRiskAssetLinkProjection> findAssetLinksByAssetIds(@Param("organizationId") UUID organizationId,
                                                           @Param("assetIds") Collection<UUID> assetIds);

    /**
     * Purpose:
     * Reads the control links of these risks with the control's fields, in one
     * query, ordered by control number.
     *
     * Bigger picture:
     * Fills the controls chosen to treat many risks at once; a deleted risk among the
     * IDs yields no links. Both sides are held to the organization, so a link can
     * never show a control of another organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId ID of the organization of the request
     * @param riskIds        IDs of the risks
     * @return one entry per link, owned by the risk
     */
    @Query("""
            SELECT r.id AS ownerId, c.id AS controlId, c.key AS controlKey, c.name AS controlName,
                c.outcome AS outcome
            FROM ComplianceRisk r
            JOIN r.controls c
            WHERE r.organizationId = :organizationId AND c.organizationId = :organizationId AND r.id IN :riskIds
            ORDER BY c.number ASC
            """)
    List<ComplianceControlLinkProjection> findControlLinksByRiskIds(@Param("organizationId") UUID organizationId,
                                                          @Param("riskIds") Collection<UUID> riskIds);

    /**
     * Purpose:
     * Reads the requirements met by the controls of these risks, ordered by framework
     * key and then by code, whose natural collation follows the requirement's place in
     * its framework.
     *
     * Bigger picture:
     * A risk stores no requirements: they follow from the controls chosen to treat
     * it. This fills them for many risks in one query; a requirement met by two
     * controls of the same risk arrives once per control, and the caller keeps the
     * first. A deleted risk among the IDs yields no links. A requirement holds its
     * framework as a plain ID, so the framework is joined on that ID to sort by its key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-09
     * @param organizationId ID of the organization of the request
     * @param riskIds        IDs of the risks
     * @return one entry per control and requirement it meets
     */
    @Query("""
            SELECT r.id AS riskId, q.id AS requirementId, q.key AS requirementKey, q.code AS code,
                q.title AS title
            FROM ComplianceRisk r
            JOIN r.controls c
            JOIN c.requirements q
            JOIN ComplianceFramework f ON f.id = q.frameworkId
            WHERE r.organizationId = :organizationId AND c.organizationId = :organizationId AND r.id IN :riskIds
            ORDER BY f.key ASC, q.code ASC
            """)
    List<ComplianceRiskRequirementLinkProjection> findRequirementLinksByRiskIds(
            @Param("organizationId") UUID organizationId, @Param("riskIds") Collection<UUID> riskIds);

    /**
     * Purpose:
     * Reads the vulnerability links of these risks with both sides, ordered by
     * vulnerability number.
     *
     * Bigger picture:
     * Fills the vulnerabilities of many risks in one query; deleted risks and deleted
     * vulnerabilities yield no links.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId ID of the organization of the request
     * @param riskIds        IDs of the risks
     * @return one entry per link
     */
    @Query("""
            SELECT r.id AS riskId, r.key AS riskKey, r.title AS riskTitle, r.score AS riskScore,
                v.id AS vulnerabilityId, v.key AS vulnerabilityKey, v.title AS vulnerabilityTitle,
                v.impactScore AS impactScore, v.status AS status
            FROM ComplianceRisk r
            JOIN r.vulnerabilities v
            WHERE r.organizationId = :organizationId AND v.organizationId = :organizationId AND r.id IN :riskIds
            ORDER BY v.number ASC
            """)
    List<ComplianceRiskVulnerabilityLinkProjection> findVulnerabilityLinksByRiskIds(
            @Param("organizationId") UUID organizationId, @Param("riskIds") Collection<UUID> riskIds);

    /**
     * Purpose:
     * Reads the risk links of these vulnerabilities with both sides, ordered by risk
     * number.
     *
     * Bigger picture:
     * Fills the risks of many vulnerabilities in one query; deleted risks and deleted
     * vulnerabilities yield no links.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId   ID of the organization of the request
     * @param vulnerabilityIds IDs of the vulnerabilities
     * @return one entry per link
     */
    @Query("""
            SELECT r.id AS riskId, r.key AS riskKey, r.title AS riskTitle, r.score AS riskScore,
                v.id AS vulnerabilityId, v.key AS vulnerabilityKey, v.title AS vulnerabilityTitle,
                v.impactScore AS impactScore, v.status AS status
            FROM ComplianceRisk r
            JOIN r.vulnerabilities v
            WHERE r.organizationId = :organizationId AND v.organizationId = :organizationId
            AND v.id IN :vulnerabilityIds
            ORDER BY r.number ASC
            """)
    List<ComplianceRiskVulnerabilityLinkProjection> findVulnerabilityLinksByVulnerabilityIds(
            @Param("organizationId") UUID organizationId, @Param("vulnerabilityIds") Collection<UUID> vulnerabilityIds);
}
