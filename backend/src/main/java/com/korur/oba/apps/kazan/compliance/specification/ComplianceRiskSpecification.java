package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

// 3. Java SDK
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;

/**
 * Purpose:
 * Builds the JPA specifications of the risk list.
 *
 * Bigger picture:
 * Every public builder starts with byOrganization, so a risk is only ever listed
 * within its own organization. The filters on linked assets, requirements and
 * vulnerabilities are EXISTS subqueries on the risk's own join tables. Deleted
 * risks, and links to deleted vulnerabilities, are left out by the Hibernate
 * soft-delete restriction. Uses noOp() with cb.conjunction() for null parameters to
 * ensure correct AND chaining.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceRiskSpecification {

    private ComplianceRiskSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Returns a no-op specification that matches all records.
     * Uses cb.conjunction() which translates to SQL TRUE (or 1=1).
     *
     * WARNING: Do NOT use Specification.anyOf() here -- it matches NOTHING!
     */
    private static Specification<ComplianceRisk> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Keeps the risks of one organization.
     * Returns a disjunction (SQL FALSE / match-nothing) if organizationId is null.
     */
    private static Specification<ComplianceRisk> byOrganization(UUID organizationId) {
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceRiskConstant.FIELD_ORGANIZATION_ID), organizationId);
    }

    /**
     * Filters by status. Returns no-op if status is null.
     */
    private static Specification<ComplianceRisk> byStatus(ComplianceRiskStatus status) {
        if (status == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceRiskConstant.FIELD_STATUS), status);
    }

    /**
     * Filters by treatment. Returns no-op if treatment is null.
     */
    private static Specification<ComplianceRisk> byTreatment(ComplianceRiskTreatment treatment) {
        if (treatment == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceRiskConstant.FIELD_TREATMENT), treatment);
    }

    /**
     * Filters by approval. Returns no-op if approval is null.
     */
    private static Specification<ComplianceRisk> byApproval(ComplianceRiskApproval approval) {
        if (approval == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceRiskConstant.FIELD_APPROVAL), approval);
    }

    /**
     * Keeps the risk with this key, case ignored: keys are stored in upper case and
     * unique per organization, so at most one risk matches.
     * Returns no-op if key is null or blank.
     */
    private static Specification<ComplianceRisk> byKey(String key) {
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(ComplianceRiskConstant.FIELD_KEY), storedKey);
    }

    /**
     * Keeps the risks of this owner role, exact and case ignored.
     * Returns no-op if ownerRole is null or blank.
     */
    private static Specification<ComplianceRisk> byOwnerRole(String ownerRole) {
        if (ownerRole == null || ownerRole.isBlank()) {
            return noOp();
        }
        String role = ownerRole.strip().toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.get(ComplianceRiskConstant.FIELD_OWNER_ROLE)), role);
    }

    /**
     * Matches the key or the title, case ignored. The wildcards of LIKE
     * are escaped, so a search for "100%" matches only that text.
     * Returns no-op if keyword is null or blank.
     */
    private static Specification<ComplianceRisk> bySearch(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(ComplianceRiskConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        ComplianceRiskConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = ComplianceRiskConstant.LIKE_WILDCARD + escaped + ComplianceRiskConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(ComplianceRiskConstant.FIELD_KEY)), pattern,
                        ComplianceRiskConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceRiskConstant.FIELD_TITLE)), pattern,
                        ComplianceRiskConstant.LIKE_ESCAPE));
    }

    /**
     * Keeps the risks linked to this asset.
     * Returns no-op if assetId is null.
     */
    private static Specification<ComplianceRisk> byAsset(UUID assetId) {
        return byLinked(ComplianceRiskConstant.FIELD_ASSETS, assetId);
    }

    /**
     * Keeps the risks linked to this requirement.
     * Returns no-op if requirementId is null.
     */
    private static Specification<ComplianceRisk> byRequirement(UUID requirementId) {
        return byLinked(ComplianceRiskConstant.FIELD_REQUIREMENTS, requirementId);
    }

    /**
     * Keeps the risks linked to this vulnerability.
     * Returns no-op if vulnerabilityId is null.
     */
    private static Specification<ComplianceRisk> byVulnerability(UUID vulnerabilityId) {
        return byLinked(ComplianceRiskConstant.FIELD_VULNERABILITIES, vulnerabilityId);
    }

    /**
     * Background:
     * The risk list filters on a linked asset, requirement or vulnerability with an
     * EXISTS subquery on the risk's own join table, so a risk is listed once; no-op
     * when linkedId is null.
     *
     * The Problem:
     * Risks and vulnerabilities are both soft deleted. With a subquery root correlated
     * to the outer risk, Hibernate fails with an AssertionError in
     * CorrelatedTableGroup.addTableGroupJoin when it adds the join to the vulnerability
     * and its soft-delete restriction.
     *
     * Troubleshoot:
     * The asset and requirement filters, whose targets are not soft deleted, worked
     * with the correlated root; only the vulnerability filter failed.
     *
     * Solution:
     * The subquery has its own risk root, matched to the outer risk by ID, as the
     * ticket assignee and reviewer filters do. Both roots keep the soft-delete
     * restriction, so a deleted risk or vulnerability never matches.
     *
     * @docType PROBLEM
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param association name of the association on the risk
     * @param linkedId    ID of the linked asset, requirement or vulnerability
     * @return the filter, or no-op when linkedId is null
     */
    private static Specification<ComplianceRisk> byLinked(String association, UUID linkedId) {
        if (linkedId == null) {
            return noOp();
        }
        return (root, query, cb) -> {
            Subquery<UUID> links = query.subquery(UUID.class);
            Root<ComplianceRisk> risk = links.from(ComplianceRisk.class);
            Join<ComplianceRisk, Object> linked = risk.join(association);
            links.select(risk.get(ComplianceRiskConstant.FIELD_ID))
                    .where(cb.equal(risk.get(ComplianceRiskConstant.FIELD_ID),
                                    root.get(ComplianceRiskConstant.FIELD_ID)),
                            cb.equal(linked.get(ComplianceRiskConstant.FIELD_ID), linkedId));
            return cb.exists(links);
        };
    }

    /**
     * Builds the composite specification of the risk list: the risks of the
     * organization, narrowed by every filter of the request.
     *
     * @param organizationId the request's organization
     * @param request        the query request containing filter criteria
     * @return combined specification with all applicable filters
     */
    public static Specification<ComplianceRisk> filterBy(UUID organizationId, ComplianceRiskQueryRequest request) {
        Specification<ComplianceRisk> spec = byOrganization(organizationId);
        if (request == null) {
            return spec;
        }
        return spec
                .and(byStatus(request.getStatus()))
                .and(byTreatment(request.getTreatment()))
                .and(byApproval(request.getApproval()))
                .and(byKey(request.getKey()))
                .and(byOwnerRole(request.getOwnerRole()))
                .and(bySearch(request.getSearch()))
                .and(byAsset(request.getAssetId()))
                .and(byRequirement(request.getRequirementId()))
                .and(byVulnerability(request.getVulnerabilityId()));
    }
}
