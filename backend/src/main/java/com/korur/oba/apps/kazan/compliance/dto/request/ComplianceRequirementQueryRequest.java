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
 * Purpose:
 * Holds the query parameters for listing requirements as the rows of an
 * organization's Statement of Applicability, the query of GET /kazan/compliance/requirements,
 * served by {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRequirementController#listRequirements}.
 *
 * Bigger picture:
 * Not paged: a framework has about a hundred requirements. Sorting goes through
 * {@link QuerySortRequest}: sortBy takes code or title; the default is framework key, then code. Codes
 * compare in natural order (A.5.2 before A.5.10) through the column's collation.
 * Any other sortBy falls back to the default.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceRequirementQueryRequest extends QuerySortRequest {

    // The only fields a client may sort by, so sortBy cannot reach other columns.
    private static final Set<String> SORTABLE_FIELDS = Set.of(ComplianceFrameworkConstant.FIELD_CODE,
            ComplianceFrameworkConstant.FIELD_TITLE);

    // Exact framework key filter, case ignored; null or blank means every framework.
    @Schema(description = "Filter by framework key, exact and case ignored", nullable = true,
            example = "ISO27001:2022")
    @Size(max = ComplianceFrameworkConstant.FRAMEWORK_KEY_MAX_LENGTH,
            message = ComplianceFrameworkConstant.FRAMEWORK_KEY_SIZE_MESSAGE)
    private String frameworkKey;

    // Exact requirement key filter, case ignored, so the list holds at most one row; null or blank means all.
    @Schema(description = "Filter by requirement key, exact and case ignored", nullable = true,
            example = "ISO27001:2022/A.8.13")
    @Size(max = ComplianceFrameworkConstant.REQUIREMENT_KEY_MAX_LENGTH,
            message = ComplianceFrameworkConstant.REQUIREMENT_KEY_SIZE_MESSAGE)
    private String key;

    // Partial match on key, code, title or description, case ignored; null or blank means no search.
    @Schema(description = "Matches the key, the code, the title or the description, partial and case ignored",
            nullable = true, example = "backup")
    @Size(max = ComplianceFrameworkConstant.SEARCH_MAX_LENGTH, message = ComplianceFrameworkConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    // True keeps applicable requirements (no row, or a row that says so), false the excluded ones; null both.
    @Schema(description = "true: requirements that apply to the organization; false: the ones set as not applicable",
            nullable = true, example = "false")
    private Boolean applicable;

    /**
     * Purpose:
     * Names the entity whose fields the sort refers to.
     *
     * Bigger picture:
     * Lets {@link QuerySortRequest} check sort properties against {@link ComplianceRequirement}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the requirement entity class
     */
    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceRequirement.class;
    }

    /**
     * Purpose:
     * Sorts requirements by framework key, then code, when the client asks for no sort.
     *
     * Bigger picture:
     * Matches the document order of the framework, since codes compare in natural order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the sort by framework key and code
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(ComplianceFrameworkConstant.FIELD_FRAMEWORK_ID, ComplianceFrameworkConstant.FIELD_CODE);
    }

    /**
     * Purpose:
     * Maps a requested sortBy to an entity property, offering code and title only.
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
        // Only code or title is offered as a sort, so a client cannot sort by a column the list does not show.
        if (SORTABLE_FIELDS.contains(requestedSortBy)) {
            return requestedSortBy;
        }
        // Any other value falls back to the default sort.
        return null;
    }
}
