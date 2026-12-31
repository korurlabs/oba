package com.korur.oba.apps.skills.plan.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.plan.constant.PlanConstant;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.session.constant.SessionConstant;
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * The session whose plans the CLI shows, so the session can wait for the verdict on the plan it wrote. The list is
 * not paged and keeps one fixed order, the plan changed last first, because the session shows the verdict of the
 * first plan; a sortBy is not offered and falls back to that order.
 */
@Schema(description = "The session whose plans are asked for; sortBy and sortDirection are ignored")
@Getter
@Setter
@NoArgsConstructor
public class PlanSessionPlansQueryRequest extends QuerySortRequest {

    @Schema(description = "Claude Code session id of a session of the token's user",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "6f1c2d3e-4a5b-4c6d-8e7f-9a0b1c2d3e4f")
    @NotBlank(message = PlanConstant.ACK_SESSION_ID_REQUIRED_MESSAGE)
    @Pattern(regexp = SessionConstant.SESSION_ID_PATTERN, message = PlanConstant.SESSION_ID_FILTER_MESSAGE)
    private String sessionId;

    /** The plans are read from the {@link Plan} rows, so a sort can only name a field of {@link Plan}. */
    @Override
    protected Class<?> getSortEntityClass() {
        return Plan.class;
    }

    /**
     * The plan changed last first, then the id descending, so plans changed at the same moment keep one order and the
     * plan whose verdict the session shows is always the same one. The id is already in this sort, so the base class
     * appends no ascending id after it.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.DESC, PlanConstant.FIELD_LAST_CHANGED_AT)
                .and(Sort.by(Sort.Direction.DESC, PlanConstant.FIELD_ID));
    }

    /** Refuses every requested sort field, so the list keeps its one fixed order from {@link #defaultSort()}. */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
