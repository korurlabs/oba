package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party

// 3. Java SDK
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;

/**
 * JPA Specification builder for ComplianceControl entity queries.
 *
 * Every public builder starts with byOrganization, so a control is only ever
 * listed within its own organization. Uses noOp() with cb.conjunction() for
 * null parameters to ensure correct AND chaining.
 */
public final class ComplianceControlSpecification {

    private ComplianceControlSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Returns a no-op specification that matches all records.
     * Uses cb.conjunction() which translates to SQL TRUE (or 1=1).
     *
     * WARNING: Do NOT use Specification.anyOf() here -- it matches NOTHING!
     */
    private static Specification<ComplianceControl> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Keeps the controls of one organization.
     * Returns a disjunction (SQL FALSE / match-nothing) if organizationId is
     * null, so a missing organization never lists the controls of every one.
     */
    private static Specification<ComplianceControl> byOrganization(UUID organizationId) {
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceControlConstant.FIELD_ORGANIZATION_ID),
                organizationId);
    }

    /**
     * Filters by status.
     * Returns no-op if status is null.
     */
    private static Specification<ComplianceControl> byStatus(ComplianceControlStatus status) {
        if (status == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceControlConstant.FIELD_STATUS), status);
    }

    /**
     * Keeps the control with this key, case ignored: keys are stored in upper
     * case and unique per organization, so at most one control matches.
     * Returns no-op if key is null or blank.
     */
    private static Specification<ComplianceControl> byKey(String key) {
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(ComplianceControlConstant.FIELD_KEY), storedKey);
    }

    /**
     * Matches the key or the name, case ignored. The wildcards of LIKE are
     * escaped, so a search for "100%" matches only that text.
     * Returns no-op if keyword is null or blank.
     */
    private static Specification<ComplianceControl> bySearch(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(ComplianceControlConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        ComplianceControlConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = ComplianceControlConstant.LIKE_WILDCARD + escaped + ComplianceControlConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(ComplianceControlConstant.FIELD_KEY)), pattern,
                        ComplianceControlConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceControlConstant.FIELD_NAME)), pattern,
                        ComplianceControlConstant.LIKE_ESCAPE));
    }

    /**
     * Builds the composite specification of the control list: the controls of
     * the organization, narrowed by the request's status, key and search filters.
     *
     * @param organizationId the request's organization
     * @param request        the query request containing filter criteria
     * @return combined specification with all applicable filters
     */
    public static Specification<ComplianceControl> filterBy(UUID organizationId,
            ComplianceControlQueryRequest request) {
        Specification<ComplianceControl> spec = byOrganization(organizationId);
        if (request == null) {
            return spec;
        }
        return spec
                .and(byStatus(request.getStatus()))
                .and(byKey(request.getKey()))
                .and(bySearch(request.getSearch()));
    }
}
