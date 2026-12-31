package com.korur.oba.apps.skills.dutyjournal.dto.request;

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
import com.korur.oba.apps.skills.dutyjournal.constant.DutyJournalConstant;
import com.korur.oba.apps.skills.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.QueryRequest;

/**
 * Purpose:
 * Carries the paging of the journal of a duty: the page and amount of {@link QueryRequest}, with a last page.
 *
 * Bigger picture:
 * A journal only grows, and the database reads past every entry before the requested page. The base class sets no
 * last page, so this request keeps its own page field with a maximum. Entries are always listed newest first, so
 * sortBy and sortDirection do not change the order. A sortDirection other than asc or desc is still refused by the
 * base class.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@Schema(description = "Paging of the journal of a duty; sortBy and sortDirection do not change the order")
@Getter
@Setter
@NoArgsConstructor
public class DutyJournalEntryQueryRequest extends QueryRequest {

    @Schema(description = "Page number (1-based), at most 10000", example = "1", nullable = true)
    @Min(value = 1, message = CommonConstant.PAGE_MIN_MESSAGE)
    @Max(value = DutyJournalConstant.PAGE_MAX, message = DutyJournalConstant.PAGE_MAX_MESSAGE)
    private int page = 1;

    // The base class builds the Pageable through this getter, so it must return the page that was checked here.
    @Override
    public int getPage() {
        return page;
    }

    @Override
    public void setPage(int page) {
        this.page = page;
    }

    @Override
    protected Class<?> getSortEntityClass() {
        return DutyJournalEntry.class;
    }

    /**
     * Purpose:
     * Sorts the entries newest first, then by id descending.
     *
     * Bigger picture:
     * The id breaks ties, so entries written at the same moment keep one order across pages.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @return the one order of the list
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.DESC, DutyJournalConstant.FIELD_CREATED_AT)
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
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param requestedSortBy the sortBy as sent, which is ignored
     * @return always null, which selects the default order
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
