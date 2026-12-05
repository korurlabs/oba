package com.korur.oba.apps.kazan.backup.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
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

    /**
     * Matches the name or the server name, partial and case ignored. Null or blank means no search.
     */
    @Schema(description = "Matches the name or the server name, partial and case ignored", nullable = true,
            example = "prod")
    @Size(max = BackupSourceConstant.SEARCH_MAX_LENGTH, message = BackupSourceConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    /**
     * Filter by status. Null means all statuses.
     */
    @Schema(description = "Filter by status", nullable = true, example = "STALE")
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
}
