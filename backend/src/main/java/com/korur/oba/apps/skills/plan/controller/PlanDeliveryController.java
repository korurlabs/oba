package com.korur.oba.apps.skills.plan.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.plan.constant.controller.PlanControllerLogConstant;
import com.korur.oba.apps.skills.plan.constant.controller.PlanControllerResponseConstant;
import com.korur.oba.apps.skills.plan.dto.request.PlanFeedbackAckRequest;
import com.korur.oba.apps.skills.plan.dto.request.PlanFeedbackDeliveryQueryRequest;
import com.korur.oba.apps.skills.plan.dto.request.PlanSessionApprovalRequest;
import com.korur.oba.apps.skills.plan.dto.request.PlanSessionPlansQueryRequest;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackAckResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackDeliveryResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.skills.plan.mapper.PlanMapper;
import com.korur.oba.apps.skills.plan.service.PlanQueryService;
import com.korur.oba.apps.skills.plan.service.PlanService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Plan delivery to the CLI, on the machine token chain: the bearer machine token names the
 * organization and the user, so the request carries no JWT and no X-Organization-ID, and only
 * plans of that user are served, acknowledged or approved. The CLI injects review feedback into
 * the user's sessions as hook context and acknowledges it, which is what the plan page shows as
 * delivered. A session that wrote a plan shows the plan's page and waits for its verdict, and an
 * approval the user gives in that session's terminal is recorded as the plan's approval.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/skills/delivery")
