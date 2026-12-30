package com.korur.oba.apps.skills.agentwork.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.controller.AgentRunControllerLogConstant;
import com.korur.oba.apps.skills.agentwork.constant.controller.AgentRunControllerResponseConstant;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunStartByUserRequest;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentWorkResponse;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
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
 * REST controller for the agent work of a ticket in the Skills web app: the read of everything agents did and
 * may do on the ticket, and a person's Start of a plan run.
 *
 * Why it exists: the ticket's runs in Skills need one read of the ticket's agent work, which
 * {@link AgentWorkQueryService#getAgentWork} assembles: its runs and plan versions, its pull request, whether
 * the caller may decide a plan, and the agents the caller may start. Start, through
 * {@link AgentRunService#startPlan}, queues a plan run for an assigned agent, as assigning the agent does. How it
 * differs from the other controllers: {@link TicketAgentRunController} has the same caller, a person with a
 * JWT and the X-Organization-ID header, and the same ticket path, but acts on a run that already exists
 * (Retry, Cancel); {@link AgentRunController} serves the agent's own session with its machine token, not a
 * person; {@link AgentRunListController} lists the runs of every ticket of the organization.
 *
 * In the agent loop described on {@link AgentRunController}, Start is the first step: it queues the plan run
 * the agent's session then starts and plans. A person approves that plan or sends it back as plan feedback
 * on the ticket's AGENT plan in {@link com.korur.oba.apps.skills.plan.controller.PlanController}, not here.
 *
 * Every call names the organization in the X-Organization-ID header and needs Skills access. The agent work is
 * read by an ADMIN or OWNER of the organization and by the owner of an agent assigned to the ticket or with
 * a run on it; a start is open to an ADMIN or OWNER and to the owner of the agent it puts to work, since
 * that owner answers for the agent and its session usage pays for the run. An agent token is refused with
 * 403 AGT_SEC_002 on every call, the read included, because Skills' web API serves people; a start also
 * refuses an agent whatever its role, because a start lets an agent work in the repository, so a session
 * steered by text it read must never start work through this endpoint.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/skills/runs/boards/{boardId}/tickets/{ticketId}")
@Tag(name = "Ticket Agent Work", description = "The agent work of a ticket, and a person's Start")
public class TicketAgentWorkController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketAgentWorkController.class);

    private final AgentRunService agentRunService;
    private final AgentWorkQueryService agentWorkQueryService;
    private final LoggingService loggingService;

    /**
     * Reads the ticket's agent work for the ticket's runs in Skills.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get agent work",
            description = "Returns the ticket's agent runs and plan versions, newest first, the open pull request "
                    + "of its agent runs or else the newest one, whether the caller may decide a plan, and "
                    + "the agents assigned to the ticket the caller may start (startableAgents). "
                    + "An ADMIN or OWNER reads it, and so does the owner of an agent assigned to the ticket or with a run "
                    + "on it")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "An agent caller (AGT_SEC_002), not a member of the "
                    + "organization, membership or organization disabled (ORG_SEC_001, ORG_SEC_002, ORG_SEC_005), "
                    + "no Skills access (APP_SEC_001), or neither an ADMIN or OWNER nor the owner of one of the "
                    + "ticket's agents (GEN_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "The ticket is not on that board of the organization "
                    + "(SKL_AGW_039)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentWorkResponse>> getAgentWork(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID boardId,
            @PathVariable UUID ticketId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.GET_AGENT_WORK_REQUEST);

        AgentWorkResponse response = agentWorkQueryService.getAgentWork(user, organizationId, boardId, ticketId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.GET_AGENT_WORK_COMPLETED);

        return ResponseUtil.ok(AgentRunControllerResponseConstant.RESPONSE_AGENT_WORK_RETRIEVED, response);
    }

    /**
     * Queues a PLAN run of an assigned agent for the ticket.
     */
    @PostMapping("/start")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Start agent plan run",
            description = "Queues a PLAN run of an assigned agent that can be started, on a TODO ticket without "
                    + "an approved plan or an open run, within the ticket's plan runs of the day")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header, or "
                    + "an unreadable body: malformed JSON or an agentUserId that is not a UUID (GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "An agent caller (AGT_SEC_002), no Skills access "
                    + "(APP_SEC_001), or neither an ADMIN or OWNER nor the owner of the agent (GEN_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "The ticket is not on that board of the organization "
                    + "(SKL_AGW_039)"),
            @ApiResponse(responseCode = "409", description = "The ticket is not in TODO (SKL_AGW_031), has an "
                    + "approved plan (SKL_AGW_032) or has an open run (SKL_AGW_016)"),
            @ApiResponse(responseCode = "422", description = "A missing agentUserId (GEN_VAL_001), or the user is "
                    + "not an assigned agent that can be started (SKL_AGW_011)"),
            @ApiResponse(responseCode = "429", description = "The ticket used its PLAN runs of the day "
                    + "(GEN_API_004); Retry-After gives the seconds until the oldest of them leaves the window"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentRunResponse>> startPlanRun(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID boardId,
            @PathVariable UUID ticketId,
            @Valid @RequestBody AgentRunStartByUserRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.START_PLAN_RUN_REQUEST);

        AgentRunResponse response = agentRunService.startPlan(user, organizationId, boardId, ticketId,
                request.agentUserId());

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.START_PLAN_RUN_COMPLETED);

        return ResponseUtil.created(AgentRunControllerResponseConstant.RESPONSE_PLAN_RUN_QUEUED, response);
    }
}
