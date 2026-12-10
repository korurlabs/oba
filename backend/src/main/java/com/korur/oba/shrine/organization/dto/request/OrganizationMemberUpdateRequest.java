package com.korur.oba.shrine.organization.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import org.hibernate.validator.constraints.UniqueElements;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.organization.constant.OrganizationConstant;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Request to update a person's membership of an organization as a full update. The positions are the full set the
 * person holds, such as CISO: an empty list clears every position, and a value appears at most once. The role and
 * the GitHub login keep their own endpoints, because each carries its own access rules.
 */
@Schema(description = "Organization member update request")
public record OrganizationMemberUpdateRequest(
        // Every position the person holds; an empty list clears them, a repeated value is refused.
        @Schema(description = "Every position the person holds in this organization, each at most once; an empty "
                + "list clears them", requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"CISO\", \"DPO\"]")
        @NotNull(message = OrganizationConstant.POSITIONS_REQUIRED_MESSAGE)
        @Size(max = OrganizationConstant.POSITIONS_MAX_SIZE, message = OrganizationConstant.POSITIONS_SIZE_MESSAGE)
        @UniqueElements(message = OrganizationConstant.POSITIONS_DISTINCT_MESSAGE)
        List<@NotNull(message = OrganizationConstant.POSITION_REQUIRED_MESSAGE) OrganizationMemberPosition> positions
) {
}
