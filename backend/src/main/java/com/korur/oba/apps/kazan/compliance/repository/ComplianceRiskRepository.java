package com.korur.oba.apps.kazan.compliance.repository;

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
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskAssetLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskRequirementLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceRiskVulnerabilityLinkProjection;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;

/**
 * Repository interface for {@link ComplianceRisk} entity database operations.
 *
 * Every method takes the organization of the request, so a risk of another
 * organization reads as absent. The list of the risks API goes through
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceRiskSpecification}.
 * The risk owns its links to assets, requirements and vulnerabilities; the queries
 * below read them from either side in one query each, for many risks at once.
 * Soft deleted risks, assets and vulnerabilities are left out by Hibernate.
 */
@Repository
public interface ComplianceRiskRepository
        extends JpaRepository<ComplianceRisk, UUID>, JpaSpecificationExecutor<ComplianceRisk> {

    /**
     * Finds a risk of the organization by ID.
     *
     * @param id             ID of the risk
     * @param organizationId ID of the organization of the request
     * @return the risk, or empty when the organization has no such risk
     */
    Optional<ComplianceRisk> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Finds the organization's risks linked to an asset, so the asset's links can be
     * removed when it is deleted.
     *
     * @param organizationId ID of the organization of the request
     * @param assetId        ID of the asset
     * @return the risks linked to the asset
     */
    List<ComplianceRisk> findByOrganizationIdAndAssets_Id(UUID organizationId, UUID assetId);

    /**
     * Finds the organization's risks linked to a vulnerability, so the vulnerability's
     * links can be removed when it is deleted.
     *
     * @param organizationId  ID of the organization of the request
     * @param vulnerabilityId ID of the vulnerability
     * @return the risks linked to the vulnerability
     */
    List<ComplianceRisk> findByOrganizationIdAndVulnerabilities_Id(UUID organizationId, UUID vulnerabilityId);

    /**
     * Reads the asset links of these risks with both sides, ordered by asset number.
     *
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
     * Reads the risk links of these assets with both sides, ordered by risk number.
     *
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
     * Reads the requirement links of these risks, ordered by framework key and then
     * by the requirement's place in its framework.
     *
     * @param organizationId ID of the organization of the request
     * @param riskIds        IDs of the risks
     * @return one entry per link
     */
    @Query("""
            SELECT r.id AS riskId, q.id AS requirementId, q.key AS requirementKey, q.code AS code,
                q.title AS title
            FROM ComplianceRisk r
            JOIN r.requirements q
            WHERE r.organizationId = :organizationId AND r.id IN :riskIds
            ORDER BY q.framework.key ASC, q.sortOrder ASC
            """)
    List<ComplianceRiskRequirementLinkProjection> findRequirementLinksByRiskIds(@Param("organizationId") UUID organizationId,
                                                                      @Param("riskIds") Collection<UUID> riskIds);

    /**
     * Reads the vulnerability links of these risks with both sides, ordered by
     * vulnerability number.
     *
     * @param organizationId ID of the organization of the request
     * @param riskIds        IDs of the risks
     * @return one entry per link
     */
    @Query("""
            SELECT r.id AS riskId, r.key AS riskKey, r.title AS riskTitle, v.id AS vulnerabilityId,
                v.key AS vulnerabilityKey, v.title AS vulnerabilityTitle, v.impactScore AS impactScore,
                v.status AS status
            FROM ComplianceRisk r
            JOIN r.vulnerabilities v
            WHERE r.organizationId = :organizationId AND v.organizationId = :organizationId AND r.id IN :riskIds
            ORDER BY v.number ASC
            """)
    List<ComplianceRiskVulnerabilityLinkProjection> findVulnerabilityLinksByRiskIds(
            @Param("organizationId") UUID organizationId, @Param("riskIds") Collection<UUID> riskIds);

    /**
     * Reads the risk links of these vulnerabilities with both sides, ordered by risk
     * number.
     *
     * @param organizationId   ID of the organization of the request
     * @param vulnerabilityIds IDs of the vulnerabilities
     * @return one entry per link
     */
    @Query("""
            SELECT r.id AS riskId, r.key AS riskKey, r.title AS riskTitle, v.id AS vulnerabilityId,
                v.key AS vulnerabilityKey, v.title AS vulnerabilityTitle, v.impactScore AS impactScore,
                v.status AS status
            FROM ComplianceRisk r
            JOIN r.vulnerabilities v
            WHERE r.organizationId = :organizationId AND v.organizationId = :organizationId
            AND v.id IN :vulnerabilityIds
            ORDER BY r.number ASC
            """)
    List<ComplianceRiskVulnerabilityLinkProjection> findVulnerabilityLinksByVulnerabilityIds(
            @Param("organizationId") UUID organizationId, @Param("vulnerabilityIds") Collection<UUID> vulnerabilityIds);
}
