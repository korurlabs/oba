package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party

// 3. Java SDK
import java.util.Locale;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceFrameworkQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;

/**
 * Purpose:
 * Builds the JPA specification of the {@link ComplianceFramework} list from its
 * {@link ComplianceFrameworkQueryRequest}.
 *
 * Bigger picture:
 * Backs the key and search filters of the frameworks API, called by
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceFrameworkQueryServiceImpl}.
 * Frameworks are global, so no filter takes an organization. Uses {@link #noOp()}
 * with cb.conjunction() for absent parameters, so the filters always chain with AND.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceFrameworkSpecification {

    /**
     * Purpose:
     * Prevents instances of a class that only holds static specification factories.
     *
     * Bigger picture:
     * Specifications are built through {@link #filterBy}, never through an object, so a
     * reflective call fails loudly instead of creating a useless instance.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    private ComplianceFrameworkSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Purpose:
     * Returns a specification that matches every row, used where a filter is absent.
     *
     * Bigger picture:
     * cb.conjunction() keeps the AND chain of {@link #filterBy} correct when a filter is
     * null. Specification.anyOf() must not be used here: with no arguments it matches
     * nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return a specification without a condition
     */
    private static Specification<ComplianceFramework> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Purpose:
     * Keeps the framework with this key, case ignored on both sides.
     *
     * Bigger picture:
     * Keys are stored as the framework publishes them, so the comparison lower-cases
     * both sides. An exact key filter is how clients look up one framework.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param key the framework key, or null or blank for no filter
     * @return the key filter, or a no-op when the key is null or blank
     */
    private static Specification<ComplianceFramework> byKey(String key) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String lowered = key.strip().toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_KEY)), lowered);
    }

    /**
     * Purpose:
     * Matches the key or the name of a framework, partial and case ignored.
     *
     * Bigger picture:
     * Backs the search box of the framework list. The pattern comes from
     * {@link #likePattern}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param keyword the search text, or null or blank for no filter
     * @return the search filter, or a no-op when the keyword is null or blank
     */
    private static Specification<ComplianceFramework> bySearch(String keyword) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String pattern = likePattern(keyword);
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_KEY)), pattern,
                        ComplianceFrameworkConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_NAME)), pattern,
                        ComplianceFrameworkConstant.LIKE_ESCAPE));
    }

    /**
     * Purpose:
     * Builds the lower-cased LIKE pattern of a partial match, with the LIKE wildcards of the keyword escaped.
     *
     * Bigger picture:
     * Escaping makes a search for % or _ match those characters literally instead of
     * every row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param keyword the search text, not blank
     * @return the pattern, wrapped in LIKE wildcards
     */
    private static String likePattern(String keyword) {
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(ComplianceFrameworkConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        ComplianceFrameworkConstant.LIKE_ESCAPED_REPLACEMENT);
        return ComplianceFrameworkConstant.LIKE_WILDCARD + escaped + ComplianceFrameworkConstant.LIKE_WILDCARD;
    }

    /**
     * Purpose:
     * Builds the composite specification of the framework list.
     *
     * Bigger picture:
     * The one entry point
     * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceFrameworkQueryServiceImpl}
     * calls; each absent filter adds no condition. Combines {@link #byKey} and
     * {@link #bySearch}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param request the query request containing filter criteria
     * @return combined specification with all applicable filters
     */
    public static Specification<ComplianceFramework> filterBy(ComplianceFrameworkQueryRequest request) {
        // Without a query request no filter was asked for, so the list is not narrowed.
        if (request == null) {
            return noOp();
        }
        return byKey(request.getKey())
                .and(bySearch(request.getSearch()));
    }
}
