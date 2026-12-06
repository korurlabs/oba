package com.korur.oba.apps.kazan.backup.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupRunConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.enums.BackupRunKind;

/**
 * JPA Specification builder for BackupRun entity queries.
 *
 * Every public builder starts with byOrganization, so a run is only ever listed within its own
 * organization, also when the request names a source of another one. Uses noOp() with
 * cb.conjunction() for null parameters to ensure correct AND chaining.
 */
public final class BackupRunSpecification {

    private BackupRunSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Returns a no-op specification that matches all records.
     * Uses cb.conjunction() which translates to SQL TRUE (or 1=1).
     *
     * WARNING: Do NOT use Specification.anyOf() here -- it matches NOTHING!
     */
    private static Specification<BackupRun> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Keeps the runs of one organization.
     * Returns a disjunction (SQL FALSE / match-nothing) if organizationId is null, so a missing
     * organization never lists the runs of every one.
     */
    private static Specification<BackupRun> byOrganization(UUID organizationId) {
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(BackupRunConstant.FIELD_ORGANIZATION_ID), organizationId);
    }

    /**
     * Filters by source, exact.
     * Returns no-op if sourceId is null.
     */
    private static Specification<BackupRun> bySource(UUID sourceId) {
        if (sourceId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(BackupRunConstant.FIELD_SOURCE_ID), sourceId);
    }

    /**
     * Filters by kind.
     * Returns no-op if kind is null.
     */
    private static Specification<BackupRun> byKind(BackupRunKind kind) {
        if (kind == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(BackupRunConstant.FIELD_KIND), kind);
    }

    /**
     * Keeps runs completed at or after the instant.
     * Returns no-op if from is null.
     */
    private static Specification<BackupRun> byCompletedFrom(Instant from) {
        if (from == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.greaterThanOrEqualTo(root.get(BackupRunConstant.FIELD_COMPLETED_AT), from);
    }

    /**
     * Keeps runs completed before the instant.
     * Returns no-op if to is null.
     */
    private static Specification<BackupRun> byCompletedTo(Instant to) {
        if (to == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.lessThan(root.get(BackupRunConstant.FIELD_COMPLETED_AT), to);
    }

    /**
     * Builds the composite specification of the run list: the runs of the organization, narrowed
     * by the request's source, kind and completion filters.
     *
     * @param organizationId the request's organization
     * @param request        the query request containing filter criteria
     * @return combined specification with all applicable filters
     */
    public static Specification<BackupRun> filterBy(UUID organizationId, BackupRunQueryRequest request) {
        Specification<BackupRun> spec = byOrganization(organizationId);
        if (request == null) {
            return spec;
        }
        return spec
                .and(bySource(request.getSourceId()))
                .and(byKind(request.getKind()))
                .and(byCompletedFrom(request.getCompletedFrom()))
                .and(byCompletedTo(request.getCompletedTo()));
    }
}
