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
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;

/**
 * Purpose:
 * Builds the JPA specifications of the evidence list.
 *
 * Bigger picture:
 * Every public builder starts with {@link #byOrganization}, so evidence is only ever listed
 * within its own organization. The control filter is an EXISTS subquery on the
 * evidence's own join table. Deleted evidence is left out by the Hibernate
 * soft-delete restriction. Uses {@link #noOp()} with cb.conjunction() for null parameters to
 * ensure correct AND chaining.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceEvidenceSpecification {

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
    private ComplianceEvidenceSpecification() {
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
     * @return a specification that matches every evidence item
     */
    private static Specification<ComplianceEvidence> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Purpose:
     * Keeps the evidence of one organization.
     * Returns a disjunction (SQL FALSE / match-nothing) if organizationId is null.
     *
     * Bigger picture:
     * The tenant boundary of the evidence list: a missing organization never lists the
     * evidence of every organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the request's organization
     * @return the organization filter
     */
    private static Specification<ComplianceEvidence> byOrganization(UUID organizationId) {
        // Without an organization we must not fall back to "all organizations"; we return nothing instead.
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceEvidenceConstant.FIELD_ORGANIZATION_ID),
                organizationId);
    }

    /**
     * Purpose:
     * Filters by type. Returns no-op if type is null.
     *
     * Bigger picture:
     * Lets the evidence register show one kind of proof, such as files or backup runs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param type the evidence type to keep, or null for all
     * @return the type filter
     */
    private static Specification<ComplianceEvidence> byType(ComplianceEvidenceType type) {
        // No type chosen means every type is shown, so the filter adds no condition.
        if (type == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceEvidenceConstant.FIELD_TYPE), type);
    }

    /**
     * Purpose:
     * Keeps the item with this key, case ignored. Returns no-op if key is null or blank.
     *
     * Bigger picture:
     * Keys are stored in upper case and unique per organization, so at most one item
     * matches; lookups by key go through the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param key the evidence key, any case
     * @return the key filter
     */
    private static Specification<ComplianceEvidence> byKey(String key) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(ComplianceEvidenceConstant.FIELD_KEY), storedKey);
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
    private static Specification<ComplianceEvidence> bySearch(String keyword) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(ComplianceEvidenceConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        ComplianceEvidenceConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = ComplianceEvidenceConstant.LIKE_WILDCARD + escaped + ComplianceEvidenceConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(ComplianceEvidenceConstant.FIELD_KEY)), pattern,
                        ComplianceEvidenceConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceEvidenceConstant.FIELD_TITLE)), pattern,
                        ComplianceEvidenceConstant.LIKE_ESCAPE));
    }

    /**
     * Purpose:
     * Keeps the evidence linked to this control. Returns no-op if controlId is null.
     *
     * Bigger picture:
     * Shows on a control the proof that it works. An EXISTS subquery on the evidence's
     * own join table, instead of a join, lists each item once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param controlId the control whose evidence is kept
     * @return the control filter
     */
    private static Specification<ComplianceEvidence> byControl(UUID controlId) {
        // No control chosen means the evidence of every control is shown, so the filter adds no condition.
        if (controlId == null) {
            return noOp();
        }
        return (root, query, cb) -> {
            Subquery<UUID> links = query.subquery(UUID.class);
            Root<ComplianceEvidence> evidence = links.correlate(root);
            Join<ComplianceEvidence, Object> control = evidence.join(ComplianceEvidenceConstant.FIELD_CONTROLS);
            links.select(control.get(ComplianceEvidenceConstant.FIELD_ID))
                    .where(cb.equal(control.get(ComplianceEvidenceConstant.FIELD_ID), controlId));
            return cb.exists(links);
        };
    }

    /**
     * Purpose:
     * Builds the composite specification of the evidence list: the evidence of the
     * organization, narrowed by the request's type, key, search and control filters.
     *
     * Bigger picture:
     * The only entry point of the evidence list query; the filters combine with AND,
     * so every extra filter narrows the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the request's organization
     * @param request        the query request containing filter criteria
     * @return combined specification with all applicable filters
     */
    public static Specification<ComplianceEvidence> filterBy(UUID organizationId,
            ComplianceEvidenceQueryRequest request) {
        Specification<ComplianceEvidence> spec = byOrganization(organizationId);
        // Without a query request only the organization filter applies.
        if (request == null) {
            return spec;
        }
        return spec
                .and(byType(request.getType()))
                .and(byKey(request.getKey()))
                .and(bySearch(request.getSearch()))
                .and(byControl(request.getControlId()));
    }
}
