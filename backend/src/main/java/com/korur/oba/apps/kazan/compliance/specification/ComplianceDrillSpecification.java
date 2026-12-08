package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party

// 3. Java SDK
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDrillConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceDrillQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDrill;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDrillType;

/**
 * Purpose:
 * Builds the filter of the drill list from its query request: the organization, a partial search, an exact key, the
 * type, the risk, the playbook and the overdue state.
 *
 * Bigger picture:
 * Every filter is null-guarded and ANDed, so a request without filters lists every live drill of the
 * organization. The soft delete mapping of the entity already leaves deleted drills out.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class ComplianceDrillSpecification {

    /**
     * Purpose:
     * Prevents instantiation of this utility class.
     *
     * Bigger picture:
     * The class is only ever used through its static methods.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    private ComplianceDrillSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Purpose:
     * A condition that keeps every row, for a filter the request leaves empty.
     *
     * Bigger picture:
     * Lets every filter return a specification, so filterBy ANDs them without null checks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return a condition that is always true
     */
    private static Specification<ComplianceDrill> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Purpose:
     * Keeps the drills of one organization.
     *
     * Bigger picture:
     * The tenant filter every list starts from; without an organization nothing is listed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @return the organization condition
     */
    private static Specification<ComplianceDrill> byOrganization(UUID organizationId) {
        // Without an organization we must not fall back to "all organizations"; we return nothing instead.
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceDrillConstant.FIELD_ORGANIZATION_ID),
                organizationId);
    }

    /**
     * Purpose:
     * Keeps the one drill with exactly this key, case ignored.
     *
     * Bigger picture:
     * How a client looks a drill up by its key; keys are stored upper case.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param key the key filter, or null
     * @return the key condition
     */
    private static Specification<ComplianceDrill> byKey(String key) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(ComplianceDrillConstant.FIELD_KEY), storedKey);
    }

    /**
     * Purpose:
     * Keeps the drills whose key or title holds the search text, case ignored.
     *
     * Bigger picture:
     * The LIKE wildcards a user types are escaped, so a percent or underscore matches itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param keyword the search text, or null
     * @return the search condition
     */
    private static Specification<ComplianceDrill> bySearch(String keyword) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(ComplianceDrillConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        ComplianceDrillConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = ComplianceDrillConstant.LIKE_WILDCARD + escaped + ComplianceDrillConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(ComplianceDrillConstant.FIELD_KEY)), pattern,
                        ComplianceDrillConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceDrillConstant.FIELD_TITLE)), pattern,
                        ComplianceDrillConstant.LIKE_ESCAPE));
    }

    /**
     * Purpose:
     * Keeps the drills of one type.
     *
     * Bigger picture:
     * Lets the register show, say, only the backup restores.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param type the type filter, or null
     * @return the type condition
     */
    private static Specification<ComplianceDrill> byType(ComplianceDrillType type) {
        // An absent filter adds no condition, so the list is not narrowed by it.
        if (type == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceDrillConstant.FIELD_TYPE), type);
    }

    /**
     * Purpose:
     * Keeps the drills that test one risk.
     *
     * Bigger picture:
     * Lets a client list the drills that test one risk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param riskId the risk filter, or null
     * @return the risk condition
     */
    private static Specification<ComplianceDrill> byRisk(UUID riskId) {
        // An absent filter adds no condition, so the list is not narrowed by it.
        if (riskId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceDrillConstant.FIELD_RISK_ID), riskId);
    }

    /**
     * Purpose:
     * Keeps the drills that exercise one playbook.
     *
     * Bigger picture:
     * Lets the playbook screen show which drills use the playbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param playbookId the playbook filter, or null
     * @return the playbook condition
     */
    private static Specification<ComplianceDrill> byPlaybook(UUID playbookId) {
        // An absent filter adds no condition, so the list is not narrowed by it.
        if (playbookId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceDrillConstant.FIELD_PLAYBOOK_ID), playbookId);
    }

    /**
     * Purpose:
     * Keeps the overdue drills, or the drills that are not overdue.
     *
     * Bigger picture:
     * A drill is overdue when its next due day is before today in UTC; a drill without a due day is never overdue,
     * so it belongs to the drills that are not.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param overdue true for the overdue drills, false for the others, null for both
     * @param today   today's date in UTC
     * @return the overdue condition
     */
    private static Specification<ComplianceDrill> byOverdue(Boolean overdue, LocalDate today) {
        // An absent filter adds no condition, so the list is not narrowed by it.
        if (overdue == null) {
            return noOp();
        }
        // The overdue drills have a due day before today.
        if (overdue) {
            return (root, query, cb) -> cb.lessThan(root.get(ComplianceDrillConstant.FIELD_NEXT_DUE_ON), today);
        }
        // The others have no due day, or one today or later.
        return (root, query, cb) -> cb.or(
                cb.isNull(root.get(ComplianceDrillConstant.FIELD_NEXT_DUE_ON)),
                cb.greaterThanOrEqualTo(root.get(ComplianceDrillConstant.FIELD_NEXT_DUE_ON), today));
    }

    /**
     * Purpose:
     * Combines every filter of the request with the organization.
     *
     * Bigger picture:
     * The one entry point of the drill list query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param request        the filters, or null for none
     * @param today          today's date in UTC, which the overdue filter compares with
     * @return the combined condition
     */
    public static Specification<ComplianceDrill> filterBy(UUID organizationId, ComplianceDrillQueryRequest request,
                                                          LocalDate today) {
        Specification<ComplianceDrill> spec = byOrganization(organizationId);
        // Without a query request only the organization filter applies.
        if (request == null) {
            return spec;
        }
        return spec
                .and(byKey(request.getKey()))
                .and(bySearch(request.getSearch()))
                .and(byType(request.getType()))
                .and(byRisk(request.getRiskId()))
                .and(byPlaybook(request.getPlaybookId()))
                .and(byOverdue(request.getOverdue(), today));
    }
}
