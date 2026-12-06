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
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * Query parameters for listing requirements as the rows of an organization's
 * Statement of Applicability. Not paged: a framework has about a hundred
 * requirements.
 *
 * sortBy takes code or title; the default is framework key, then code. Codes
 * compare in natural order (A.5.2 before A.5.10) through the column's collation.
 * Any other sortBy falls back to the default.
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceRequirementQueryRequest extends QuerySortRequest {

    private static final Set<String> SORTABLE_FIELDS = Set.of(ComplianceFrameworkConstant.FIELD_CODE,
            ComplianceFrameworkConstant.FIELD_TITLE);

    /**
     * Filter by framework key, exact and case ignored. Null or blank means every
     * framework.
     */
    @Schema(description = "Filter by framework key, exact and case ignored", nullable = true,
            example = "ISO27001:2022")
    @Size(max = ComplianceFrameworkConstant.FRAMEWORK_KEY_MAX_LENGTH,
            message = ComplianceFrameworkConstant.FRAMEWORK_KEY_SIZE_MESSAGE)
    private String frameworkKey;

    /**
     * Filter by requirement key, exact and case ignored, so the list holds at most
     * one requirement. Null or blank means all keys.
     */
    @Schema(description = "Filter by requirement key, exact and case ignored", nullable = true,
            example = "ISO27001:2022/A.8.13")
    @Size(max = ComplianceFrameworkConstant.REQUIREMENT_KEY_MAX_LENGTH,
            message = ComplianceFrameworkConstant.REQUIREMENT_KEY_SIZE_MESSAGE)
    private String key;

    /**
     * Matches the key, the code, the title or the description, partial and case
     * ignored. Null or blank means no search.
     */
    @Schema(description = "Matches the key, the code, the title or the description, partial and case ignored",
            nullable = true, example = "backup")
    @Size(max = ComplianceFrameworkConstant.SEARCH_MAX_LENGTH, message = ComplianceFrameworkConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    /**
     * true keeps the requirements that apply to the organization (no row, or a row
     * that says so); false keeps the ones set as not applicable. Null means both.
     */
    @Schema(description = "true: requirements that apply to the organization; false: the ones set as not applicable",
            nullable = true, example = "false")
    private Boolean applicable;

    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceRequirement.class;
    }

    @Override
    protected Sort defaultSort() {
        return Sort.by(ComplianceFrameworkConstant.FIELD_FRAMEWORK_KEY, ComplianceFrameworkConstant.FIELD_CODE);
    }

    /**
     * Offers code and title only.
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        if (SORTABLE_FIELDS.contains(requestedSortBy)) {
            return requestedSortBy;
        }
        return null;
    }
}
