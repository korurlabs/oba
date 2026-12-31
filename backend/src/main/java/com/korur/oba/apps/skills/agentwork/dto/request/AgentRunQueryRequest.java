package com.korur.oba.apps.skills.agentwork.dto.request;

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
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.dojo.dto.QueryRequest;

/**
 * Filters of the agent runs list. Runs are always ordered newest first, so sortBy and sortDirection are
 * ignored.
 */
@Schema(description = "Paging and filters of the agent runs list; sortBy and sortDirection are ignored")
@Getter
@Setter
@NoArgsConstructor
public class AgentRunQueryRequest extends QueryRequest {

    @Schema(description = "Only runs of this agent", nullable = true, example = "1b2c3d4e-5f6a-4b7c-8d9e-0f1a2b3c4d5e")
    private UUID agentUserId;

    @Schema(description = "Only runs in this state", nullable = true, example = "RUNNING")
    private AgentRunState state;

    @Schema(description = "Only runs of this kind", nullable = true, example = "BUILD")
    private AgentRunKind kind;

    @Override
    protected Class<?> getSortEntityClass() {
        return AgentRun.class;
    }

    /**
     * Newest first, with the id as tie-breaker.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.DESC, AgentRunConstant.FIELD_CREATED_AT)
                .and(Sort.by(Sort.Direction.DESC, CommonConstant.ID));
    }

    /**
     * The list keeps one fixed order, so every sortBy falls back to defaultSort().
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
