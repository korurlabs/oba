package com.korur.oba.apps.kazan.board.dto.request;

// 1. Framework-level

// 2. Third-party
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.board.constant.BoardConstant;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.dojo.dto.QueryRequest;

/**
 * Query request for filtering and paginating boards.
 * <p>
 * Extends QueryRequest to inherit pagination fields (page, amount, sortBy,
 * sortDirection).
 * Adds board-specific filters for search and the exact slug.
 */
@Getter
@Setter
@NoArgsConstructor
public class BoardQueryRequest extends QueryRequest {

    /**
     * Search keyword to match against board name, description or prefix, partial and
     * case ignored; LIKE wildcards in it match literally.
     * Null or blank means no search filter.
     */
    @Schema(description = "Search keyword matched against name, description or prefix, partial and case ignored",
            nullable = true)
    private String search;

    /**
     * Filter by URL slug, exact and case ignored, so the list holds at most one board.
     * Null or blank means all slugs.
     */
    @Schema(description = "Filter by URL slug, exact and case ignored", nullable = true, example = "platform")
    @Size(max = BoardConstant.SLUG_FILTER_MAX_LENGTH, message = BoardConstant.SLUG_FILTER_SIZE_MESSAGE)
    private String slug;

    /**
     * Whether to include child boards.
     */
    @Schema(description = "Include child boards", nullable = true)
    private Boolean includeChildren;

    @Override
    protected Class<?> getSortEntityClass() {
        return Board.class;
    }
}
