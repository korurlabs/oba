package com.korur.oba.apps.kazan.backup.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupRunConstant;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStartedBy;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;
import com.korur.oba.dojo.dto.QueryRequest;

/**
 * Query parameters for the backup run list of an organization.
 *
 * Extends QueryRequest for page, amount, sortBy and sortDirection. sortBy takes startedAt,
 * finishedAt, startedBy, status, externalName or syncedAt; any other value, or none, sorts newest
 * first by start time.
 */
@Getter
@Setter
@NoArgsConstructor
public class BackupRunQueryRequest extends QueryRequest {

    /** The fields a client may sort by. */
    private static final Set<String> SORTABLE_FIELDS = Set.of(BackupRunConstant.FIELD_STARTED_AT,
            BackupRunConstant.FIELD_FINISHED_AT, BackupRunConstant.FIELD_STARTED_BY, BackupRunConstant.FIELD_STATUS,
            BackupRunConstant.FIELD_EXTERNAL_NAME, BackupRunConstant.FIELD_SYNCED_AT);

    /**
     * Filter by backup source, exact. Null means the runs of every source.
     */
    @Schema(description = "Filter by backup source id, exact", nullable = true,
            example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
    private UUID sourceId;

    /**
     * Filter by who started the run. Null means both.
     */
    @Schema(description = "Filter by who started the run", nullable = true, example = "SCHEDULED")
    private BackupRunStartedBy startedBy;

    /**
     * Filter by status. Null means every status.
     */
    @Schema(description = "Filter by status", nullable = true, example = "COMPLETED")
    private BackupRunStatus status;

    /**
     * Keep runs that started at or after this instant. Null means no lower bound.
     */
    @Schema(description = "Keep runs started at or after this ISO-8601 instant", nullable = true,
            example = "2026-12-01T00:00:00Z")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private Instant startedFrom;

    /**
     * Keep runs that started before this instant. Null means no upper bound.
     */
    @Schema(description = "Keep runs started before this ISO-8601 instant", nullable = true,
            example = "2026-12-05T00:00:00Z")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private Instant startedTo;

    @Override
    protected Class<?> getSortEntityClass() {
        return BackupRun.class;
    }

    /**
     * Newest first by start time, which every run has, also one in progress.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.DESC, BackupRunConstant.FIELD_STARTED_AT);
    }

    /**
     * Only the offered fields sort, so a sortBy cannot reach an attribute the list does not offer,
     * such as the organization.
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        // A field the list does not offer sorts by the default.
        if (!SORTABLE_FIELDS.contains(requestedSortBy)) {
            return null;
        }
        return requestedSortBy;
    }

    /**
     * Id descending, so runs with equal values keep one order across pages.
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Direction.DESC, BackupRunConstant.FIELD_ID);
    }
}
