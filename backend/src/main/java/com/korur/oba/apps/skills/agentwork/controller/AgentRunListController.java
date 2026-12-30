package com.korur.oba.apps.skills.agentwork.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.controller.AgentRunControllerLogConstant;
import com.korur.oba.apps.skills.agentwork.constant.controller.AgentRunControllerResponseConstant;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunQueryRequest;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.skills.agentwork.service.AgentWorkQueryService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * REST controller for the agent runs of an organization across its tickets, the list a person watches to see
 * which runs work, wait for an answer or ended.
 *
 * Every call names the organization in the X-Organization-ID header and needs Skills access. An ADMIN or OWNER
 * reads every run; anyone else reads the runs of the agents they own now, since that owner answers for the
 * agent's work, and a member who owns no agent is refused. An agent token is refused with 403 AGT_SEC_002,
 * because Skills' web API serves people.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/skills/runs")
@Tag(name = "Agent Runs", description = "The agent runs of the organization")
public class AgentRunListController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunListController.class);

    private final AgentWorkQueryService agentWorkQueryService;
    private final LoggingService loggingService;

    /**
     * Lists the agent runs of the organization.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List the agent runs of the organization",
            description = "Paged, 25 by default and 50 at most; newest run first, sortBy and sortDirection are "
                    + "ignored. agentUserId, state and kind narrow the list. An ADMIN or OWNER lists every run; "
                    + "anyone else lists the runs of the agents they own now, and a filter on another agent gives "
                    + "an empty page. waiting is true while a RUNNING run's Skills session finished its turn and "
                    + "has not ended")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header "
                    + "(GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "An agent caller (AGT_SEC_002), not a member of the "
                    + "organization, membership or organization disabled (ORG_SEC_001, ORG_SEC_002, ORG_SEC_005), "
                    + "no Skills access (APP_SEC_001), or neither an ADMIN or OWNER nor the owner of an agent of the "
                    + "organization (GEN_SEC_003)"),
            @ApiResponse(responseCode = "422", description = "A paging value out of range, or a filter that "
                    + "cannot be read as its type, such as an unknown state (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<AgentRunListResponse>>> getRuns(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject AgentRunQueryRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.LIST_RUNS_REQUEST);

        Page<AgentRunListResponse> response = agentWorkQueryService.listRuns(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.LIST_RUNS_COMPLETED);

        return ResponseUtil.ok(AgentRunControllerResponseConstant.RESPONSE_RUNS_RETRIEVED, response);
    }
}
