package com.korur.oba.apps.kazan.pullrequest.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequest.enums.PullRequestShareStatus;
import com.korur.oba.apps.kazan.pullrequest.constant.PullRequestShareConstant;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.dojo.dto.QueryRequest;

/**
 * Query parameters for the share list of an organization's pull requests
 * channel. The list is always sorted by share time, newest first, so sortBy
 * and sortDirection are ignored.
 */
@Getter
@Setter
@NoArgsConstructor
public class PullRequestShareQueryRequest extends QueryRequest {

    /**
     * Keep shares with one of these statuses. Null or empty means every status.
     */
    @Schema(description = "Keep shares with one of these statuses", nullable = true, example = "IN_REVIEW")
    private List<PullRequestShareStatus> statuses;

    /**
     * Keep shares by one of these authors. Null or empty means every author.
     */
    @Schema(description = "Keep shares by one of these authors", nullable = true,
            example = "9a1b2c3d-4e5f-6071-8293-a4b5c6d7e8f9")
    private List<UUID> authorIds;

    /**
     * True keeps the shares waiting for the caller's review: the caller is a
     * reviewer who has not approved, and the pull request is not merged. Null
     * or false applies no filter.
     */
    @Schema(description = "True keeps shares where the caller is a reviewer who has not approved and the status "
            + "is not MERGED", nullable = true, example = "true")
    private Boolean awaitingMyReview;

    @Override
    protected Class<?> getSortEntityClass() {
        return PullRequestShare.class;
    }

    /**
     * Newest first: the list reads as the channel's timeline, and an edit does not move a share.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.DESC, PullRequestShareConstant.FIELD_CREATED_AT);
    }

    /**
     * The list keeps one fixed order, so every sortBy falls back to defaultSort().
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
