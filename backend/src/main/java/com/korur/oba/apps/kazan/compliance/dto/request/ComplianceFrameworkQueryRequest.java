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
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * Query parameters for listing the compliance frameworks. Not paged: there are a
 * handful of frameworks.
 *
 * sortBy takes key or name; the default is name. Any other sortBy falls back to the
 * default.
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceFrameworkQueryRequest extends QuerySortRequest {

    private static final Set<String> SORTABLE_FIELDS = Set.of(ComplianceFrameworkConstant.FIELD_KEY,
            ComplianceFrameworkConstant.FIELD_NAME);

    /**
     * Filter by key, exact and case ignored, so the list holds at most one framework.
     * Null or blank means all keys.
     */
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "ISO27001:2022")
    @Size(max = ComplianceFrameworkConstant.FRAMEWORK_KEY_MAX_LENGTH,
            message = ComplianceFrameworkConstant.FRAMEWORK_KEY_SIZE_MESSAGE)
    private String key;

    /**
     * Matches the key or the name, partial and case ignored. Null or blank means no
     * search.
     */
    @Schema(description = "Matches the key or the name, partial and case ignored", nullable = true, example = "27001")
    @Size(max = ComplianceFrameworkConstant.SEARCH_MAX_LENGTH, message = ComplianceFrameworkConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceFramework.class;
    }

    @Override
    protected Sort defaultSort() {
        return Sort.by(ComplianceFrameworkConstant.FIELD_NAME);
    }

    /**
     * Offers key and name only.
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        if (SORTABLE_FIELDS.contains(requestedSortBy)) {
            return requestedSortBy;
        }
        return null;
    }
}
