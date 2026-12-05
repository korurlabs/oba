package com.korur.oba.dojo.dto;

// 1. Framework-level
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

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
@Getter
@Setter
@NoArgsConstructor
public abstract class QueryRequest extends QuerySortRequest {

    @Schema(description = "Page number (1-based)", example = "1", nullable = true)
    @Min(value = 1, message = CommonConstant.PAGE_MIN_MESSAGE)
    private int page = 1;

    @Schema(description = "Number of items per page", example = "25", nullable = true)
    @Min(value = 1, message = CommonConstant.AMOUNT_MIN_MESSAGE)
    @Max(value = 50, message = CommonConstant.AMOUNT_MAX_MESSAGE)
    private int amount = 25;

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
