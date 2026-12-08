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
import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.enums.CompliancePolicyStatus;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * Purpose:
 * Holds the query parameters for listing the policies of an organization.
 *
 * Bigger picture:
 * Not paged: a register holds tens of policies. The policy of one key, and the
 * policies that back one control, are read through this list too. Sorting goes through
 * {@link QuerySortRequest}: sortBy takes key (sorted by number), title, status,
 * reviewIntervalMonths, lastReviewedOn, nextReviewOn or updatedAt; any other value, or
 * none, sorts by number ascending, the order of the register.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Getter
@Setter
@NoArgsConstructor
public class CompliancePolicyQueryRequest extends QuerySortRequest {

    // The only fields a client may sort by under their own name; key is offered too and sorts by number.
    private static final Set<String> SORTABLE_FIELDS = Set.of(CompliancePolicyConstant.FIELD_TITLE,
            CompliancePolicyConstant.FIELD_STATUS, CompliancePolicyConstant.FIELD_REVIEW_INTERVAL_MONTHS,
            CompliancePolicyConstant.FIELD_LAST_REVIEWED_ON, CompliancePolicyConstant.FIELD_NEXT_REVIEW_ON,
            CompliancePolicyConstant.FIELD_UPDATED_AT);

    // Partial match on key or title, case ignored; null or blank means no search.
    @Schema(description = "Matches the key or the title, partial and case ignored", nullable = true,
            example = "access")
    @Size(max = CompliancePolicyConstant.SEARCH_MAX_LENGTH, message = CompliancePolicyConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    // Exact key filter, case ignored, so the list holds at most one policy.
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "KPOL-07")
    @Size(max = CompliancePolicyConstant.KEY_MAX_LENGTH, message = CompliancePolicyConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    // Keeps the policies in one lifecycle state; null means every status.
    @Schema(description = "Filter by status", nullable = true, example = "ACTIVE")
    private CompliancePolicyStatus status;

    // Exact owner role, case ignored, so a role sees the policies it owns.
    @Schema(description = "Filter by owner role, exact and case ignored", nullable = true, example = "CISO")
    @Size(max = CompliancePolicyConstant.OWNER_ROLE_MAX_LENGTH,
            message = CompliancePolicyConstant.OWNER_ROLE_FILTER_SIZE_MESSAGE)
    private String ownerRole;

    // Shows the policies that back one control, as the control detail does; null means all policies.
    @Schema(description = "Keep the policies linked to this control", nullable = true,
            example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
    private UUID controlId;

    // True keeps the active policies whose next review is due today or earlier; null or false adds no filter.
    @Schema(description = "Keep the active policies whose next review is due on or before today (UTC)",
            nullable = true, example = "true")
    private Boolean reviewDue;

    /**
     * Purpose:
     * Names the entity whose fields the sort refers to.
     *
     * Bigger picture:
     * Lets {@link QuerySortRequest} check sort properties against {@link CompliancePolicy}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the policy entity class
     */
    @Override
    protected Class<?> getSortEntityClass() {
        return CompliancePolicy.class;
    }

    /**
     * Purpose:
     * Sorts policies by number ascending when the client asks for no sort.
     *
     * Bigger picture:
     * The register reads in key order, which is how policies are cited.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the sort by number ascending
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Order.asc(CompliancePolicyConstant.FIELD_NUMBER));
    }

    /**
     * Purpose:
     * Maps a requested sortBy to an entity property, offering only the fields of
     * {@link #SORTABLE_FIELDS} plus key.
     *
     * Bigger picture:
     * key sorts by number, since the text of a key puts KPOL-100 before KPOL-99 and a
     * prefix change would mix the order. Any other value returns null, which makes
     * {@link QuerySortRequest} fall back to the default sort.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param requestedSortBy the sortBy the client sent
     * @return the property to sort by, or null when it is not offered
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        // A key sorts by number, so KPOL-100 comes after KPOL-99 and a prefix change does not mix the order.
        if (CompliancePolicyConstant.SORT_BY_KEY.equals(requestedSortBy)) {
            return CompliancePolicyConstant.FIELD_NUMBER;
        }

        // Only an offered field reaches the sort, so sortBy cannot order by any other column.
        if (SORTABLE_FIELDS.contains(requestedSortBy)) {
            return requestedSortBy;
        }
        return null;
    }

    /**
     * Purpose:
     * Orders rows that are equal on the requested sort.
     *
     * Bigger picture:
     * Number ascending before the id keeps equal rows in register order, so the list
     * does not reshuffle between two reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the tie-break sort by number, then id
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Order.asc(CompliancePolicyConstant.FIELD_NUMBER), Sort.Order.asc(CommonConstant.ID));
    }
}