@Tag(name = "Plan delivery", description = "Plans and their review feedback for the CLI, authenticated by a machine token")
public class PlanDeliveryController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PlanDeliveryController.class);

    private final PlanQueryService planQueryService;
    private final PlanService planService;
    private final PlanMapper planMapper;
    private final LoggingService loggingService;

    @GetMapping("/plan-feedback")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get the pending feedback of the token's user",
            description = "Bearer machine token. Either sessionId (repeated, 1 to 20): the feedback no session has received "
                    + "on plans whose latest version came from these sessions of the token's user; or remoteUrl and "
                    + "branch: the same for plans of the checkout's repository whose latest session of that user has "
                    + "ended on that branch. Oldest first, at most 50. An unknown or unreadable remote, unknown sessions "
                    + "and plans of another organization or user give an empty list")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Pending feedback, possibly empty"),
            @ApiResponse(responseCode = "400", description = "SKL_PLN_004: neither form or both given"),
            @ApiResponse(responseCode = "401", description = "SKL_SEC_003: token missing, unknown, revoked or expired, "
                    + "or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no "
                    + "longer acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no Skills "
                    + "access"),
            @ApiResponse(responseCode = "422", description = "GEN_VAL_001: more than 20 session ids, a session id not in "
                    + "the session id pattern, remoteUrl over 500 or branch over 255 characters"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<PlanFeedbackDeliveryResponse>>> getPending(
            @Parameter(hidden = true) @AuthenticationPrincipal MachinePrincipal principal,
            @Valid @ModelAttribute @ParameterObject PlanFeedbackDeliveryQueryRequest request) {
        // Record which machine asks for the review feedback its sessions have not received yet.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, PlanControllerLogConstant.PENDING_REQUEST, principal.machineId());
        // Read the feedback still waiting for delivery, only on plans of the token's user.
        List<PlanFeedbackDeliveryResponse> response = planQueryService.getPendingFeedback(principal, request);
        // Record how much feedback the machine got.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, PlanControllerLogConstant.PENDING_COMPLETED,
                response.size(), principal.machineId());
        // Answer the machine with the feedback, oldest first, so its session can show it to the user.
        return ResponseUtil.ok(PlanControllerResponseConstant.RESPONSE_PENDING_RETRIEVED, response);
    }

    @PostMapping("/plan-feedback/acks")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Acknowledge delivered feedback",
            description = "Bearer machine token. Marks the feedback delivered to the named session and lowers each plan's "
                    + "open feedback count by the rows marked. Rows already delivered, and ids outside the token's "
                    + "organization and user, are skipped, so a resend changes nothing")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Recorded; acknowledged counts the rows marked now"),
            @ApiResponse(responseCode = "400", description = "The body malformed"),
            @ApiResponse(responseCode = "401", description = "SKL_SEC_003: token refused"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no "
                    + "longer acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no Skills "
                    + "access"),
            @ApiResponse(responseCode = "422", description = "GEN_VAL_001: sessionId missing or not a session id, no "
                    + "feedback id, more than 50, or a null one"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<PlanFeedbackAckResponse>> acknowledge(
            @Parameter(hidden = true) @AuthenticationPrincipal MachinePrincipal principal,
            @Valid @RequestBody PlanFeedbackAckRequest request) {
        // Record which machine reports how much feedback as received by which session.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, PlanControllerLogConstant.ACKS_REQUEST,
                principal.machineId(), request.feedbackIds().size(), request.sessionId());
        // Mark the feedback delivered to the session, so it is not sent again and the plans count it as handled.
        int acknowledged = planService.acknowledge(principal, request.sessionId(), request.feedbackIds());
        // Record how much feedback was marked now; feedback marked before is not counted again.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, PlanControllerLogConstant.ACKS_COMPLETED,
                acknowledged, request.sessionId(), principal.machineId());
        // Answer the machine with the session and how much feedback was marked now.
        return ResponseUtil.ok(PlanControllerResponseConstant.RESPONSE_FEEDBACK_ACKNOWLEDGED,
                planMapper.toAckResponse(request.sessionId(), acknowledged));
    }

    @GetMapping("/plans")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get the plans a session of the token's user waits on",
            description = "Bearer machine token. The SPEC and SESSION plans whose latest version the session wrote and "
                    + "that are still OPEN, and the plan of the session changed last whatever its state, so the session "
                    + "sees the verdict once it is given. The plan changed last first. A session Skills has not received "
                    + "yet and a session of another user give an empty list")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The session's plans, possibly empty"),
            @ApiResponse(responseCode = "401", description = "SKL_SEC_003: token missing, unknown, revoked or expired, "
                    + "or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no "
                    + "longer acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no Skills "
                    + "access"),
            @ApiResponse(responseCode = "422", description = "GEN_VAL_001: sessionId missing or not in the session id "
                    + "pattern, or sortDirection not asc or desc"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<PlanVerdictResponse>>> getSessionPlans(
            @Parameter(hidden = true) @AuthenticationPrincipal MachinePrincipal principal,
            @Valid @ModelAttribute @ParameterObject PlanSessionPlansQueryRequest request) {
        // Record which machine asks for the plans of which session.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, PlanControllerLogConstant.SESSION_PLANS_REQUEST,
                principal.machineId(), request.getSessionId());
        // Read the plans the session waits on, only among the plans of the token's user.
        List<PlanVerdictResponse> response = planQueryService.getSessionPlans(principal, request);
        // Record how many plans the session got.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, PlanControllerLogConstant.SESSION_PLANS_COMPLETED,
                response.size(), request.getSessionId(), principal.machineId());
        // Answer the session's terminal with the plans, their pages and their verdicts.
        return ResponseUtil.ok(PlanControllerResponseConstant.RESPONSE_SESSION_PLANS_RETRIEVED, response);
    }

    @PostMapping("/plans/{planId}/approval")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Approve a plan from the terminal of the session that wrote it",
            description = "Bearer machine token. Records an APPROVE by the plan's own user on the latest version, given "
                    + "in the session that wrote that version, and sets the plan APPROVED. The approval counts as "
                    + "delivered to that session. A plan already APPROVED is returned as it is, so a resend records "
                    + "nothing")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The plan with its page and its review state, APPROVED"),
            @ApiResponse(responseCode = "400", description = "The body malformed"),
            @ApiResponse(responseCode = "401", description = "SKL_SEC_003: token refused"),
            @ApiResponse(responseCode = "403", description = "AGT_SEC_002: the token belongs to an agent; "
                    + "GEN_SEC_003: the plan is not the token user's, is an AGENT plan, or its "
                    + "latest version came from another session; GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no "
                    + "longer acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no Skills "
                    + "access"),
            @ApiResponse(responseCode = "404", description = "SKL_NF_001: no such plan, version or session in the "
                    + "token's organization"),
            @ApiResponse(responseCode = "409", description = "SKL_PLN_001: the version is not the latest; SKL_PLN_007: "
                    + "the plan was sent back for changes or closed"),
            @ApiResponse(responseCode = "422", description = "GEN_VAL_001: sessionId missing or not a session id, "
                    + "versionNumber missing or below 1"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<PlanVerdictResponse>> approveFromSession(
            @Parameter(hidden = true) @AuthenticationPrincipal MachinePrincipal principal,
            @PathVariable UUID planId,
            @Valid @RequestBody PlanSessionApprovalRequest request) {
        // Record which machine approves which version of which plan, and from which session.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, PlanControllerLogConstant.SESSION_APPROVAL_REQUEST,
                principal.machineId(), planId, request.versionNumber(), request.sessionId());
        // Record the approval the user gave in the terminal of the session that wrote the plan.
        PlanVerdictResponse response = planService.approveFromSession(principal, planId, request);
        // Record where the plan stands after the approval.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, PlanControllerLogConstant.SESSION_APPROVAL_COMPLETED,
                planId, response.reviewState(), principal.machineId());
        // Answer the terminal with the plan's page and its verdict.
        return ResponseUtil.ok(PlanControllerResponseConstant.RESPONSE_SESSION_APPROVAL_RECORDED, response);
    }
}
