package com.korur.oba.apps.skills.release.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.release.constant.ReleaseConstant;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.dojo.dto.QueryRequest;

/**
 * Paging of a repository's releases. Releases are listed newest number first; the page and amount
 * of QueryRequest apply, its sort fields do not.
 */
@Getter
@Setter
@Schema(description = "Paging of a repository's releases")
public class ReleaseQueryRequest extends QueryRequest {

    @Override
    protected Class<?> getSortEntityClass() {
        return Release.class;
    }

    /**
     * Highest number first.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.DESC, ReleaseConstant.FIELD_NUMBER);
    }

    /**
     * The list keeps one fixed order, so every sortBy falls back to defaultSort().
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
