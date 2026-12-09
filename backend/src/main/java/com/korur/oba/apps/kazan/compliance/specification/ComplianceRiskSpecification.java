package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

// 3. Java SDK
import java.time.LocalDate;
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
 * Every public builder starts with {@link #byOrganization}, so a risk is only ever listed
 * within its own organization. The filters on linked assets, controls and
 * vulnerabilities are EXISTS subqueries on the risk's own join tables; the requirement
 * filter goes through the risk's controls. Deleted
 * risks, and links to deleted vulnerabilities, are left out by the Hibernate
 * soft-delete restriction. Uses {@link #noOp()} with cb.conjunction() for null parameters to
 * ensure correct AND chaining.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-09
 */
public final class ComplianceRiskSpecification {

    /**
     * Purpose:
     * Prevents instances of this static builder.
     *
     * Bigger picture:
     * The class only holds static specification factories, so an instance has no use.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    private ComplianceRiskSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Purpose:
     * Returns a no-op specification that matches all records.
     * Uses cb.conjunction() which translates to SQL TRUE (or 1=1).
     *
     * Bigger picture:
     * Stands in for an absent filter, so the AND chain of {@link #filterBy} stays unbroken.
     * {@link Specification#anyOf} must not be used here: with no arguments it matches nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return a specification that matches every risk
     */
    private static Specification<ComplianceRisk> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Purpose:
     * Keeps the risks of one organization.
     * Returns a disjunction (SQL FALSE / match-nothing) if organizationId is null.
     *
     * Bigger picture:
     * The tenant boundary of the risk list: a missing organization never lists the
     * risks of every organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the request's organization
     * @return the organization filter
     */
    private static Specification<ComplianceRisk> byOrganization(UUID organizationId) {
        // Without an organization we must not fall back to "all organizations"; we return nothing instead.
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceRiskConstant.FIELD_ORGANIZATION_ID), organizationId);
    }

    /**
     * Purpose:
     * Filters by status. Returns no-op if status is null.
     *
     * Bigger picture:
     * Lets the risk register show the risks at one point of their life cycle.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param status the status to keep, or null for all
     * @return the status filter
     */
    private static Specification<ComplianceRisk> byStatus(ComplianceRiskStatus status) {
        // No status chosen means every status is shown, so the filter adds no condition.
        if (status == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceRiskConstant.FIELD_STATUS), status);
    }

    /**
     * Purpose:
     * Filters by treatment. Returns no-op if treatment is null.
     *
     * Bigger picture:
     * Lets the risk register show, for example, every accepted risk, which a risk
     * owner has to review.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param treatment the treatment to keep, or null for all
     * @return the treatment filter
     */
    private static Specification<ComplianceRisk> byTreatment(ComplianceRiskTreatment treatment) {
        // No treatment chosen means every option is shown, so the filter adds no condition.
        if (treatment == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceRiskConstant.FIELD_TREATMENT), treatment);
    }

    /**
     * Purpose:
     * Filters by approval. Returns no-op if approval is null.
     *
     * Bigger picture:
     * Lets the risk register show the drafts that still wait for the risk owners'
     * approval.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param approval the approval state to keep, or null for all
     * @return the approval filter
     */
    private static Specification<ComplianceRisk> byApproval(ComplianceRiskApproval approval) {
        // No approval chosen means drafts and approved risks are shown, so the filter adds no condition.
        if (approval == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceRiskConstant.FIELD_APPROVAL), approval);
    }

    /**
     * Purpose:
     * Keeps the risks whose review is overdue, or those whose review is not. Returns no-op if reviewOverdue is null.
     *
     * Bigger picture:
     * ISO/IEC 27001 asks for risk assessment at planned intervals, so the register lists the risks whose next
     * review day lies before today or was never planned. A review planned for today is not overdue yet. Today is the
     * business day the caller passes in from {@link com.korur.oba.dojo.time.BusinessCalendar#today()}, the day of
     * the risk owners' meetings, so the filter does not depend on the database's zone and agrees with the reviewOverdue
     * flag of each row, which {@link com.korur.oba.apps.kazan.compliance.helper.ComplianceRiskReviewOverdueRule}
     * decides by the same rule; a change here changes both.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param reviewOverdue true for the overdue risks, false for the others, null for all
     * @param today the current business day
     * @return the overdue filter
     */
    private static Specification<ComplianceRisk> byReviewOverdue(Boolean reviewOverdue, LocalDate today) {
        // No choice means every risk is shown, so the filter adds no condition.
        if (reviewOverdue == null) {
            return noOp();
        }
        // An overdue risk was never reviewed or its next review day has passed.
        if (reviewOverdue) {
            return (root, query, cb) -> cb.or(
                    cb.isNull(root.get(ComplianceRiskConstant.FIELD_NEXT_REVIEW_ON)),
                    cb.lessThan(root.<LocalDate>get(ComplianceRiskConstant.FIELD_NEXT_REVIEW_ON), today));
        }
        // A risk that is not overdue has a next review planned for today or later.
        return (root, query, cb) -> cb.greaterThanOrEqualTo(
                root.<LocalDate>get(ComplianceRiskConstant.FIELD_NEXT_REVIEW_ON), today);
    }

    /**
     * Purpose:
     * Keeps the risk with this key, case ignored. Returns no-op if key is null or blank.
     *
     * Bigger picture:
     * Keys are stored in upper case and unique per organization, so at most one risk
     * matches; lookups by key go through the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param key the risk key, any case
     * @return the key filter
     */
    private static Specification<ComplianceRisk> byKey(String key) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(ComplianceRiskConstant.FIELD_KEY), storedKey);
    }

    /**
     * Purpose:
     * Keeps the risks of this owner role, exact and case ignored.
     * Returns no-op if ownerRole is null or blank.
     *
     * Bigger picture:
     * Lets a risk owner list the risks they answer for. The match is exact, so one role
     * never pulls in the risks of a longer role name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param ownerRole the owner role, any case
     * @return the owner role filter
     */
    private static Specification<ComplianceRisk> byOwnerRole(String ownerRole) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (ownerRole == null || ownerRole.isBlank()) {
            return noOp();
        }
        String role = ownerRole.strip().toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.get(ComplianceRiskConstant.FIELD_OWNER_ROLE)), role);
    }

    /**
     * Purpose:
     * Matches the key or the title, case ignored. Returns no-op if keyword is null or blank.
     *
     * Bigger picture:
     * The wildcards of LIKE are escaped, so a search for "100%" matches only that text
     * and a user cannot widen the search by accident.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param keyword the partial key or title
     * @return the search filter
     */
    private static Specification<ComplianceRisk> bySearch(String keyword) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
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
     * Purpose:
     * Keeps the risks linked to this asset. Returns no-op if assetId is null.
     *
     * Bigger picture:
     * Shows on an asset the risks that threaten it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param assetId the linked asset
     * @return the asset filter
     */
    private static Specification<ComplianceRisk> byAsset(UUID assetId) {
        return byLinked(ComplianceRiskConstant.FIELD_ASSETS, assetId);
    }

    /**
     * Purpose:
     * Keeps the risks linked to this control. Returns no-op if controlId is null.
     *
     * Bigger picture:
     * Shows on a control the risks it was chosen to treat.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param controlId the linked control
     * @return the control filter
     */
    private static Specification<ComplianceRisk> byControl(UUID controlId) {
        return byLinked(ComplianceRiskConstant.FIELD_CONTROLS, controlId);
    }

    /**
     * Purpose:
     * Keeps the risks with a linked control that meets this requirement. Returns no-op if
     * requirementId is null.
     *
     * Bigger picture:
     * Shows on a framework requirement the risks it answers. A risk stores no requirements:
     * they follow from the controls chosen to treat it, so the filter goes from the risk
     * through its controls to their requirements. The subquery has its own risk root
     * matched by ID, for the reason {@link #byLinked} gives, and EXISTS lists a risk once
     * even when two of its controls meet the requirement.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-09
     * @param requirementId the requirement a linked control meets
     * @return the requirement filter
     */
    private static Specification<ComplianceRisk> byRequirement(UUID requirementId) {
        // No requirement chosen means the filter adds no condition, so the list is not narrowed by it.
        if (requirementId == null) {
            return noOp();
        }
        return (root, query, cb) -> {
            Subquery<UUID> links = query.subquery(UUID.class);
            Root<ComplianceRisk> risk = links.from(ComplianceRisk.class);
            Join<ComplianceRisk, Object> control = risk.join(ComplianceRiskConstant.FIELD_CONTROLS);
            Join<Object, Object> requirement = control.join(ComplianceRiskConstant.FIELD_REQUIREMENTS);
            links.select(risk.get(ComplianceRiskConstant.FIELD_ID))
                    .where(cb.equal(risk.get(ComplianceRiskConstant.FIELD_ID),
                                    root.get(ComplianceRiskConstant.FIELD_ID)),
                            cb.equal(requirement.get(ComplianceRiskConstant.FIELD_ID), requirementId));
            return cb.exists(links);
        };
    }

    /**
     * Purpose:
     * Keeps the risks linked to this vulnerability. Returns no-op if vulnerabilityId is null.
     *
     * Bigger picture:
     * Shows on a vulnerability the risks it raises, so a fix can be weighed against
     * the risk register.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param vulnerabilityId the linked vulnerability
     * @return the vulnerability filter
     */
    private static Specification<ComplianceRisk> byVulnerability(UUID vulnerabilityId) {
        return byLinked(ComplianceRiskConstant.FIELD_VULNERABILITIES, vulnerabilityId);
    }

    /**
     * Background:
     * The risk list filters on a linked asset, control or vulnerability with an
     * EXISTS subquery on the risk's own join table, so a risk is listed once; no-op
     * when linkedId is null.
     *
     * The Problem:
     * Risks and vulnerabilities are both soft deleted. With a subquery root correlated
     * to the outer risk, Hibernate fails with an {@link AssertionError} in
     * {@link org.hibernate.sql.ast.tree.from.CorrelatedTableGroup#addTableGroupJoin}
     * when it adds the join to the vulnerability and its soft-delete restriction.
     *
     * Troubleshoot:
     * Filters whose targets are not soft deleted, such as the asset filter, work with
     * the correlated root; only the vulnerability filter fails.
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
     * @param linkedId    ID of the linked asset, control or vulnerability
     * @return the filter, or no-op when linkedId is null
     */
    private static Specification<ComplianceRisk> byLinked(String association, UUID linkedId) {
        // No linked record chosen means the filter adds no condition, so the list is not narrowed by it.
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
     * Purpose:
     * Builds the composite specification of the risk list: the risks of the
     * organization, narrowed by every filter of the request.
     *
     * Bigger picture:
     * The only entry point of the risk list query; the filters combine with AND, so
     * every extra filter narrows the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-09
     * @param organizationId the request's organization
     * @param request        the query request containing filter criteria
     * @param today          the current business day, for the overdue filter
     * @return combined specification with all applicable filters
     */
    public static Specification<ComplianceRisk> filterBy(UUID organizationId, ComplianceRiskQueryRequest request,
                                                         LocalDate today) {
        Specification<ComplianceRisk> spec = byOrganization(organizationId);
        // Without a query request only the organization filter applies.
        if (request == null) {
            return spec;
        }
        return spec
                .and(byStatus(request.getStatus()))
                .and(byTreatment(request.getTreatment()))
                .and(byApproval(request.getApproval()))
                .and(byReviewOverdue(request.getReviewOverdue(), today))
                .and(byKey(request.getKey()))
                .and(byOwnerRole(request.getOwnerRole()))
                .and(bySearch(request.getSearch()))
                .and(byAsset(request.getAssetId()))
                .and(byControl(request.getControlId()))
                .and(byRequirement(request.getRequirementId()))
                .and(byVulnerability(request.getVulnerabilityId()));
    }
}
