package com.korur.oba.apps.otak.fact.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

// 3. Java SDK
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.constant.FactConstant;
import com.korur.oba.apps.otak.fact.dto.request.FactQueryRequest;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;

/**
 * Purpose:
 * Builds the conditions of the facts list: the organization, and the optional filters of {@link FactQueryRequest} on
 * the status and the end date of the versions of a fact.
 *
 * Bigger picture:
 * The organization separates tenants, so it always applies. The status and end date live on {@link FactVersion}, and a
 * fact has several versions. Each filter therefore asks whether a matching version exists instead of joining the
 * versions, so a fact comes once and the page totals count facts.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
public final class FactSpecification {

    private FactSpecification() {
    }

    /**
     * Combines the organization and the filters of the request with AND; an absent filter narrows nothing.
     * Today is a parameter, so that every filter of one request uses the same day.
     *
     * @param organizationId the organization whose facts are listed
     * @param request        the filters of the list
     * @param today          the current day in UTC
     * @return the condition that a listed fact meets
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     */
    public static Specification<Fact> filterBy(UUID organizationId, FactQueryRequest request, LocalDate today) {
        return belongsToOrganization(organizationId)
                .and(hasVersionInStatus(request.getStatus()))
                .and(endsWithinDays(request.getEndsWithinDays(), today))
                .and(hasEnded(request.getEnded(), today));
    }

    // Matches every fact, so that an absent filter has no effect when it is joined with AND.
    private static Specification<Fact> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    // Has no "no filter" case, as that would list the facts of every organization.
    private static Specification<Fact> belongsToOrganization(UUID organizationId) {
        return (root, query, cb) -> cb.equal(root.get(FactConstant.FIELD_ORGANIZATION_ID), organizationId);
    }

    // Any version counts, not only the newest, so an approved fact with an open proposal matches both statuses.
    private static Specification<Fact> hasVersionInStatus(FactStatus status) {
        if (status == null) {
            return noOp();
        }
        return (root, query, cb) -> {
            Subquery<UUID> matchingVersion = query.subquery(UUID.class);
            Root<FactVersion> version = matchingVersion.from(FactVersion.class);
            matchingVersion.select(version.get(FactConstant.FIELD_ID))
                    .where(isVersionOfFactInStatus(root, version, cb, status));
            return cb.exists(matchingVersion);
        };
    }

    // Both days are included, as a fact still holds on its end date. Only the approved version holds at all.
    private static Specification<Fact> endsWithinDays(Integer days, LocalDate today) {
        if (days == null) {
            return noOp();
        }
        LocalDate lastDay = today.plusDays(days);
        return (root, query, cb) -> {
            Subquery<UUID> endingVersion = query.subquery(UUID.class);
            Root<FactVersion> version = endingVersion.from(FactVersion.class);
            endingVersion.select(version.get(FactConstant.FIELD_ID))
                    .where(isVersionOfFactInStatus(root, version, cb, FactStatus.APPROVED),
                            cb.between(version.<LocalDate>get(FactConstant.FIELD_END_DATE), today, lastDay));
            return cb.exists(endingVersion);
        };
    }

    // Only true filters: false means the same as absent, not "facts that have not ended".
    private static Specification<Fact> hasEnded(Boolean ended, LocalDate today) {
        if (!Boolean.TRUE.equals(ended)) {
            return noOp();
        }
        return (root, query, cb) -> {
            Subquery<UUID> endedVersion = query.subquery(UUID.class);
            Root<FactVersion> version = endedVersion.from(FactVersion.class);
            endedVersion.select(version.get(FactConstant.FIELD_ID))
                    .where(isVersionOfFactInStatus(root, version, cb, FactStatus.APPROVED),
                            cb.lessThan(version.<LocalDate>get(FactConstant.FIELD_END_DATE), today));
            return cb.exists(endedVersion);
        };
    }

    // Ties a version to the fact of the outer query, without which any fact's version would make every fact match.
    private static Predicate isVersionOfFactInStatus(Root<Fact> fact, Root<FactVersion> version, CriteriaBuilder cb,
                                                     FactStatus status) {
        return cb.and(
                cb.equal(version.get(FactConstant.FIELD_FACT).get(FactConstant.FIELD_ID),
                        fact.get(FactConstant.FIELD_ID)),
                cb.equal(version.get(FactConstant.FIELD_STATUS), status));
    }
}
