package com.korur.oba.apps.kazan.pullrequestapproval.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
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
import com.korur.oba.apps.kazan.pullrequestapproval.constant.controller.PullRequestApprovalControllerLogConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.constant.controller.PullRequestApprovalControllerResponseConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.request.PullRequestApprovalQueryRequest;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.request.PullRequestApprovalRequest;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.response.PullRequestApprovalResponse;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.response.PullRequestApprovalViewResponse;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestApprovalQueryService;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestApprovalService;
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
 * REST controller for the human approval of a pull request: the review view
 * a person reads before approving, and the approval itself, which posts the
 * "Kazan human approval" check run that the repository's ruleset requires
 * before a merge.
 *
 * Every call needs the X-Organization-ID header of the organization that
 * owns the GitHub integration and the MEMBER role, or a higher one, in it;
 * any other organization is answered as if GitHub were not connected. Agent
 * credentials are refused, and so is a person without a GitHub login on
 * that membership or who opened, pushed to, wrote a commit of, or owns the
 * agent of a run on the pull request, or owned it when that run was created.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/pull-request-approvals")
@Tag(name = "Pull Request Approvals", description = "Human approval of pull requests before they can be merged")
public class PullRequestApprovalController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PullRequestApprovalController.class);

    private final PullRequestApprovalService pullRequestApprovalService;
    private final PullRequestApprovalQueryService pullRequestApprovalQueryService;
    private final LoggingService loggingService;

    /**
     * Returns what an approver needs to see before approving a pull request.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Get pull request approval view",
            description = "Reads the pull request from GitHub with its head commit, author, pushers, commit authors "
                    + "and warnings (changes to agent configuration, a changed-file list GitHub cut short), the "
                    + "approval of the head if there is one, and whether the caller may approve it. When the caller "
                    + "may not, reason names why. A new push moves the head, so its approval is null again")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "GUEST role, membership or organization disabled, or "
                    + "an agent caller (AGT_SEC_002)"),
            @ApiResponse(responseCode = "404", description = "Organization not found or caller is not a member, "
                    + "GitHub is not connected for this organization (KAZ_NOT_016), or GitHub has no such pull "
                    + "request (KAZ_NOT_018)"),
            @ApiResponse(responseCode = "422", description = "Missing repository or number, or a repository that is "
                    + "not in the approval list (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error"),
            @ApiResponse(responseCode = "502", description = "GitHub unreachable (GHB_UPS_001) or refused the App's "
                    + "credentials (GHB_UPS_002)"),
            @ApiResponse(responseCode = "503", description = "GitHub rate limit reached (GHB_UPS_003)")
    })
    public ResponseEntity<CustomResponse<PullRequestApprovalViewResponse>> getApprovalView(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject PullRequestApprovalQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PullRequestApprovalControllerLogConstant.PULL_REQUEST_APPROVAL_VIEW_REQUEST);

        PullRequestApprovalViewResponse response = pullRequestApprovalQueryService.getApprovalView(user,
                organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PullRequestApprovalControllerLogConstant.PULL_REQUEST_APPROVAL_VIEW_COMPLETED);

        return ResponseUtil.ok(
                PullRequestApprovalControllerResponseConstant.RESPONSE_PULL_REQUEST_APPROVAL_VIEW_RETRIEVED, response);
    }

    /**
     * Approves a pull request at the head commit the approver saw.
     */
    @PostMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "Approve pull request",
            description = "Approves the pull request at headSha, stores the approval and posts the \"Kazan human "
                    + "approval\" check run with conclusion success on that commit. The check belongs to that commit "
                    + "only: a later push needs a new approval")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Resource created successfully"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header or "
                    + "malformed body"),
            @ApiResponse(responseCode = "403", description = "GUEST role, membership or organization disabled, an "
                    + "agent caller (AGT_SEC_002), or a refused approver (KAZ_SEC_012, with errorValues.reason "
                    + "NO_GITHUB_LOGIN, PULL_REQUEST_AUTHOR, PUSHER, COMMIT_AUTHOR or AGENT_OWNER)"),
            @ApiResponse(responseCode = "404", description = "Organization not found or caller is not a member, "
                    + "GitHub is not connected for this organization (KAZ_NOT_016), or GitHub has no such pull "
                    + "request (KAZ_NOT_018)"),
            @ApiResponse(responseCode = "409", description = "The head moved since the approver looked "
                    + "(GEN_STA_001, with headSha and currentHeadSha), another approval of the head stored at "
                    + "the same time is not complete, so try again (GEN_STA_001, with headSha only), or the head "
                    + "is approved already (GEN_STA_004)"),
            @ApiResponse(responseCode = "422", description = "Missing field or a headSha that is not 40 lower-case "
                    + "hexadecimal characters, a repository not in the approval list, a commit whose author has no "
                    + "GitHub login (commitSha), or more commits than GitHub lists (commitLimit) (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error, or the approvals App is not "
                    + "configured (GHB_INT_001)"),
            @ApiResponse(responseCode = "502", description = "GitHub unreachable (GHB_UPS_001) or refused an App's "
                    + "credentials (GHB_UPS_002); the approval is not stored"),
            @ApiResponse(responseCode = "503", description = "GitHub rate limit reached (GHB_UPS_003); the approval "
                    + "is not stored")
    })
    public ResponseEntity<CustomResponse<PullRequestApprovalResponse>> approve(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid PullRequestApprovalRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PullRequestApprovalControllerLogConstant.PULL_REQUEST_APPROVE_REQUEST);

        PullRequestApprovalResponse response = pullRequestApprovalService.approve(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                PullRequestApprovalControllerLogConstant.PULL_REQUEST_APPROVE_COMPLETED);

        return ResponseUtil.created(PullRequestApprovalControllerResponseConstant.RESPONSE_PULL_REQUEST_APPROVED,
                response);
    }
}
