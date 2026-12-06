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
 * Query parameters for listing the evidence of an organization. Not paged: an
 * organization holds tens of evidence items.
 *
 * sortBy takes key (sorted by number), title, type, collectedAt, validUntil or
 * updatedAt; any other value, or none, sorts by collection date descending, then
 * number descending, so the newest come first.
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceEvidenceQueryRequest extends QuerySortRequest {

    /**
     * Fields a client may sort by; key sorts by number.
     */
    private static final Set<String> SORTABLE_FIELDS = Set.of(ComplianceEvidenceConstant.FIELD_TITLE,
            ComplianceEvidenceConstant.FIELD_TYPE, ComplianceEvidenceConstant.FIELD_COLLECTED_AT,
            ComplianceEvidenceConstant.FIELD_VALID_UNTIL, ComplianceEvidenceConstant.FIELD_UPDATED_AT);

    /**
     * Matches the key or the title, partial and case ignored. Null or blank means no
     * search.
     */
    @Schema(description = "Matches the key or the title, partial and case ignored", nullable = true,
            example = "audit logs")
    @Size(max = ComplianceEvidenceConstant.SEARCH_MAX_LENGTH, message = ComplianceEvidenceConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    /**
     * Filter by key, exact and case ignored, so the list holds at most one item.
     */
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "KEVD-07")
    @Size(max = ComplianceEvidenceConstant.KEY_MAX_LENGTH, message = ComplianceEvidenceConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    @Schema(description = "Filter by type", nullable = true, example = "TICKET")
    private ComplianceEvidenceType type;

    @Schema(description = "Keep the evidence linked to this control", nullable = true)
    private UUID controlId;

    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceEvidence.class;
    }

    /**
     * Collection date descending, then number descending, so the newest come first.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Order.desc(ComplianceEvidenceConstant.FIELD_COLLECTED_AT),
                Sort.Order.desc(ComplianceEvidenceConstant.FIELD_NUMBER));
    }

    /**
     * Only the offered fields sort; key sorts by number.
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        if (ComplianceEvidenceConstant.SORT_BY_KEY.equals(requestedSortBy)) {
            return ComplianceEvidenceConstant.FIELD_NUMBER;
        }
        if (SORTABLE_FIELDS.contains(requestedSortBy)) {
            return requestedSortBy;
        }
        return null;
    }

    /**
     * Number descending before the id, so rows with equal values keep the newest first.
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Order.desc(ComplianceEvidenceConstant.FIELD_NUMBER),
                Sort.Order.asc(CommonConstant.ID));
    }
}
