package com.korur.oba.dojo.dto;

// 1. Framework-level
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * Base query parameters of a paginated request: page and amount, on top of the sorting of
 * QuerySortRequest.
 *
 * Example usage:
 * public class UserQueryRequest extends QueryRequest { ... }
 */
@Schema(description = "Base query parameters for paginated requests")
public abstract class QueryRequest extends QuerySortRequest {

    @Schema(description = "Page number (1-based)", example = "1", nullable = true)
    @Min(value = 1, message = CommonConstant.PAGE_MIN_MESSAGE)
    private int page = 1;

    @Schema(description = "Number of items per page", example = "25", nullable = true)
    @Min(value = 1, message = CommonConstant.AMOUNT_MIN_MESSAGE)
    @Max(value = 50, message = CommonConstant.AMOUNT_MAX_MESSAGE)
    private int amount = 25;

    public int getPage() {
        return page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public int getAmount() {
        return amount;
    }

    public void setAmount(int amount) {
        this.amount = amount;
    }

    /**
     * Builds the Pageable of this request from page, amount and toSort(). It reads page and amount
     * through their getters, since a subclass with a larger page size overrides getAmount().
     *
     * @return the non-null Pageable
     */
    public Pageable toPageable() {
        return PageRequest.of(getPage() - 1, getAmount(), toSort());
    }
}
