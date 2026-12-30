package com.korur.oba.apps.skills.plan.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanReferenceResponse;

@Builder
@Schema(description = "The options of the plans list filters: the values the organization's plans hold, "
        + "taken only from the plans the list shows the caller")
public record PlanFiltersResponse(
        @Schema(description = "Repositories that have plans, by name")
        List<PlanReferenceResponse> repositories,

        @Schema(description = "Packs that have plans, by name")
        List<PlanReferenceResponse> packs,

        @Schema(description = "Users of latest plan versions, by name")
        List<PlanReferenceResponse> users
) {
}
