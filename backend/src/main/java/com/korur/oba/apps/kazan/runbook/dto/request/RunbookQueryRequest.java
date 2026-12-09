package com.korur.oba.apps.kazan.runbook.dto.request;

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
import com.korur.oba.apps.kazan.runbook.constant.RunbookConstant;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * Purpose:
 * The filters and sort of the runbook list: a partial search, an exact key and the order.
 *
 * Bigger picture:
 * Bound from the query string of the list endpoint; a lookup by key is this filter, not an endpoint of its own. The
 * list is unpaged, ordered by number unless sortBy says otherwise, with the number and the ID as tie-break.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Getter
@Setter
@NoArgsConstructor
public class RunbookQueryRequest extends QuerySortRequest {

    // The only fields a client may sort by under their own name; key is offered too and sorts by number.
    private static final Set<String> SORTABLE_FIELDS = Set.of(RunbookConstant.FIELD_TITLE,
            RunbookConstant.FIELD_UPDATED_AT);

    // Partial match on key or title, case ignored; null or blank means no search.
    @Schema(description = "Matches the key or the title, partial and case ignored", nullable = true,
            example = "restore")
    @Size(max = RunbookConstant.SEARCH_MAX_LENGTH, message = RunbookConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    // Exact key filter, case ignored, so the list holds at most one runbook.
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "KRBK-01")
    @Size(max = RunbookConstant.KEY_MAX_LENGTH, message = RunbookConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    /**
     * Purpose:
     * Names the entity whose fields sortBy is checked against.
     *
     * Bigger picture:
     * Read by {@link QuerySortRequest}, which refuses a sortBy that is no field of the runbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the runbook entity class
     */
    @Override
    protected Class<?> getSortEntityClass() {
        return Runbook.class;
    }

    /**
     * Purpose:
     * Orders the list by number when the client asks for no sort.
     *
     * Bigger picture:
     * The number follows creation, so the list reads KRBK-01, KRBK-02 and on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the default sort
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Order.asc(RunbookConstant.FIELD_NUMBER));
    }

    /**
     * Purpose:
     * Turns the requested sortBy into the entity property to sort by, or null for one that is not offered.
     *
     * Bigger picture:
     * A key sorts by number, so KRBK-100 comes after KRBK-99 and a prefix change does not mix the order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param requestedSortBy the sortBy of the request
     * @return the property, or null when the field is not offered
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        // A key sorts by number, so KRBK-100 comes after KRBK-99.
        if (RunbookConstant.SORT_BY_KEY.equals(requestedSortBy)) {
            return RunbookConstant.FIELD_NUMBER;
        }

        // Only an offered field reaches the sort, so sortBy cannot order by any other column.
        if (SORTABLE_FIELDS.contains(requestedSortBy)) {
            return requestedSortBy;
        }
        return null;
    }

    /**
     * Purpose:
     * Breaks ties of the requested sort by number, then ID.
     *
     * Bigger picture:
     * Two runbooks with the same title keep a stable order between two reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the tie-break sort
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Order.asc(RunbookConstant.FIELD_NUMBER), Sort.Order.asc(CommonConstant.ID));
    }
}
