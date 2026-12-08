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
import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.enums.CompliancePolicyStatus;

/**
 * Purpose:
 * Builds the JPA specifications of the policy list.
 *
 * Bigger picture:
 * Every public builder starts with {@link #byOrganization}, so a policy is only ever
 * listed within its own organization. The control filter is an EXISTS subquery on the
 * policy's own join table, so a policy is listed once. Deleted policies are left out by
 * the Hibernate soft-delete restriction. Uses {@link #noOp()} with cb.conjunction() for
 * null parameters to ensure correct AND chaining.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class CompliancePolicySpecification {

    /**
     * Purpose:
     * Prevents instances of this static builder.
     *
     * Bigger picture:
     * The class only holds static specification factories, so an instance has no use.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    private CompliancePolicySpecification() {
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
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return a specification that matches every policy
     */
    private static Specification<CompliancePolicy> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Purpose:
     * Keeps the policies of one organization.
     * Returns a disjunction (SQL FALSE / match-nothing) if organizationId is null.
     *
     * Bigger picture:
     * The tenant boundary of the policy list: a missing organization never lists the
     * policies of every organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the request's organization
     * @return the organization filter
     */
    private static Specification<CompliancePolicy> byOrganization(UUID organizationId) {
        // Without an organization we must not fall back to "all organizations"; we return nothing instead.
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(CompliancePolicyConstant.FIELD_ORGANIZATION_ID),
                organizationId);
    }

    /**
     * Purpose:
     * Filters by status. Returns no-op if status is null.
     *
     * Bigger picture:
     * Lets the register show the drafts still being written, the policies in force or
     * the retired ones.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param status the status to keep, or null for all
     * @return the status filter
     */
    private static Specification<CompliancePolicy> byStatus(CompliancePolicyStatus status) {
        // No status chosen means every status is shown, so the filter adds no condition.
        if (status == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(CompliancePolicyConstant.FIELD_STATUS), status);
    }

    /**
     * Purpose:
     * Keeps the policy with this key, case ignored. Returns no-op if key is null or blank.
     *
     * Bigger picture:
     * Keys are stored in upper case and unique per organization, so at most one policy
     * matches; lookups by key go through the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param key the policy key, any case
     * @return the key filter
     */
    private static Specification<CompliancePolicy> byKey(String key) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(CompliancePolicyConstant.FIELD_KEY), storedKey);
    }

    /**
     * Purpose:
     * Keeps the policies of this owner role, exact and case ignored.
     * Returns no-op if ownerRole is null or blank.
     *
     * Bigger picture:
     * Lets a policy owner list the policies they answer for. The match is exact, so one
     * role never pulls in the policies of a longer role name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param ownerRole the owner role, any case
     * @return the owner role filter
     */
    private static Specification<CompliancePolicy> byOwnerRole(String ownerRole) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (ownerRole == null || ownerRole.isBlank()) {
            return noOp();
        }
        String role = ownerRole.strip().toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.get(CompliancePolicyConstant.FIELD_OWNER_ROLE)), role);
    }

    /**
     * Purpose:
     * Matches the key or the title, case ignored. Returns no-op if keyword is null or blank.
     *
     * Bigger picture:
     * The wildcards of LIKE are escaped, so a search for "100%" matches only that text
     * and a user cannot widen the search by accident. The body is not searched, which
     * keeps the list query off the policy texts.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param keyword the partial key or title
     * @return the search filter
     */
    private static Specification<CompliancePolicy> bySearch(String keyword) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(CompliancePolicyConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        CompliancePolicyConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = CompliancePolicyConstant.LIKE_WILDCARD + escaped + CompliancePolicyConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(CompliancePolicyConstant.FIELD_KEY)), pattern,
                        CompliancePolicyConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(CompliancePolicyConstant.FIELD_TITLE)), pattern,
                        CompliancePolicyConstant.LIKE_ESCAPE));
    }

    /**
     * Purpose:
     * Keeps the policies linked to this control. Returns no-op if controlId is null.
     *
     * Bigger picture:
     * Shows on a control the policies that back it. The subquery has its own policy root,
     * matched to the outer policy by ID, as the risk link filters do, so the soft-delete
     * restriction of the policy applies inside it as well.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param controlId the linked control
     * @return the control filter
     */
    private static Specification<CompliancePolicy> byControl(UUID controlId) {
        // No control chosen means the filter adds no condition, so the list is not narrowed by it.
        if (controlId == null) {
            return noOp();
        }
        return (root, query, cb) -> {
            Subquery<UUID> links = query.subquery(UUID.class);
            Root<CompliancePolicy> policy = links.from(CompliancePolicy.class);
            Join<CompliancePolicy, Object> control = policy.join(CompliancePolicyConstant.FIELD_CONTROLS);
            links.select(policy.get(CompliancePolicyConstant.FIELD_ID))
                    .where(cb.equal(policy.get(CompliancePolicyConstant.FIELD_ID),
                                    root.get(CompliancePolicyConstant.FIELD_ID)),
                            cb.equal(control.get(CompliancePolicyConstant.FIELD_ID), controlId));
            return cb.exists(links);
        };
    }

    /**
     * Purpose:
     * Keeps the active policies whose next review is due on or before today.
     * Returns no-op unless reviewDue is true.
     *
     * Bigger picture:
     * The list of reviews the policy owners owe. Only an active policy has a next review
     * date, but the status is checked too, so the filter does not lean on the database
     * check alone. Today comes from the caller's UTC clock, so the filter and the dates
     * the service writes agree on the day.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param reviewDue true to keep only the due reviews; null or false for all
     * @param today     the current day in UTC
     * @return the review-due filter
     */
    private static Specification<CompliancePolicy> byReviewDue(Boolean reviewDue, LocalDate today) {
        // Only an explicit true narrows the list; null and false show every policy.
        if (!Boolean.TRUE.equals(reviewDue)) {
            return noOp();
        }
        return (root, query, cb) -> cb.and(
                cb.equal(root.get(CompliancePolicyConstant.FIELD_STATUS), CompliancePolicyStatus.ACTIVE),
                cb.lessThanOrEqualTo(root.<LocalDate>get(CompliancePolicyConstant.FIELD_NEXT_REVIEW_ON), today));
    }

    /**
     * Purpose:
     * Builds the composite specification of the policy list: the policies of the
     * organization, narrowed by every filter of the request.
     *
     * Bigger picture:
     * The only entry point of the policy list query; the filters combine with AND, so
     * every extra filter narrows the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the request's organization
     * @param request        the query request containing filter criteria
     * @param today          the current day in UTC, for the review-due filter
     * @return combined specification with all applicable filters
     */
    public static Specification<CompliancePolicy> filterBy(UUID organizationId, CompliancePolicyQueryRequest request,
                                                           LocalDate today) {
        Specification<CompliancePolicy> spec = byOrganization(organizationId);
        // Without a query request only the organization filter applies.
        if (request == null) {
            return spec;
        }
        return spec
                .and(byStatus(request.getStatus()))
                .and(byKey(request.getKey()))
                .and(byOwnerRole(request.getOwnerRole()))
                .and(bySearch(request.getSearch()))
                .and(byControl(request.getControlId()))
                .and(byReviewDue(request.getReviewDue(), today));
    }
}
