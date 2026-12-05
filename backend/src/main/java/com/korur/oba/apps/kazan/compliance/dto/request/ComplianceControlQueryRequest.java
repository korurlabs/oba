package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;

/**
 * Query parameters for listing the controls of an organization.
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceControlQueryRequest {

    /**
     * Filter by workflow status. Null means all statuses.
     */
    @Schema(description = "Filter by workflow status", nullable = true, example = "IN_PROGRESS")
    private ComplianceControlStatus status;
}
