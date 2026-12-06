package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

// 3. Java SDK
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRequirementQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * JPA Specification builder for ComplianceRequirement entity queries.
 *
 * Requirements are global; only the applicable filter reads organization data, and
 * it reads only the applicability rows of the request's organization. Uses noOp()
 * with cb.conjunction() for null parameters to ensure correct AND chaining.
 */
public final class ComplianceRequirementSpecification {

    private ComplianceRequirementSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Returns a no-op specification that matches all records.
     *
     * WARNING: Do NOT use Specification.anyOf() here -- it matches NOTHING!
     */
    private static Specification<ComplianceRequirement> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Keeps the requirements of the framework with this key, case ignored on both
     * sides. Returns no-op if frameworkKey is null or blank.
     */
    private static Specification<ComplianceRequirement> byFrameworkKey(String frameworkKey) {
        if (frameworkKey == null || frameworkKey.isBlank()) {
            return noOp();
        }
        String lowered = frameworkKey.strip().toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_FRAMEWORK)
                .get(ComplianceFrameworkConstant.FIELD_KEY)), lowered);
    }

    /**
     * Keeps the requirement with this key, case ignored on both sides, as keys are
     * stored as the framework publishes them; at most one matches. Returns no-op if
     * key is null or blank.
     */
    private static Specification<ComplianceRequirement> byKey(String key) {
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String lowered = key.strip().toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_KEY)), lowered);
    }

    /**
     * Matches the key, the code, the title or the description, case ignored, with
     * the wildcards of LIKE escaped. Returns no-op if keyword is null or blank.
     */
    private static Specification<ComplianceRequirement> bySearch(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String pattern = likePattern(keyword);
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_KEY)), pattern,
                        ComplianceFrameworkConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_CODE)), pattern,
                        ComplianceFrameworkConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_TITLE)), pattern,
                        ComplianceFrameworkConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_DESCRIPTION)), pattern,
                        ComplianceFrameworkConstant.LIKE_ESCAPE));
    }

    /**
     * The lower-cased, escaped LIKE pattern of a partial match.
     */
    private static String likePattern(String keyword) {
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(ComplianceFrameworkConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        ComplianceFrameworkConstant.LIKE_ESCAPED_REPLACEMENT);
        return ComplianceFrameworkConstant.LIKE_WILDCARD + escaped + ComplianceFrameworkConstant.LIKE_WILDCARD;
    }

    /**
     * true keeps the requirements without a not-applicable row of the organization,
     * false the ones with such a row. Returns no-op if applicable is null; matches
     * nothing for false without an organization.
     */
    private static Specification<ComplianceRequirement> byApplicable(UUID organizationId, Boolean applicable) {
        if (applicable == null) {
            return noOp();
        }
        if (organizationId == null) {
            if (applicable) {
                return noOp();
            }
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> {
            Subquery<Integer> excluded = query.subquery(Integer.class);
            Root<ComplianceApplicability> row = excluded.from(ComplianceApplicability.class);
            excluded.select(cb.literal(1)).where(
                    cb.equal(row.get(ComplianceFrameworkConstant.FIELD_ORGANIZATION_ID), organizationId),
                    cb.equal(row.get(ComplianceFrameworkConstant.FIELD_REQUIREMENT)
                            .get(CommonConstant.ID), root.get(CommonConstant.ID)),
                    cb.isFalse(row.get(ComplianceFrameworkConstant.FIELD_APPLICABLE)));
            if (applicable) {
                return cb.not(cb.exists(excluded));
            }
            return cb.exists(excluded);
        };
    }

    /**
     * Builds the composite specification of the requirement list.
     *
     * @param organizationId the request's organization, whose applicability the applicable filter reads
     * @param request        the query request containing filter criteria
     * @return combined specification with all applicable filters
     */
    public static Specification<ComplianceRequirement> filterBy(UUID organizationId,
            ComplianceRequirementQueryRequest request) {
        if (request == null) {
            return noOp();
        }
        return byFrameworkKey(request.getFrameworkKey())
                .and(byKey(request.getKey()))
                .and(bySearch(request.getSearch()))
                .and(byApplicable(organizationId, request.getApplicable()));
    }
}
