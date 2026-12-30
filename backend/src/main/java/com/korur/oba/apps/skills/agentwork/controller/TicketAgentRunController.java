package com.korur.oba.apps.skills.agentwork.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.controller.AgentRunControllerLogConstant;
import com.korur.oba.apps.skills.agentwork.constant.controller.AgentRunControllerResponseConstant;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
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
 * REST controller for a person's control of the agent runs of a ticket in the Skills web app: Retry queues the
 * ticket's failed, timed-out or cancelled run again, and Cancel ends an open run.
 *
 * Why the name: the controllers of agent runs split by caller. {@link AgentRunController} serves the agent's
 * own session, authenticated by the agent's machine token under /skills/delivery, and acts on the run as the
 * agent. The "Ticket" controllers serve a person, authenticated by a JWT and the X-Organization-ID header,
 * on the path of one ticket, /skills/runs/boards/{boardId}/tickets/{ticketId}. This one acts on a run that
 * already exists, through {@link AgentRunService#retry} and {@link AgentRunService#cancelByUser};
 * {@link TicketAgentWorkController}, on the same path, reads the ticket's agent work as a whole and starts new
 * work; {@link AgentRunListController} lists the runs of every ticket.
 *
 * In the agent loop described on {@link AgentRunController}, this is where a person steps in when a run
 * failed, timed out or must stop.
 *
 * Every call names the organization in the X-Organization-ID header and needs Skills access and the MEMBER
 * role. It is open to an ADMIN or OWNER of the organization and to the owner of the agent whose run it
 * queues or ends, since that owner answers for the agent. An agent is refused with 403 AGT_SEC_002 whatever its role, because a run
 * spends its owner's session usage and works in the repository, so a session steered by text it read must
 * not start or stop one.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/skills/runs/boards/{boardId}/tickets/{ticketId}")
@Tag(name = "Ticket Agent Runs", description = "A person's Retry and Cancel of a ticket's agent runs")
public class TicketAgentRunController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketAgentRunController.class);

    private final AgentRunService agentRunService;
    private final LoggingService loggingService;

    /**
     * Queues the ticket's newest FAILED, TIMED_OUT or CANCELLED run again, with the same kind, agent and plan.
     */
    @PostMapping("/retry")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Retry agent run",
            description = "Queues the ticket's newest run again when it FAILED, TIMED_OUT or was CANCELLED: the "
                    + "same kind for the same agent and plan")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "An agent caller (AGT_SEC_002), no Skills access "
                    + "(APP_SEC_001), or neither an ADMIN or OWNER nor the owner of the agent the retry queues "
                    + "(GEN_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "The ticket is not on that board of the organization "
                    + "(SKL_AGW_039)"),
            @ApiResponse(responseCode = "409", description = "The ticket has an open run (SKL_AGW_016), or there "
                    + "is nothing to retry: no failed, timed-out or cancelled run, the ticket is DONE, or the run's "
                    + "plan is no longer approved (SKL_AGW_023)"),
            @ApiResponse(responseCode = "422", description = "The agent is no longer assigned or cannot be "
                    + "started (SKL_AGW_011)"),
            @ApiResponse(responseCode = "429", description = "The ticket used its PLAN runs of the day "
                    + "(GEN_API_004); Retry-After gives the seconds until the oldest of them leaves the window"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentRunResponse>> retryRun(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID boardId,
            @PathVariable UUID ticketId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.RETRY_RUN_REQUEST);

        AgentRunResponse response = agentRunService.retry(user, organizationId, boardId, ticketId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.RETRY_RUN_COMPLETED);

        return ResponseUtil.created(AgentRunControllerResponseConstant.RESPONSE_RUN_RETRIED, response);
    }

    /**
     * Cancels a QUEUED or RUNNING run of the ticket.
     */
    @PostMapping("/{runId}/cancel")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Cancel agent run",
            description = "Ends a QUEUED or RUNNING run of the ticket as CANCELLED. The ticket keeps its status")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "An agent caller (AGT_SEC_002), no Skills access "
                    + "(APP_SEC_001), or neither an ADMIN or OWNER nor the owner of the run's agent (GEN_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "The ticket is not on that board of the organization "
                    + "(SKL_AGW_039), or the ticket has no such run (SKL_AGW_012)"),
            @ApiResponse(responseCode = "409", description = "The run had ended (SKL_AGW_019)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentRunResponse>> cancelRun(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID boardId,
            @PathVariable UUID ticketId,
            @PathVariable UUID runId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.CANCEL_RUN_REQUEST);

        AgentRunResponse response = agentRunService.cancelByUser(user, organizationId, boardId, ticketId, runId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.CANCEL_RUN_COMPLETED);

        return ResponseUtil.ok(AgentRunControllerResponseConstant.RESPONSE_RUN_CANCELLED, response);
    }
}
