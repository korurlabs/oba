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
import com.korur.oba.apps.kazan.backup.enums.BackupRunKind;
import com.korur.oba.apps.kazan.backup.constant.BackupRunConstant;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.dojo.dto.QueryRequest;

/**
 * Query parameters for the backup run list of an organization.
 *
 * Extends QueryRequest for page, amount, sortBy and sortDirection. sortBy takes completedAt, kind,
 * externalName or syncedAt; any other value, or none, sorts newest first by completion time.
 */
@Getter
@Setter
@NoArgsConstructor
public class BackupRunQueryRequest extends QueryRequest {

    /** The fields a client may sort by. */
    private static final Set<String> SORTABLE_FIELDS = Set.of(BackupRunConstant.FIELD_COMPLETED_AT, BackupRunConstant.FIELD_KIND,
            BackupRunConstant.FIELD_EXTERNAL_NAME, BackupRunConstant.FIELD_SYNCED_AT);


    /**
     * Filter by backup source, exact. Null means the runs of every source.
     */
    @Schema(description = "Filter by backup source id, exact", nullable = true,
            example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
    private UUID sourceId;

    /**
     * Filter by kind. Null means every kind.
     */
    @Schema(description = "Filter by kind", nullable = true, example = "FULL")
    private BackupRunKind kind;

    /**
     * Keep runs that completed at or after this instant. Null means no lower bound.
     */
    @Schema(description = "Keep runs completed at or after this ISO-8601 instant", nullable = true,
            example = "2026-12-01T00:00:00Z")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private Instant completedFrom;

    /**
     * Keep runs that completed before this instant. Null means no upper bound.
     */
    @Schema(description = "Keep runs completed before this ISO-8601 instant", nullable = true,
            example = "2026-12-05T00:00:00Z")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private Instant completedTo;

    @Override
    protected Class<?> getSortEntityClass() {
        return BackupRun.class;
    }

    /**
     * Newest first by completion time.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.DESC, BackupRunConstant.FIELD_COMPLETED_AT);
    }

    /**
     * Only the offered fields sort, so a sortBy cannot reach an attribute the list does not offer,
     * such as the organization.
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return SORTABLE_FIELDS.contains(requestedSortBy) ? requestedSortBy : null;
    }

    /**
     * Id descending, so runs with equal values keep one order across pages.
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Direction.DESC, BackupRunConstant.FIELD_ID);
    }
}
