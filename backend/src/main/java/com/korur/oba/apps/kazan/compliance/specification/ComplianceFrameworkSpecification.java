package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party

// 3. Java SDK
import java.util.Locale;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceFrameworkQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;

/**
 * JPA Specification builder for ComplianceFramework entity queries.
 *
 * Frameworks are global, so no filter takes an organization. Uses noOp() with
 * cb.conjunction() for null parameters to ensure correct AND chaining.
 */
public final class ComplianceFrameworkSpecification {

    private ComplianceFrameworkSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Returns a no-op specification that matches all records.
     *
     * WARNING: Do NOT use Specification.anyOf() here -- it matches NOTHING!
     */
    private static Specification<ComplianceFramework> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Keeps the framework with this key, case ignored on both sides, as keys are
     * stored as the framework publishes them. Returns no-op if key is null or blank.
     */
    private static Specification<ComplianceFramework> byKey(String key) {
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String lowered = key.strip().toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_KEY)), lowered);
    }

    /**
     * Matches the key or the name, case ignored, with the wildcards of LIKE escaped.
     * Returns no-op if keyword is null or blank.
     */
    private static Specification<ComplianceFramework> bySearch(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String pattern = likePattern(keyword);
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_KEY)), pattern,
                        ComplianceControlConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_NAME)), pattern,
                        ComplianceControlConstant.LIKE_ESCAPE));
    }

    /**
     * The lower-cased, escaped LIKE pattern of a partial match.
     */
    static String likePattern(String keyword) {
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(ComplianceControlConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        ComplianceControlConstant.LIKE_ESCAPED_REPLACEMENT);
        return ComplianceControlConstant.LIKE_WILDCARD + escaped + ComplianceControlConstant.LIKE_WILDCARD;
    }

    /**
     * Builds the composite specification of the framework list.
     *
     * @param request the query request containing filter criteria
     * @return combined specification with all applicable filters
     */
    public static Specification<ComplianceFramework> filterBy(ComplianceFrameworkQueryRequest request) {
        if (request == null) {
            return noOp();
        }
        return noOp()
                .and(byKey(request.getKey()))
                .and(bySearch(request.getSearch()));
    }
}
