package com.korur.oba.apps.otak.fact.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.otak.fact.constant.FactConstant;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.dojo.dto.QueryRequest;

/**
 * Purpose:
 * Carries which page of an organization's facts is asked for: page starts at 1 and amount is 1 to 50, 25 when absent.
 *
 * Bigger picture:
 * Facts are always listed by key, so a reader finds a fact by its name and every page continues where the previous one
 * ended. A sortBy and a valid sortDirection are therefore ignored; an invalid sortDirection is still refused.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Schema(description = "Paging of the facts list; sortBy and a valid sortDirection are ignored")
public class FactQueryRequest extends QueryRequest {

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
