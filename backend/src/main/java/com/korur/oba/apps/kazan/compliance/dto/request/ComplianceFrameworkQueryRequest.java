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
 * Purpose:
 * Holds the query parameters for listing the compliance frameworks, the query of
 * GET /kazan/compliance/frameworks, served by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceFrameworkController#listFrameworks}.
 *
 * Bigger picture:
 * Not paged: there are a handful of frameworks. Sorting goes through
 * {@link QuerySortRequest}: sortBy takes key or name, the default is name, and any
 * other sortBy falls back to the default.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceFrameworkQueryRequest extends QuerySortRequest {

    // The only fields a client may sort by, so sortBy cannot reach other columns.
    private static final Set<String> SORTABLE_FIELDS = Set.of(ComplianceFrameworkConstant.FIELD_KEY,
            ComplianceFrameworkConstant.FIELD_NAME);

    // Exact key filter, case ignored, so the list holds at most one framework; null or blank means all.
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "ISO27001:2022")
    @Size(max = ComplianceFrameworkConstant.FRAMEWORK_KEY_MAX_LENGTH,
            message = ComplianceFrameworkConstant.FRAMEWORK_KEY_SIZE_MESSAGE)
    private String key;

    // Partial match on key or name, case ignored; null or blank means no search.
    @Schema(description = "Matches the key or the name, partial and case ignored", nullable = true, example = "27001")
    @Size(max = ComplianceFrameworkConstant.SEARCH_MAX_LENGTH, message = ComplianceFrameworkConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    /**
     * Purpose:
     * Names the entity whose fields the sort refers to.
     *
     * Bigger picture:
     * Lets {@link QuerySortRequest} check sort properties against {@link ComplianceFramework}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the framework entity class
     */
    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceFramework.class;
    }

    /**
     * Purpose:
     * Sorts frameworks by name when the client asks for no sort.
     *
     * Bigger picture:
     * Gives the framework picker a stable, readable order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the sort by name
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(ComplianceFrameworkConstant.FIELD_NAME);
    }

    /**
     * Purpose:
     * Maps a requested sortBy to an entity property, offering key and name only.
     *
     * Bigger picture:
     * Any other value returns null, which makes {@link QuerySortRequest} fall back to the default sort.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param requestedSortBy the sortBy the client sent
     * @return the property to sort by, or null when it is not offered
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        // Only key or name is offered as a sort, so a client cannot sort by a column the list does not show.
        if (SORTABLE_FIELDS.contains(requestedSortBy)) {
            return requestedSortBy;
        }
        // Any other value falls back to the default sort.
        return null;
    }
}
