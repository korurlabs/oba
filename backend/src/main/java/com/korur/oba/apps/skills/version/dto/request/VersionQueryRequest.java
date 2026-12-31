package com.korur.oba.apps.skills.version.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.version.constant.VersionConstant;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.apps.skills.version.enums.VersionStatus;

/**
 * Paging and filters of the version list, read by
 * {@link com.korur.oba.apps.skills.version.specification.VersionSpecification}.
 */
@Schema(description = "Paging and filters of the versions of the organization; newest number first, sortBy and "
        + "sortDirection are ignored")
@Getter
@Setter
@NoArgsConstructor
public class VersionQueryRequest extends QueryRequest {

    @Schema(description = "Only versions of this pack", nullable = true, example = "2c3d4e5f-6a7b-4c8d-9e0f-1a2b3c4d5e6f")
    private UUID packId;

    @Schema(description = "Only versions in this status", nullable = true, example = "APPROVED")
    private VersionStatus status;

    @Override
    protected Class<?> getSortEntityClass() {
        return Version.class;
    }

    /**
     * Newest version number first.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.DESC, VersionConstant.ATTRIBUTE_NUMBER);
    }

    /**
     * The list keeps one fixed order, so every sortBy falls back to defaultSort().
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
