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
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * Purpose:
 * Holds the query parameters for listing the risks of an organization.
 *
 * Bigger picture:
 * Not paged: a register holds tens of risks. Sorting goes through
 * {@link QuerySortRequest}: sortBy takes key (sorted by number), title, score,
 * likelihood, impact, status, treatment, updatedAt or nextReviewOn; any other value, or none, sorts by
 * score descending, then number ascending, so the worst come first.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-09
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceRiskQueryRequest extends QuerySortRequest {

    // The only fields a client may sort by under their own name; key is offered too and sorts by number.
    private static final Set<String> SORTABLE_FIELDS = Set.of(ComplianceRiskConstant.FIELD_TITLE,
            ComplianceRiskConstant.FIELD_SCORE, ComplianceRiskConstant.FIELD_LIKELIHOOD,
            ComplianceRiskConstant.FIELD_IMPACT, ComplianceRiskConstant.FIELD_STATUS,
            ComplianceRiskConstant.FIELD_TREATMENT, ComplianceRiskConstant.FIELD_UPDATED_AT,
            ComplianceRiskConstant.FIELD_NEXT_REVIEW_ON);

    // Partial match on key or title, case ignored; null or blank means no search.
    @Schema(description = "Matches the key or the title, partial and case ignored", nullable = true,
            example = "access")
    @Size(max = ComplianceRiskConstant.SEARCH_MAX_LENGTH, message = ComplianceRiskConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    // Exact key filter, case ignored, so the list holds at most one risk.
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "KRSK-07")
    @Size(max = ComplianceRiskConstant.KEY_MAX_LENGTH, message = ComplianceRiskConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    // Keeps the risks in one lifecycle state; null means every status.
    @Schema(description = "Filter by status", nullable = true, example = "OPEN")
    private ComplianceRiskStatus status;

    // Keeps the risks handled by one treatment option; null means every option.
    @Schema(description = "Filter by treatment option", nullable = true, example = "REDUCTION")
    private ComplianceRiskTreatment treatment;

    // Separates drafts and risks under review from risks the owners approved; null means every state.
    @Schema(description = "Filter by approval", nullable = true, example = "IN_REVIEW")
    private ComplianceRiskApproval approval;

    // True keeps the risks whose next review is before today on the business calendar (Istanbul) or was never
    // planned, false the others; null means every risk.
    @Schema(description = "True keeps the risks whose nextReviewOn is null or before today (Istanbul business day); "
            + "false keeps the others; absent keeps every risk", nullable = true, example = "true")
    private Boolean reviewOverdue;

    // Exact owner role, case ignored, so a role sees the risks it owns.
    @Schema(description = "Filter by owner role, exact and case ignored", nullable = true, example = "CISO")
    @Size(max = ComplianceRiskConstant.OWNER_ROLE_MAX_LENGTH,
            message = ComplianceRiskConstant.OWNER_ROLE_FILTER_SIZE_MESSAGE)
    private String ownerRole;

    // Shows the risks to one asset, as the asset detail does; null means all risks.
    @Schema(description = "Keep the risks linked to this asset", nullable = true,
            example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
    private UUID assetId;

    // Shows the risks one control treats, as the control detail does; null means all risks.
    @Schema(description = "Keep the risks linked to this control", nullable = true,
            example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
    private UUID controlId;

    // Shows the risks one requirement answers through the controls that meet it, as the requirement detail does;
    // null means all risks.
    @Schema(description = "Keep the risks with a linked control that meets this requirement", nullable = true,
            example = "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e")
    private UUID requirementId;

    // Shows the risks one vulnerability feeds, as the vulnerability detail does; null means all risks.
    @Schema(description = "Keep the risks linked to this vulnerability", nullable = true,
            example = "5b2e7c9a-1d3f-4a6b-8c0d-2e4f6a8b0c1d")
    private UUID vulnerabilityId;

    /**
     * Purpose:
     * Names the entity whose fields the sort refers to.
     *
     * Bigger picture:
     * Lets {@link QuerySortRequest} check sort properties against {@link ComplianceRisk}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the risk entity class
     */
    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceRisk.class;
    }

    /**
     * Purpose:
     * Sorts risks by score descending, then number ascending, when the client asks for
     * no sort.
     *
     * Bigger picture:
     * The worst risks come first, which is the order a risk owner works the register in.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the sort by score descending, then number ascending
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Order.desc(ComplianceRiskConstant.FIELD_SCORE),
                Sort.Order.asc(ComplianceRiskConstant.FIELD_NUMBER));
    }

    /**
     * Purpose:
     * Maps a requested sortBy to an entity property, offering only the fields of
     * {@link #SORTABLE_FIELDS} plus key.
     *
     * Bigger picture:
     * key sorts by number, since the text of a key puts KRSK-100 before KRSK-99 and a
     * prefix change would mix the order. Any other value returns null, which makes
     * {@link QuerySortRequest} fall back to the default sort.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param requestedSortBy the sortBy the client sent
     * @return the property to sort by, or null when it is not offered
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        // A key sorts by number, so KRSK-100 comes after KRSK-99 and a prefix change does not mix the order.
        if (ComplianceRiskConstant.SORT_BY_KEY.equals(requestedSortBy)) {
            return ComplianceRiskConstant.FIELD_NUMBER;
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
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the tie-break sort by number, then id
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Order.asc(ComplianceRiskConstant.FIELD_NUMBER), Sort.Order.asc(CommonConstant.ID));
    }
}
