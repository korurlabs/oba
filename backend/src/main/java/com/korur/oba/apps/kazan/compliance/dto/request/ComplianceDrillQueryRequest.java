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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDrillConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDrill;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDrillType;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * Purpose:
 * The filters and sort of the drill list: a partial search, an exact key, the type, the risk, the playbook, the
 * overdue state and the order.
 *
 * Bigger picture:
 * Bound from the query string of the list endpoint; a lookup by key, risk or playbook is this filter, not an endpoint
 * of its own. The list is unpaged, ordered by number unless sortBy says otherwise, with the number and the ID as
 * tie-break.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceDrillQueryRequest extends QuerySortRequest {

    // The only fields a client may sort by under their own name; key is offered too and sorts by number.
    private static final Set<String> SORTABLE_FIELDS = Set.of(ComplianceDrillConstant.FIELD_TITLE,
            ComplianceDrillConstant.FIELD_NEXT_DUE_ON);

    // Partial match on key or title, case ignored; null or blank means no search.
    @Schema(description = "Matches the key or the title, partial and case ignored", nullable = true,
            example = "restore")
    @Size(max = ComplianceDrillConstant.SEARCH_MAX_LENGTH, message = ComplianceDrillConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    // Exact key filter, case ignored, so the list holds at most one drill.
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "KDRL-01")
    @Size(max = ComplianceDrillConstant.KEY_MAX_LENGTH, message = ComplianceDrillConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    // Keeps the drills of one kind; null means every kind.
    @Schema(description = "Filter by type", nullable = true, example = "BACKUP_RESTORE")
    private ComplianceDrillType type;

    // Keeps the drills that test one risk; null means every risk.
    @Schema(description = "Filter by the risk the drill tests", nullable = true,
            example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
    private UUID riskId;

    // Keeps the drills that exercise one playbook; null means every playbook.
    @Schema(description = "Filter by the playbook the drill exercises", nullable = true,
            example = "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d")
    private UUID playbookId;

    // True keeps the drills due before today (UTC), false those not overdue; null means both.
    @Schema(description = "True keeps drills whose next due date is before today (UTC); false keeps the others, "
            + "drills without a due date included", nullable = true, example = "true")
    private Boolean overdue;

    /**
     * Purpose:
     * Names the entity whose fields sortBy is checked against.
     *
     * Bigger picture:
     * Read by {@link QuerySortRequest}, which refuses a sortBy that is no field of the drill.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the drill entity class
     */
    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceDrill.class;
    }

    /**
     * Purpose:
     * Orders the list by number when the client asks for no sort.
     *
     * Bigger picture:
     * The number follows creation, so the list reads KDRL-01, KDRL-02 and on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the default sort
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Order.asc(ComplianceDrillConstant.FIELD_NUMBER));
    }

    /**
     * Purpose:
     * Turns the requested sortBy into the entity property to sort by, or null for one that is not offered.
     *
     * Bigger picture:
     * A key sorts by number, so KDRL-100 comes after KDRL-99 and a prefix change does not mix the order.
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
        // A key sorts by number, so KDRL-100 comes after KDRL-99.
        if (ComplianceDrillConstant.SORT_BY_KEY.equals(requestedSortBy)) {
            return ComplianceDrillConstant.FIELD_NUMBER;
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
     * Two drills due on the same day keep a stable order between two reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the tie-break sort
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Order.asc(ComplianceDrillConstant.FIELD_NUMBER), Sort.Order.asc(CommonConstant.ID));
    }
}
