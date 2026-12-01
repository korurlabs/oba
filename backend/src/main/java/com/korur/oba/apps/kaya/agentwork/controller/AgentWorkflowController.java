package com.korur.oba.apps.kaya.agentwork.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
import com.korur.oba.apps.kaya.agentwork.constant.controller.AgentWorkflowControllerLogConstant;
import com.korur.oba.apps.kaya.agentwork.constant.controller.AgentWorkflowControllerResponseConstant;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentWorkflowPublishRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkflowVersionResponse;
import com.korur.oba.apps.kaya.agentwork.service.AgentWorkflowVersionQueryService;
import com.korur.oba.apps.kaya.agentwork.service.AgentWorkflowVersionService;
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
 * REST controller for the published versions of the loop workflows an agent run follows. A run never
 * reads its workflow from the checkout, which its own branch may have changed; it is served the
 * organization's active version, which only a person publishes here.
 *
 * Every call needs the X-Organization-ID header and the MEMBER role, or a higher one, in that
 * organization. Agent credentials are refused on both endpoints, and a publish also needs the ADMIN
 * or OWNER role, which the service checks after the agent refusal, so an agent is always told that it
 * is refused as an agent.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/agent-workflows")
@Tag(name = "Agent Workflows", description = "Published versions of the workflows agent runs follow")
public class AgentWorkflowController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentWorkflowController.class);

    private final AgentWorkflowVersionService agentWorkflowVersionService;
    private final AgentWorkflowVersionQueryService agentWorkflowVersionQueryService;
    private final LoggingService loggingService;

    /**
     * Publishes a new version of a workflow, which becomes the active one.
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Publish agent workflow version",
            description = "Stores the text as the next version of the named workflow with its SHA-256 and source "
                    + "commit, and makes it the active version: every run started from now on is served it. "
                    + "Earlier versions stay stored, and a run keeps the version it was served")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header or "
                    + "malformed body"),
            @ApiResponse(responseCode = "403", description = "GUEST role, membership or organization disabled, an "
                    + "agent caller (AGT_SEC_002), or a caller below ADMIN (GEN_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Organization not found or caller is not a member"),
            @ApiResponse(responseCode = "422", description = "A name other than agent-run-plan, agent-run-build or "
                    + "agent-run-fix, blank or over-long content, or a sourceCommit that is not 40 lower-case "
                    + "hexadecimal characters (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentWorkflowVersionResponse>> publish(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid AgentWorkflowPublishRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AgentWorkflowControllerLogConstant.AGENT_WORKFLOW_PUBLISH_REQUEST);

        AgentWorkflowVersionResponse response = agentWorkflowVersionService.publish(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AgentWorkflowControllerLogConstant.AGENT_WORKFLOW_PUBLISH_COMPLETED);

        return ResponseUtil.created(AgentWorkflowControllerResponseConstant.RESPONSE_AGENT_WORKFLOW_PUBLISHED, response);
    }

    /**
     * Lists the active version of each workflow of the organization.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List active agent workflow versions",
            description = "Returns the active version of each published workflow, ordered by name, with its number, "
                    + "SHA-256, source commit, publisher and time, without the text. A workflow that was never "
                    + "published is not listed, and a run of its kind fails with WORKFLOW_NOT_PUBLISHED")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "GUEST role, membership or organization disabled, or "
                    + "an agent caller (AGT_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Organization not found or caller is not a member"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<AgentWorkflowVersionResponse>>> listActive(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AgentWorkflowControllerLogConstant.AGENT_WORKFLOW_LIST_REQUEST);

        List<AgentWorkflowVersionResponse> response = agentWorkflowVersionQueryService.listActive(user, organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AgentWorkflowControllerLogConstant.AGENT_WORKFLOW_LIST_COMPLETED);

        return ResponseUtil.ok(AgentWorkflowControllerResponseConstant.RESPONSE_AGENT_WORKFLOWS_RETRIEVED, response);
    }
}
