package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * Query parameters for listing the controls of an organization.
 *
 * The list keeps one fixed order, category then number, so a sortBy is not
 * offered and falls back to it. PostgreSQL orders the category enum as declared,
 * and an ascending sort puts null, the uncategorized controls, last.
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceControlQueryRequest extends QuerySortRequest {

    /**
     * Matches the key or the name, partial and case ignored. Null or blank means
     * no search.
     */
    @Schema(description = "Matches the key or the name, partial and case ignored", nullable = true, example = "KCTL-2")
    @Size(max = ComplianceControlConstant.SEARCH_MAX_LENGTH, message = ComplianceControlConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    /**
     * Filter by key, exact and case ignored, so the list holds at most one
     * control. Null or blank means all keys.
     */
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "KCTL-23")
    @Size(max = ComplianceControlConstant.KEY_MAX_LENGTH, message = ComplianceControlConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    /**
     * Filter by workflow status. Null means all statuses.
     */
    @Schema(description = "Filter by workflow status", nullable = true, example = "IN_PROGRESS")
    private ComplianceControlStatus status;

    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceControl.class;
    }

    /**
     * Category, then number, the order of the repository's
     * findByOrganizationIdOrderByCategoryAscNumberAsc.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(ComplianceControlConstant.FIELD_CATEGORY, ComplianceControlConstant.FIELD_NUMBER);
    }

    /**
     * No field is offered: the list keeps its one fixed order.
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
