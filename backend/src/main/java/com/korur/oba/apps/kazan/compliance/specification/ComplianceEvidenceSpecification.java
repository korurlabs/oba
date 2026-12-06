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
 * Every public builder starts with byOrganization, so evidence is only ever listed
 * within its own organization. The control filter is an EXISTS subquery on the
 * evidence's own join table. Deleted evidence is left out by the Hibernate
 * soft-delete restriction. Uses noOp() with cb.conjunction() for null parameters to
 * ensure correct AND chaining.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceEvidenceSpecification {

    private ComplianceEvidenceSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Returns a no-op specification that matches all records.
     * Uses cb.conjunction() which translates to SQL TRUE (or 1=1).
     *
     * WARNING: Do NOT use Specification.anyOf() here -- it matches NOTHING!
     */
    private static Specification<ComplianceEvidence> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Keeps the evidence of one organization.
     * Returns a disjunction (SQL FALSE / match-nothing) if organizationId is null.
     */
    private static Specification<ComplianceEvidence> byOrganization(UUID organizationId) {
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceEvidenceConstant.FIELD_ORGANIZATION_ID),
                organizationId);
    }

    /**
     * Filters by type. Returns no-op if type is null.
     */
    private static Specification<ComplianceEvidence> byType(ComplianceEvidenceType type) {
        if (type == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceEvidenceConstant.FIELD_TYPE), type);
    }

    /**
     * Keeps the item with this key, case ignored: keys are stored in upper case and
     * unique per organization, so at most one item matches.
     * Returns no-op if key is null or blank.
     */
    private static Specification<ComplianceEvidence> byKey(String key) {
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(ComplianceEvidenceConstant.FIELD_KEY), storedKey);
    }

    /**
     * Matches the key or the title, case ignored, with the wildcards of LIKE escaped.
     * Returns no-op if keyword is null or blank.
     */
    private static Specification<ComplianceEvidence> bySearch(String keyword) {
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
     * Keeps the evidence linked to this control, with an EXISTS subquery on the
     * evidence's own join table, so an item is listed once.
     * Returns no-op if controlId is null.
     */
    private static Specification<ComplianceEvidence> byControl(UUID controlId) {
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
     * Builds the composite specification of the evidence list: the evidence of the
     * organization, narrowed by the request's type, key, search and control filters.
     *
     * @param organizationId the request's organization
     * @param request        the query request containing filter criteria
     * @return combined specification with all applicable filters
     */
    public static Specification<ComplianceEvidence> filterBy(UUID organizationId,
            ComplianceEvidenceQueryRequest request) {
        Specification<ComplianceEvidence> spec = byOrganization(organizationId);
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
