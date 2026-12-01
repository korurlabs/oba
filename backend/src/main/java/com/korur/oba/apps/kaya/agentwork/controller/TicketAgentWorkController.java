package com.korur.oba.apps.kaya.agentwork.controller;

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
import com.korur.oba.apps.kaya.agentwork.constant.controller.AgentRunControllerLogConstant;
import com.korur.oba.apps.kaya.agentwork.constant.controller.AgentRunControllerResponseConstant;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentPlanDecisionRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentReviewSendRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunStartByUserRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewSendResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkResponse;
import com.korur.oba.apps.kaya.agentwork.service.AgentPlanService;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.apps.kaya.agentwork.service.AgentWorkQueryService;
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
 * REST controller for the agent work of a ticket: the read of the ticket's agent work, a person's decision
 * on the plan an agent proposed, a person's Start of a plan run and a person's send of review to the agent.
 *
 * Every call names the organization in the X-Organization-ID header and needs Kaya access. Every member of
 * the board with that access reads the agent work. An agent token is refused with 403 AGT_SEC_002 on every
 * call, the read included, because Kaya's web API serves people; a write also refuses an agent whatever its
 * role, because a decision, a start or a send lets an agent work in the repository, so a session steered by
 * text it read must never approve or start work.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kaya/runs/boards/{boardId}/tickets/{ticketId}")
@Tag(name = "Ticket Agent Work", description = "The agent work of a ticket, and a person's plan decisions, Start "
        + "and review sends")
