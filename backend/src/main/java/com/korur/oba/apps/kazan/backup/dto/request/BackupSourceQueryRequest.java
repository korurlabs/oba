package com.korur.oba.apps.kazan.backup.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * Query parameters for listing the backup sources of an organization.
 *
 * Extends QuerySortRequest for sortBy and sortDirection; the list is not paged. sortBy takes name,
 * status, lastBackupAt, lastSyncedAt, retentionDays or createdAt; any other value sorts by name.
 */
@Getter
@Setter
@NoArgsConstructor
public class BackupSourceQueryRequest extends QuerySortRequest {

    /** The fields a client may sort by. */
    private static final Set<String> SORTABLE_FIELDS = Set.of(BackupSourceConstant.FIELD_NAME, BackupSourceConstant.FIELD_STATUS,
            BackupSourceConstant.FIELD_LAST_BACKUP_AT, BackupSourceConstant.FIELD_LAST_SYNCED_AT,
            BackupSourceConstant.FIELD_RETENTION_DAYS, BackupSourceConstant.FIELD_CREATED_AT);


    /**
     * Matches the name or the resource name, partial and case ignored; the resource name is the asset's when the
     * source has one. Null or blank means no search.
     */
    @Schema(description = "Matches the name or the resource name, partial and case ignored", nullable = true,
            example = "prod")
    @Size(max = BackupSourceConstant.SEARCH_MAX_LENGTH, message = BackupSourceConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    /**
     * Filter by status. Null means all statuses.
     */
    @Schema(description = "Filter by status", nullable = true, example = "NEEDS_ATTENTION")
    private BackupSourceStatus status;

    /**
     * Filter by Azure connection, exact. Null means all connections.
     */
    @Schema(description = "Filter by Azure connection id, exact", nullable = true,
            example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
    private UUID connectionId;

    /**
     * Filter by system. Null means all systems.
     */
    @Schema(description = "Filter by system", nullable = true, example = "AZURE_POSTGRESQL_FLEXIBLE")
    private BackupSystem system;

    /**
     * Filter by the compliance asset the source is read through, exact. Null means all assets.
     */
    @Schema(description = "Filter by compliance asset id, exact", nullable = true,
            example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
    private UUID assetId;

    /**
     * True keeps the sources discovery has not matched to an asset yet, false those that have one. Null means both.
     */
    @Schema(description = "True keeps the sources without an asset, false those with one", nullable = true,
            example = "true")
    private Boolean assetMissing;

    @Override
    protected Class<?> getSortEntityClass() {
        return BackupSource.class;
    }

    /**
     * By name.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.ASC, BackupSourceConstant.FIELD_NAME);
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
     * Name then id, so sources with equal values keep one order; name is skipped when the sort has it.
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Order.asc(BackupSourceConstant.FIELD_NAME), Sort.Order.asc(BackupSourceConstant.FIELD_ID));
    }
}
