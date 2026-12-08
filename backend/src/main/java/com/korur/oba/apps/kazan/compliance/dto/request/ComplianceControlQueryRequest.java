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
 * Purpose:
 * Carries the search and filters of the control list of an organization, the query of
 * GET /kazan/compliance/controls, served by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceControlController#listControls}.
 *
 * Bigger picture:
 * The list keeps one fixed order, category then number, so a sortBy is not
 * offered and falls back to it. PostgreSQL orders the category enum as declared,
 * and an ascending sort puts null, the uncategorized controls, last. The filters
 * become a query in
 * {@link com.korur.oba.apps.kazan.compliance.specification.ComplianceControlSpecification}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-25
 * @updated 2026-12-06
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceControlQueryRequest extends QuerySortRequest {

    // Text to find in the key or the name, partial and case ignored; null or blank means no search.
    @Schema(description = "Matches the key or the name, partial and case ignored", nullable = true, example = "KCTL-2")
    @Size(max = ComplianceControlConstant.SEARCH_MAX_LENGTH, message = ComplianceControlConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    // Exact key, case ignored, so the list holds at most one control; null or blank means all keys.
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "KCTL-23")
    @Size(max = ComplianceControlConstant.KEY_MAX_LENGTH, message = ComplianceControlConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    // Workflow status to keep; null means all statuses.
    @Schema(description = "Filter by workflow status", nullable = true, example = "IN_PROGRESS")
    private ComplianceControlStatus status;

    /**
     * Purpose:
     * Names the entity whose fields a sort may use.
     *
     * Bigger picture:
     * {@link com.korur.oba.dojo.dto.QuerySortRequest} checks sort fields against this
     * class, so a sort can only name a real field of {@link ComplianceControl}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @return the control entity class
     */
    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceControl.class;
    }

    /**
     * Purpose:
     * Gives the one order of the control list: category, then number.
     *
     * Bigger picture:
     * Matches the order of
     * {@link com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository#findByOrganizationIdOrderByCategoryAscNumberAsc},
     * which the score services read, so every view of the controls uses one order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @return the sort by category and number, both ascending
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(ComplianceControlConstant.FIELD_CATEGORY, ComplianceControlConstant.FIELD_NUMBER);
    }

    /**
     * Purpose:
     * Refuses every requested sort field, so the list keeps its one fixed order.
     *
     * Bigger picture:
     * Returning null makes {@link com.korur.oba.dojo.dto.QuerySortRequest} fall back
     * to {@link #defaultSort()}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-25
     * @updated 2026-12-06
     * @param requestedSortBy the sort field the client asked for, ignored
     * @return null, since no field is offered
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
