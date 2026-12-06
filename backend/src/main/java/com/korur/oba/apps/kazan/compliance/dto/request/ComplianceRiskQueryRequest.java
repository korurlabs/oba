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
 * Query parameters for listing the risks of an organization. Not paged: a register
 * holds tens of risks.
 *
 * sortBy takes key (sorted by number), title, score, likelihood, impact, status,
 * treatment or updatedAt; any other value, or none, sorts by score descending, then
 * number ascending, so the worst come first.
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceRiskQueryRequest extends QuerySortRequest {

    /**
     * The fields a client may sort by under their own name. key is offered too and sorts by number.
     */
    private static final Set<String> SORTABLE_FIELDS = Set.of(ComplianceRiskConstant.FIELD_TITLE,
            ComplianceRiskConstant.FIELD_SCORE, ComplianceRiskConstant.FIELD_LIKELIHOOD,
            ComplianceRiskConstant.FIELD_IMPACT, ComplianceRiskConstant.FIELD_STATUS,
            ComplianceRiskConstant.FIELD_TREATMENT, ComplianceRiskConstant.FIELD_UPDATED_AT);

    /**
     * Matches the key or the title, partial and case ignored. Null or
     * blank means no search.
     */
    @Schema(description = "Matches the key or the title, partial and case ignored", nullable = true,
            example = "access")
    @Size(max = ComplianceRiskConstant.SEARCH_MAX_LENGTH, message = ComplianceRiskConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    /**
     * Filter by key, exact and case ignored, so the list holds at most one risk.
     */
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "KRSK-07")
    @Size(max = ComplianceRiskConstant.KEY_MAX_LENGTH, message = ComplianceRiskConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    @Schema(description = "Filter by status", nullable = true, example = "OPEN")
    private ComplianceRiskStatus status;

    @Schema(description = "Filter by treatment option", nullable = true, example = "REDUCTION")
    private ComplianceRiskTreatment treatment;

    @Schema(description = "Filter by approval", nullable = true, example = "DRAFT")
    private ComplianceRiskApproval approval;

    /**
     * Filter by owner role, exact and case ignored.
     */
    @Schema(description = "Filter by owner role, exact and case ignored", nullable = true, example = "CISO")
    @Size(max = ComplianceRiskConstant.OWNER_ROLE_MAX_LENGTH,
            message = ComplianceRiskConstant.OWNER_ROLE_FILTER_SIZE_MESSAGE)
    private String ownerRole;

    @Schema(description = "Keep the risks linked to this asset", nullable = true)
    private UUID assetId;

    @Schema(description = "Keep the risks linked to this requirement", nullable = true)
    private UUID requirementId;

    @Schema(description = "Keep the risks linked to this vulnerability", nullable = true)
    private UUID vulnerabilityId;

    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceRisk.class;
    }

    /**
     * Score descending, then number ascending, so the worst come first.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Order.desc(ComplianceRiskConstant.FIELD_SCORE),
                Sort.Order.asc(ComplianceRiskConstant.FIELD_NUMBER));
    }

    /**
     * Only the offered fields sort; key sorts by number, since the text of a key puts
     * KRSK-100 before KRSK-99 and a prefix change would mix the order.
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        if (ComplianceRiskConstant.SORT_BY_KEY.equals(requestedSortBy)) {
            return ComplianceRiskConstant.FIELD_NUMBER;
        }
        if (SORTABLE_FIELDS.contains(requestedSortBy)) {
            return requestedSortBy;
        }
        return null;
    }

    /**
     * Number ascending before the id, so rows with equal values keep the register order.
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Order.asc(ComplianceRiskConstant.FIELD_NUMBER), Sort.Order.asc(CommonConstant.ID));
    }
}
