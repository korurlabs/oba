package com.korur.oba.apps.skills.agentwork.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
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

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.controller.AgentReviewControllerLogConstant;
import com.korur.oba.apps.skills.agentwork.constant.controller.AgentReviewControllerResponseConstant;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentReviewPostRequest;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.apps.skills.agentwork.service.AgentReviewService;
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
 * REST controller the reviewer agent's hosted session calls to post its review of a pull request. The session
 * holds no GitHub token: the backend posts the review in the name of the reviewer account, a GitHub user whose
 * approvals count toward the merge rule, through {@link AgentReviewService}.
 *
 * Like {@link AgentRunController}, its caller is the session, not a person: every call carries the machine token
 * an admin registered for the agent, and the base path sits under /skills/delivery, which only a machine token may
 * call. The token names the organization and the agent, so the request carries no X-Organization-ID. Only the one
 * agent configured as the reviewer may post, and only in the repositories on the review list.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/skills/delivery/agent-reviews")
@Tag(name = "Agent Reviews", description = "The reviewer agent's pull request reviews, authenticated by the "
        + "agent's machine token and posted by the backend as the reviewer account")
public class AgentReviewController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentReviewController.class);

    private final AgentReviewService agentReviewService;
    private final LoggingService loggingService;

    /**
     * Posts the reviewer agent's review of a pull request on the head it read. The pull request's state, head
     * and author are read from GitHub; a review of any kind goes only on a pull request of an active member of
     * the agent's organization. The post is never repeated, so a 502 may mean GitHub stored the review all the
     * same.
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Post agent review",
            description = "Posts an APPROVE or REQUEST_CHANGES review on the pull request's head as the "
                    + "reviewer account, after checking the reviewer agent, the review list, the pull request, "
                    + "its author, and that the head is the one the review names")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Malformed body, or an event that is not APPROVE or "
                    + "REQUEST_CHANGES, COMMENT included (GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "SKL_SEC_003: token missing, unknown, revoked or "
                    + "expired, or machine retired"),
            @ApiResponse(responseCode = "403", description = "GEN_SEC_002, ORG_SEC_001 or ORG_SEC_005: the user no longer "
                    + "acts in the organization; ORG_SEC_003: the user is a GUEST; APP_SEC_001: the user has no "
                    + "Skills access; the caller is not the reviewer agent (SKL_AGW_045); a pull request whose "
                    + "author is no active member of the organization (SKL_AGW_048)"),
            @ApiResponse(responseCode = "404", description = "The organization has no GitHub connection "
                    + "(SKL_AGW_040), or GitHub has no such pull request (SKL_AGW_042)"),
            @ApiResponse(responseCode = "409", description = "The pull request is closed or merged (SKL_AGW_047), "
                    + "its head is not the commit the review names or moved while the approval was judged "
                    + "(SKL_AGW_049), or an approval while the ticket of an agent's pull request has an open run "
                    + "(SKL_AGW_016)"),
            @ApiResponse(responseCode = "422", description = "A field out of its limits (GEN_VAL_001), or a "
                    + "repository the reviewer agent may not review (SKL_AGW_046), or a head that is not known to "
                    + "be inside the folder the reviewer agent is limited to (SKL_AGW_051)"),
            @ApiResponse(responseCode = "500", description = "Internal server error, or the reviewer account's "
                    + "token is not configured (GHB_INT_001)"),
            @ApiResponse(responseCode = "502", description = "GitHub refused the reviewer account's token "
                    + "(GHB_UPS_002), refused the review, or gave no definite answer so the review may exist "
                    + "(GHB_UPS_001)"),
            @ApiResponse(responseCode = "503", description = "GitHub rate limit reached (GHB_UPS_003); nothing is "
                    + "posted")
    })
    public ResponseEntity<CustomResponse<AgentReviewResponse>> postReview(
            @Parameter(hidden = true) @GetUser User user,
            @RequestBody @Valid AgentReviewPostRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, AgentReviewControllerLogConstant.POST_REVIEW_REQUEST);

        AgentReviewResponse response = agentReviewService.post(user, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                AgentReviewControllerLogConstant.POST_REVIEW_COMPLETED);

        return ResponseUtil.created(AgentReviewControllerResponseConstant.RESPONSE_REVIEW_POSTED, response);
    }
}
