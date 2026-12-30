package com.korur.oba.apps.skills.plan.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.plan.constant.controller.PlanControllerLogConstant;
import com.korur.oba.apps.skills.plan.constant.controller.PlanControllerResponseConstant;
import com.korur.oba.apps.skills.plan.dto.request.AgentPlanReviewDecisionRequest;
import com.korur.oba.apps.skills.plan.dto.response.AgentPlanReviewDecisionResponse;
import com.korur.oba.apps.skills.plan.dto.response.AgentPlanReviewResponse;
import com.korur.oba.apps.skills.plan.service.PlanQueryService;
import com.korur.oba.apps.skills.plan.service.PlanService;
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
 * REST controller the reviewer agent's hosted session calls to read a new version of an agent's plan and give its
 * verdict, in the place of an admin. The verdict is stored by {@link PlanService#decideAsReviewerAgent} as the
 * feedback an admin gives, so it sets the plan's review state and queues the agent's next run the same way.
 *
 * Like {@link com.korur.oba.apps.skills.agentwork.controller.AgentReviewController}, its caller is the session, not a
 * person: every call carries the machine token an admin registered for the agent, and the base path sits under
 * /skills/delivery, which only a machine token may call. The token names the organization and the agent, so the
 * request carries no X-Organization-ID. Only the one agent configured as the reviewer may call it, and only for an
 * agent's plan of its own organization.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/skills/delivery/agent-plan-reviews")
@Tag(name = "Agent Plan Reviews", description = "The reviewer agent's verdicts on agents' plans, authenticated by "
        + "the agent's machine token")
public class AgentPlanReviewController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentPlanReviewController.class);

    private final PlanQueryService planQueryService;
    private final PlanService planService;
    private final LoggingService loggingService;

    /**
     * Returns one version of an agent's plan with the ticket it was written for and the repository it changes, and
     * whether the version still takes a verdict.
     */
    @GetMapping("/{planId}/versions/{versionId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Read agent plan version",
            description = "Bearer machine token of the reviewer agent. Returns the version's plan text, the plan's "
                    + "ticket and repository, the plan's review state, and whether the version is the latest, the "
                    + "only version a verdict is given on")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The version with its plan's ticket, repository and "
                    + "review state"),
            @ApiResponse(responseCode = "400", description = "GEN_API_001: the plan id or version id is not a UUID"),
            @ApiResponse(responseCode = "401", description = "SKL_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no "
                    + "longer acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has "
                    + "no Skills access; SKL_AGW_045: the caller is not the reviewer agent"),
            @ApiResponse(responseCode = "404", description = "SKL_NF_001: no such plan in the token's organization, "
                    + "the plan is not an agent's plan, or the plan has no such version"),
            @ApiResponse(responseCode = "422", description = "SKL_AGW_046: the plan's repository is not on the "
                    + "reviewer agent's review list; SKL_AGW_051: the version's file scope is not known to be "
                    + "inside the folder the reviewer agent is limited to"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentPlanReviewResponse>> getAgentPlanReview(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID planId,
            @PathVariable UUID versionId) {
        // Record which agent asks for which version of which plan.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, PlanControllerLogConstant.AGENT_PLAN_REVIEW_READ_REQUEST,
                user.getId(), planId, versionId);
        // Read the version for the reviewer agent's verdict.
        AgentPlanReviewResponse response = planQueryService.getAgentPlanReview(user, planId, versionId);
        // Record whether the version still takes a verdict.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlanControllerLogConstant.AGENT_PLAN_REVIEW_READ_COMPLETED, planId, versionId, user.getId(),
                response.latest(), response.reviewState());
        // Answer the reviewer agent with the version.
        return ResponseUtil.ok(PlanControllerResponseConstant.RESPONSE_AGENT_PLAN_REVIEW_RETRIEVED, response);
    }

    /**
     * Records the reviewer agent's verdict on the latest version of an agent's plan that is still OPEN. An APPROVE
     * queues the agent's build run and a REQUEST_CHANGES its next plan run, once the verdict commits.
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Give agent plan verdict",
            description = "Bearer machine token of the reviewer agent. Records an APPROVE or REQUEST_CHANGES on the "
                    + "plan's latest version as the feedback an admin gives, sets the plan APPROVED or "
                    + "CHANGES_REQUESTED, and queues the agent's next run. A REQUEST_CHANGES needs a comment that "
                    + "is not blank; an APPROVE may come with an empty comment")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "The verdict as stored"),
            @ApiResponse(responseCode = "400", description = "GEN_API_001: malformed body, an id that is not a "
                    + "UUID, or a decision that is not APPROVE or REQUEST_CHANGES, COMMENT included"),
            @ApiResponse(responseCode = "401", description = "SKL_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no "
                    + "longer acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has "
                    + "no Skills access; SKL_AGW_045: the caller is not the reviewer agent; GEN_SEC_003: the reviewer "
                    + "agent wrote the plan"),
            @ApiResponse(responseCode = "404", description = "SKL_NF_001: no such plan in the token's organization, "
                    + "the plan is not an agent's plan, or the plan has no such version"),
            @ApiResponse(responseCode = "409", description = "SKL_PLN_001: the version is not the plan's latest; "
                    + "SKL_PLN_005: the plan is already decided"),
            @ApiResponse(responseCode = "422", description = "GEN_VAL_001: planId, versionId or decision missing, "
                    + "or a comment longer than 4000 characters; SKL_PLN_002: a REQUEST_CHANGES without a comment; "
                    + "SKL_AGW_046: the plan's repository is not on the reviewer agent's review list; SKL_AGW_051: the "
                    + "version's file scope is not known to be inside the folder the reviewer agent is limited to"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentPlanReviewDecisionResponse>> decideAgentPlan(
            @Parameter(hidden = true) @GetUser User user,
            @Valid @RequestBody AgentPlanReviewDecisionRequest request) {
        // Record which agent gives which verdict on which version of which plan.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlanControllerLogConstant.AGENT_PLAN_REVIEW_DECISION_REQUEST, user.getId(), request.decision(),
                request.planId(), request.versionId());
        // Record the verdict in the place of an admin's decision.
        AgentPlanReviewDecisionResponse response = planService.decideAsReviewerAgent(user, request);
        // Record the stored verdict.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PlanControllerLogConstant.AGENT_PLAN_REVIEW_DECISION_COMPLETED, response.decision(), user.getId(),
                response.planId(), response.feedbackId());
        // Answer the reviewer agent with the stored verdict.
        return ResponseUtil.created(PlanControllerResponseConstant.RESPONSE_AGENT_PLAN_REVIEW_RECORDED, response);
    }
}
