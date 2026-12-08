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
import com.korur.oba.apps.kazan.compliance.constant.ComplianceEvidenceConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * Purpose:
 * Holds the query parameters for listing the evidence of an organization.
 *
 * Bigger picture:
 * Not paged: an organization holds tens of evidence items. Sorting goes through
 * {@link QuerySortRequest}: sortBy takes key (sorted by number), title, type,
 * collectedAt, validUntil or updatedAt; any other value, or none, sorts by collection
 * date descending, then number descending, so the newest come first.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceEvidenceQueryRequest extends QuerySortRequest {

    // The only fields a client may sort by under their own name; key is offered too and sorts by number.
    private static final Set<String> SORTABLE_FIELDS = Set.of(ComplianceEvidenceConstant.FIELD_TITLE,
            ComplianceEvidenceConstant.FIELD_TYPE, ComplianceEvidenceConstant.FIELD_COLLECTED_AT,
            ComplianceEvidenceConstant.FIELD_VALID_UNTIL, ComplianceEvidenceConstant.FIELD_UPDATED_AT);

    // Partial match on key or title, case ignored; null or blank means no search.
    @Schema(description = "Matches the key or the title, partial and case ignored", nullable = true,
            example = "audit logs")
    @Size(max = ComplianceEvidenceConstant.SEARCH_MAX_LENGTH, message = ComplianceEvidenceConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    // Exact key filter, case ignored, so the list holds at most one item.
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "KEVD-07")
    @Size(max = ComplianceEvidenceConstant.KEY_MAX_LENGTH, message = ComplianceEvidenceConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    // Keeps one kind of source (file, ticket, pull request, backup run); null means every type.
    @Schema(description = "Filter by type", nullable = true, example = "TICKET")
    private ComplianceEvidenceType type;

    // Shows the evidence behind one control, as the control detail does; null means all evidence.
    @Schema(description = "Keep the evidence linked to this control", nullable = true,
            example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
    private UUID controlId;

    /**
     * Purpose:
     * Names the entity whose fields the sort refers to.
     *
     * Bigger picture:
     * Lets {@link QuerySortRequest} check sort properties against {@link ComplianceEvidence}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the evidence entity class
     */
    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceEvidence.class;
    }

    /**
     * Purpose:
     * Sorts evidence by collection date descending, then number descending, when the
     * client asks for no sort.
     *
     * Bigger picture:
     * An auditor looks at the newest proof first, so the newest items lead the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the sort by collection date, then number, both descending
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Order.desc(ComplianceEvidenceConstant.FIELD_COLLECTED_AT),
                Sort.Order.desc(ComplianceEvidenceConstant.FIELD_NUMBER));
    }

    /**
     * Purpose:
     * Maps a requested sortBy to an entity property, offering only the fields of
     * {@link #SORTABLE_FIELDS} plus key.
     *
     * Bigger picture:
     * key sorts by number, since the text of a key puts KEVD-100 before KEVD-99. Any
     * other value returns null, which makes {@link QuerySortRequest} fall back to the
     * default sort.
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
        // A key sorts by number, so KEVD-100 comes after KEVD-99 and a prefix change does not mix the order.
        if (ComplianceEvidenceConstant.SORT_BY_KEY.equals(requestedSortBy)) {
            return ComplianceEvidenceConstant.FIELD_NUMBER;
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
     * Number descending before the id keeps the newest first among equal rows, so the
     * list does not reshuffle between two reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the tie-break sort by number descending, then id
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Order.desc(ComplianceEvidenceConstant.FIELD_NUMBER),
                Sort.Order.asc(CommonConstant.ID));
    }
}
