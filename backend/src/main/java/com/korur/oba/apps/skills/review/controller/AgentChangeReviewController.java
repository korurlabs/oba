package com.korur.oba.apps.skills.review.controller;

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
import com.korur.oba.apps.skills.review.constant.controller.ReviewControllerLogConstant;
import com.korur.oba.apps.skills.review.constant.controller.ReviewControllerResponseConstant;
import com.korur.oba.apps.skills.review.dto.request.AgentChangeReviewDecisionRequest;
import com.korur.oba.apps.skills.review.dto.response.AgentChangeReviewDecisionResponse;
import com.korur.oba.apps.skills.review.dto.response.AgentChangeReviewResponse;
import com.korur.oba.apps.skills.review.service.ReviewQueryService;
import com.korur.oba.apps.skills.review.service.ReviewService;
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
 * REST controller the reviewer agent's hosted session calls to read a config change in review and approve or reject
 * it, in the place of an admin. The decision is stored by {@link ReviewService#decideAsReviewerAgent} through the same
 * steps as a person's review, so an approval releases the change the same way and the review names the agent.
 *
 * The agent decides only a change that runs nothing on a developer's machine and that a person with the ADMIN or
 * OWNER role proposed: an agent never approves code that runs on a developer's machine, and a MEMBER's change still
 * needs an admin. Like {@link com.korur.oba.apps.skills.plan.controller.AgentPlanReviewController}, its caller is the
 * session, not a person: every call carries the machine token an admin registered for the agent, and the base path
 * sits under /skills/delivery, which only a machine token may call. The token names the organization and the agent, so
 * the request carries no X-Organization-ID.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/skills/delivery/agent-change-reviews")
@Tag(name = "Agent Change Reviews", description = "The reviewer agent's decisions on config changes, authenticated by "
        + "the agent's machine token")
public class AgentChangeReviewController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentChangeReviewController.class);

    private final ReviewQueryService reviewQueryService;
    private final ReviewService reviewService;
    private final LoggingService loggingService;

    /**
     * Returns a config change in review with its pack, the rules an approval would refuse it for now and every file it
     * changes, for the reviewer agent's decision.
     */
    @GetMapping("/{versionId}")
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Read config change for agent review",
            description = "Bearer machine token of the reviewer agent. Returns the version with its proposer, the "
                    + "name of its pack, the rules an approval would refuse it for now, and every file it changes "
                    + "against its base with a unified diff. Served only for a change the agent may decide")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The change with its pack, violations and file diffs"),
            @ApiResponse(responseCode = "400", description = "GEN_API_001: the version id is not a UUID"),
            @ApiResponse(responseCode = "401", description = "SKL_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no "
                    + "longer acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has "
                    + "no Skills access; SKL_AGW_045: the caller is not the reviewer agent; SKL_CFG_004: the agent may "
                    + "not decide the change, errorValues.reason EXECUTABLE, AGENT_PROPOSER or PROPOSER_ROLE"),
            @ApiResponse(responseCode = "404", description = "SKL_NF_001: no such version in the token's "
                    + "organization"),
            @ApiResponse(responseCode = "409", description = "SKL_CFG_017: the version is not in review"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentChangeReviewResponse>> getAgentChangeReview(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID versionId) {
        // Record which agent asks for which change.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ReviewControllerLogConstant.AGENT_CHANGE_REVIEW_READ_REQUEST, user.getId(), versionId);
        // Read the change for the reviewer agent's decision.
        AgentChangeReviewResponse response = reviewQueryService.getAgentChangeReview(user, versionId);
        // Record how much the change breaks and touches.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ReviewControllerLogConstant.AGENT_CHANGE_REVIEW_READ_COMPLETED, versionId, user.getId(),
                response.violations().size(), response.files().size());
        // Answer the reviewer agent with the change.
        return ResponseUtil.ok(ReviewControllerResponseConstant.RESPONSE_AGENT_CHANGE_REVIEW_RETRIEVED, response);
    }

    /**
     * Records the reviewer agent's APPROVE or REJECT on a config change in review. An APPROVE releases the change to
     * every repository that composes its pack; a REJECT sends it back to its proposer as a draft.
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Give agent config change decision",
            description = "Bearer machine token of the reviewer agent. Records an APPROVE or REJECT on a version in "
                    + "review as the review an admin leaves. An APPROVE sets the version APPROVED and releases it; a "
                    + "REJECT sets it back to DRAFT and needs a comment that is not blank; an APPROVE may come with an "
                    + "empty comment. COMMENT is refused. submittedAt is the version's submittedAt as the read "
                    + "returned it, so the decision lands only on the content the agent read")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "The decision as stored, with the version's status "
                    + "after it"),
            @ApiResponse(responseCode = "400", description = "GEN_API_001: malformed body, an id that is not a "
                    + "UUID, or a decision that is not APPROVE, REJECT or COMMENT"),
            @ApiResponse(responseCode = "401", description = "SKL_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no "
                    + "longer acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has "
                    + "no Skills access; SKL_AGW_045: the caller is not the reviewer agent; SKL_CFG_004: the agent may "
                    + "not decide the change, errorValues.reason EXECUTABLE, AGENT_PROPOSER or PROPOSER_ROLE"),
            @ApiResponse(responseCode = "404", description = "SKL_NF_001: no such version in the token's "
                    + "organization"),
            @ApiResponse(responseCode = "409", description = "SKL_CFG_017: the version is not in review, or was "
                    + "submitted again after the submittedAt the agent read; SKL_CFG_002: the pack moved on since the "
                    + "submit; SKL_CFG_003: a composition gives a path from two owners"),
            @ApiResponse(responseCode = "422", description = "GEN_VAL_001: versionId, submittedAt or decision missing, a "
                    + "comment longer than 2000 characters, a COMMENT decision, or a REJECT without a comment; "
                    + "SKL_CFG_001: the approval breaks a rule"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<AgentChangeReviewDecisionResponse>> decideAgentChange(
            @Parameter(hidden = true) @GetUser User user,
            @Valid @RequestBody AgentChangeReviewDecisionRequest request) {
        // Record which agent gives which decision on which change.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ReviewControllerLogConstant.AGENT_CHANGE_REVIEW_DECISION_REQUEST, user.getId(), request.decision(),
                request.versionId());
        // Record the decision in the place of an admin's review.
        AgentChangeReviewDecisionResponse response = reviewService.decideAsReviewerAgent(user, request);
        // Record the stored decision and where it left the version.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ReviewControllerLogConstant.AGENT_CHANGE_REVIEW_DECISION_COMPLETED, response.decision(), user.getId(),
                response.versionId(), response.status(), response.reviewId());
        // Answer the reviewer agent with the stored decision.
        return ResponseUtil.created(ReviewControllerResponseConstant.RESPONSE_AGENT_CHANGE_REVIEW_RECORDED, response);
    }
}
