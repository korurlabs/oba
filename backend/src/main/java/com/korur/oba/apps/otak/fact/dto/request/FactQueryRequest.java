package com.korur.oba.apps.otak.fact.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.otak.fact.constant.FactConstant;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.dojo.dto.QueryRequest;

/**
 * Purpose:
 * Carries which facts of an organization are asked for, by status and by end date, and which page of them: page starts
 * at 1 and amount is 1 to 50, 25 when absent. Filters are joined with AND, and an absent filter narrows nothing.
 *
 * Bigger picture:
 * Facts are always listed by key, so a reader finds a fact by its name and every page continues where the previous one
 * ended. A sortBy and a valid sortDirection are therefore ignored; an invalid sortDirection is still refused.
 *
 * Ending soon and ended are two filters, as an ended fact no longer holds and needs renewal more urgently. Both look
 * only at the approved version, the one that holds until its end date.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
@Schema(description = "Paging and filters of the facts list, filters joined with AND; sortBy and a valid sortDirection "
        + "are ignored")
@Getter
@Setter
@NoArgsConstructor
public class FactQueryRequest extends QueryRequest {

    @Schema(description = "Only facts with at least one version in this status; a match still holds all its versions; "
            + "null for every status", nullable = true, example = "PROPOSED")
    private FactStatus status;

    @Schema(description = "Only facts whose approved version ends from today up to and including this many days from "
            + "today. Today is the current day in UTC, and a fact still holds on its end date, so 0 finds the facts "
            + "that end today. Together with ended=true it matches nothing; null for no filter",
            nullable = true, example = "30")
    @Min(value = FactConstant.ENDS_WITHIN_DAYS_MIN, message = FactConstant.ENDS_WITHIN_DAYS_MIN_MESSAGE)
    @Max(value = FactConstant.ENDS_WITHIN_DAYS_MAX, message = FactConstant.ENDS_WITHIN_DAYS_MAX_MESSAGE)
    private Integer endsWithinDays;

    @Schema(description = "true: only facts whose approved version has an end date before today, the current day in "
            + "UTC; false or null: no filter, so ended facts stay in the list. true together with endsWithinDays "
            + "matches nothing", nullable = true, example = "true")
    private Boolean ended;

    @Override
    protected Class<?> getSortEntityClass() {
        return Fact.class;
    }

    // The inherited tie-break on id follows the key.
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.ASC, FactConstant.FIELD_KEY);
    }

    // The list keeps one fixed order, so every sortBy falls back to the default sort.
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
