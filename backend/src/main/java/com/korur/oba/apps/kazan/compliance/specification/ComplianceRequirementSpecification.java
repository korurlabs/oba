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
 * Purpose:
 * Builds the JPA specification of the requirement list from its query request.
 *
 * Bigger picture:
 * Backs the filters of the Statement of Applicability. Requirements are global; only
 * the applicable filter reads organization data, and it reads only the applicability
 * rows of the request's organization. Uses {@link #noOp()} with cb.conjunction() for absent parameters, so the filters always chain with AND.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceRequirementSpecification {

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
    private ComplianceRequirementSpecification() {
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
    private static Specification<ComplianceRequirement> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Purpose:
     * Keeps the requirements of the framework with this key, case ignored on both sides.
     *
     * Bigger picture:
     * Narrows the Statement of Applicability to one framework, such as ISO/IEC 27001.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param frameworkKey the framework key, or null or blank for no filter
     * @return the framework filter, or a no-op when the key is null or blank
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
     * Purpose:
     * Keeps the requirement with this key, case ignored on both sides; at most one matches.
     *
     * Bigger picture:
     * Keys are stored as the framework publishes them, so the comparison lower-cases
     * both sides. An exact key filter is how clients look up one requirement.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param key the requirement key, or null or blank for no filter
     * @return the key filter, or a no-op when the key is null or blank
     */
    private static Specification<ComplianceRequirement> byKey(String key) {
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String lowered = key.strip().toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.get(ComplianceFrameworkConstant.FIELD_KEY)), lowered);
    }

    /**
     * Purpose:
     * Matches the key, the code, the title or the description of a requirement, partial and case ignored.
     *
     * Bigger picture:
     * Backs the search box of the requirement list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param keyword the search text, or null or blank for no filter
     * @return the search filter, or a no-op when the keyword is null or blank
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
     * Filters on the organization's applicability: true keeps the requirements without
     * a not-applicable row of the organization, false the ones with such a row.
     *
     * Bigger picture:
     * A requirement without a row is applicable, so the filter tests for a
     * not-applicable row with an EXISTS subquery instead of joining. Without an
     * organization nothing is excluded, so true matches every row and false none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the request's organization, whose rows are read
     * @param applicable true, false, or null for no filter
     * @return the applicability filter, or a no-op when applicable is null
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
     * Purpose:
     * Builds the composite specification of the requirement list.
     *
     * Bigger picture:
     * The one entry point the requirement query service calls; each absent filter adds
     * no condition.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the request's organization, whose applicability the applicable filter reads
     * @param request the query request containing filter criteria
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
