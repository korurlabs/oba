package com.korur.oba.apps.kazan.playbook.dto.request;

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
import com.korur.oba.apps.kazan.playbook.constant.PlaybookConstant;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * Purpose:
 * The filters and sort of the playbook list: a partial search, an exact key, the control a playbook carries out
 * and the order.
 *
 * Bigger picture:
 * Bound from the query string of the list endpoint; a lookup by key is this filter, not an endpoint of its own. The
 * control filter is how a control screen lists the playbooks behind it, the way it lists its tickets and risks, so
 * the compliance domain never reads playbooks itself. The list is unpaged, ordered by number unless sortBy says
 * otherwise, with the number and the ID as tie-break.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 */
@Getter
@Setter
@NoArgsConstructor
public class PlaybookQueryRequest extends QuerySortRequest {

    // The only fields a client may sort by under their own name; key is offered too and sorts by number.
    private static final Set<String> SORTABLE_FIELDS = Set.of(PlaybookConstant.FIELD_TITLE,
            PlaybookConstant.FIELD_UPDATED_AT);

    // Partial match on key or title, case ignored; null or blank means no search.
    @Schema(description = "Matches the key or the title, partial and case ignored", nullable = true,
            example = "database")
    @Size(max = PlaybookConstant.SEARCH_MAX_LENGTH, message = PlaybookConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    // Exact key filter, case ignored, so the list holds at most one playbook.
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "KPBK-01")
    @Size(max = PlaybookConstant.KEY_MAX_LENGTH, message = PlaybookConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    // Keeps the playbooks that carry out this control of the organization; a foreign or unknown control keeps none.
    @Schema(description = "Keep the playbooks that carry out this compliance control", nullable = true,
            example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
    private UUID controlId;

    /**
     * Purpose:
     * Names the entity whose fields sortBy is checked against.
     *
     * Bigger picture:
     * Read by {@link QuerySortRequest}, which refuses a sortBy that is no field of the playbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @return the playbook entity class
     */
    @Override
    protected Class<?> getSortEntityClass() {
        return Playbook.class;
    }

    /**
     * Purpose:
     * Orders the list by number when the client asks for no sort.
     *
     * Bigger picture:
     * The number follows creation, so the list reads KPBK-01, KPBK-02 and on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @return the default sort
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Order.asc(PlaybookConstant.FIELD_NUMBER));
    }

    /**
     * Purpose:
     * Turns the requested sortBy into the entity property to sort by, or null for one that is not offered.
     *
     * Bigger picture:
     * A key sorts by number, so KPBK-100 comes after KPBK-99 and a prefix change does not mix the order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param requestedSortBy the sortBy of the request
     * @return the property, or null when the field is not offered
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        // A key sorts by number, so KPBK-100 comes after KPBK-99.
        if (PlaybookConstant.SORT_BY_KEY.equals(requestedSortBy)) {
            return PlaybookConstant.FIELD_NUMBER;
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
     * Two playbooks with the same title keep a stable order between two reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @return the tie-break sort
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Order.asc(PlaybookConstant.FIELD_NUMBER), Sort.Order.asc(CommonConstant.ID));
    }
}
