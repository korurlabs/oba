package com.korur.oba.apps.skills.duty.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.duty.constant.DutyConstant;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.QueryRequest;

/**
 * Purpose:
 * Carries the paging of the list of duties: the page and amount of {@link QueryRequest}.
 *
 * Bigger picture:
 * Duties are always listed newest first, so sortBy and sortDirection do not change the order. A sortDirection other
 * than asc or desc is still refused by the base class.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
@Schema(description = "Paging of the list of duties; sortBy and sortDirection do not change the order")
@Getter
@Setter
@NoArgsConstructor
public class DutyQueryRequest extends QueryRequest {

    @Override
    protected Class<?> getSortEntityClass() {
        return Duty.class;
    }

    /**
     * Purpose:
     * Sorts the duties newest first, then by id descending.
     *
     * Bigger picture:
     * The id breaks ties, so duties created at the same moment keep one order across pages.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @return the one order of the list
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.DESC, DutyConstant.FIELD_CREATED_AT)
                .and(Sort.by(Sort.Direction.DESC, CommonConstant.ID));
    }

    /**
     * Purpose:
     * Accepts no sortBy, so every value falls back to {@link #defaultSort()}.
     *
     * Bigger picture:
     * The list keeps one fixed order, whatever the caller asks for.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param requestedSortBy the sortBy as sent, which is ignored
     * @return always null, which selects the default order
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
