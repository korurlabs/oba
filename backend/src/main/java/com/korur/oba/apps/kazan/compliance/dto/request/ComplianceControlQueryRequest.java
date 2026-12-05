package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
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

    /**
     * Filter by key, exact and case ignored, so the list holds at most one
     * control. Null or blank means all keys.
     */
    @Size(max = ComplianceControlConstant.KEY_MAX_LENGTH, message = ComplianceControlConstant.KEY_FILTER_SIZE_MESSAGE)
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "KCTL-23")
    private String key;
}