public class TicketAgentWorkController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketAgentWorkController.class);

    private final AgentPlanService agentPlanService;
    private final AgentRunService agentRunService;
    private final AgentPullRequestService agentPullRequestService;
    private final AgentWorkQueryService agentWorkQueryService;
    private final LoggingService loggingService;

    /**
     * Reads the ticket's agent work for its agent panel.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Get agent work",
            description = "Returns the ticket's agent runs and plan versions, newest first, the open pull request "
                    + "of its agent runs or else the newest one, the counting review comments on an open pull "
                    + "request a person may still send to the agent, and whether the caller may decide a plan. "
                    + "Any member of the board reads it. When the organization has no GitHub connection or GitHub "
                    + "cannot be read, the comments are empty and reviewCommentsUnavailable is true")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "An agent caller (AGT_SEC_002), not a member of the "
                    + "organization, membership or organization disabled (ORG_SEC_001, ORG_SEC_002, ORG_SEC_005), "
                    + "or no Kaya access (APP_SEC_001)"),
            @ApiResponse(responseCode = "404", description = "Board not found (KAZ_NOT_001), ticket not found "
                    + "(KAZ_NOT_004), or the caller is not a member of the board (KAZ_NOT_002)"),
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
     * Approves or rejects the newest proposed version of the ticket's plan.
     */
    @PostMapping("/plans/{planId}/decision")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Decide agent plan",
            description = "Approves or rejects the newest PROPOSED version of the ticket's plan. Only a human ADMIN "
                    + "or OWNER of the organization who is a MEMBER of the board decides. Approval queues a BUILD "
                    + "run, which waits while another ticket builds on the same files; rejection needs a comment "
                    + "and queues a new PLAN run that reads it, unless the ticket has three rejected versions or "
                    + "used its plan runs of the day. A refused decision leaves the version unchanged")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header, or "
                    + "an unreadable body: malformed JSON or a value that cannot be read as its field's type, such "
                    + "as an unknown decision (GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "An agent caller (AGT_SEC_002), no Kaya access "
                    + "(APP_SEC_001), a caller who is not an ADMIN or OWNER of the organization (GEN_SEC_003), or "
                    + "not a MEMBER of the board"),
            @ApiResponse(responseCode = "404", description = "Board or ticket not found (KAZ_NOT_004), or the "
                    + "ticket has no such plan version (KAY_AGW_015)"),
            @ApiResponse(responseCode = "409", description = "The version is not the newest PROPOSED one "
                    + "(KAY_AGW_030)"),
            @ApiResponse(responseCode = "422", description = "A missing or non-positive versionNumber, a missing "
                    + "decision or a comment over 10,000 characters (GEN_VAL_001), or a rejection without a comment "
                    + "(KAY_AGW_007)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentPlanVersionResponse>> decidePlan(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID boardId,
            @PathVariable UUID ticketId,
            @PathVariable UUID planId,
            @Valid @RequestBody AgentPlanDecisionRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.DECIDE_PLAN_REQUEST);

        AgentPlanVersionResponse response = agentPlanService.decide(user, organizationId, boardId, ticketId, planId,
                request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.DECIDE_PLAN_COMPLETED);

        return ResponseUtil.ok(AgentRunControllerResponseConstant.RESPONSE_PLAN_DECIDED, response);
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
            @ApiResponse(responseCode = "403", description = "An agent caller (AGT_SEC_002), no Kaya access "
                    + "(APP_SEC_001), or the caller is not a MEMBER of the board"),
            @ApiResponse(responseCode = "404", description = "Board or ticket not found (KAZ_NOT_004)"),
            @ApiResponse(responseCode = "409", description = "The ticket is not in TODO (KAY_AGW_031), has an "
                    + "approved plan (KAY_AGW_032) or has an open run (KAY_AGW_016)"),
            @ApiResponse(responseCode = "422", description = "A missing agentUserId (GEN_VAL_001), or the user is "
                    + "not an assigned agent that can be started (KAY_AGW_011)"),
            @ApiResponse(responseCode = "429", description = "The ticket used its PLAN runs of the day "
                    + "(GEN_API_004)"),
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

    /**
     * Sends the selected counting review comments of the ticket's open pull request to its agent.
     */
    @PostMapping("/send-review")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Send review to agent",
            description = "Sends the selected counting review comments of the ticket's open pull request to the "
                    + "agent as they read now: queues a FIX run, or waits for the ticket's open run to end and "
                    + "queues it then. Each comment is named by its kind and ID together, as the GET of the ticket's agent work lists "
                    + "it. A run held on agent configuration paths is released by the send when heldHeadSha names "
                    + "the head it is held on")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "202", description = "A run is open; the FIX run follows when it ends"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header, or "
                    + "an unreadable body: malformed JSON or a value that cannot be read as its field's type, such "
                    + "as an unknown comment kind (GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "An agent caller (AGT_SEC_002), no Kaya access "
                    + "(APP_SEC_001), or the caller is not a MEMBER of the board"),
            @ApiResponse(responseCode = "404", description = "Board or ticket not found (KAZ_NOT_004), no open "
                    + "pull request of an agent run (KAY_AGW_014) or no GitHub connection (KAZ_NOT_016)"),
            @ApiResponse(responseCode = "409", description = "The ticket is done (KAY_AGW_035), the pull request "
                    + "used its FIX runs (KAY_AGW_033), the agent cannot be fired (KAY_AGW_028), the run is "
                    + "held on another head than heldHeadSha names (KAY_AGW_036) or another send queued a FIX "
                    + "run while the comments were read (KAY_AGW_037)"),
            @ApiResponse(responseCode = "422", description = "No comments or more than 100, a null comment, a "
                    + "comment without its kind or ID, or a heldHeadSha that is not 40 hexadecimal characters "
                    + "(GEN_VAL_001), or a kind and ID name no counting comment still to send (KAY_AGW_008)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentReviewSendResponse>> sendReview(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID boardId,
            @PathVariable UUID ticketId,
            @Valid @RequestBody AgentReviewSendRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.SEND_REVIEW_REQUEST);

        AgentReviewSendResponse response = agentPullRequestService.sendReview(user, organizationId, boardId,
                ticketId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentRunControllerLogConstant.SEND_REVIEW_COMPLETED);

        return response.fixPending()
                ? ResponseUtil.accepted(AgentRunControllerResponseConstant.RESPONSE_REVIEW_PENDING, response)
                : ResponseUtil.created(AgentRunControllerResponseConstant.RESPONSE_REVIEW_SENT, response);
    }
}
