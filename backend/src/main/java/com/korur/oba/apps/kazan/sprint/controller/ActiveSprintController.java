package com.korur.oba.apps.kazan.sprint.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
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
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.sprint.constant.controller.SprintControllerLogConstant;
import com.korur.oba.apps.kazan.sprint.constant.controller.SprintControllerResponseConstant;
import com.korur.oba.apps.kazan.sprint.dto.response.BoardActiveSprintResponse;
import com.korur.oba.apps.kazan.sprint.service.SprintQueryService;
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
 * REST controller for sprint reads across the reader's boards.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/sprints")
@Tag(name = "Sprints", description = "Sprint management APIs")
public class ActiveSprintController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ActiveSprintController.class);

    private final SprintQueryService sprintQueryService;
    private final LoggingService loggingService;

    /**
     * Lists the ACTIVE sprint of every board the reader is a member of, so a list of boards
     * shows each board's running sprint with one request instead of one per board.
     */
    @GetMapping("/active")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List the active sprint of each of the reader's boards",
            description = "One entry per board with an ACTIVE sprint, among the boards of the organization "
                    + "the caller is a member of. A board without one is not listed.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Not a member of the organization, or membership or "
                    + "organization disabled (ORG_SEC_001, ORG_SEC_002, ORG_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<BoardActiveSprintResponse>>> listActiveSprints(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        // Log the incoming list request.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                SprintControllerLogConstant.SPRINT_ACTIVE_LIST_REQUEST);

        // Query the running sprint of every member board.
        List<BoardActiveSprintResponse> response = sprintQueryService.listActiveSprints(user, organizationId);

        // Log the completed list operation.
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                SprintControllerLogConstant.SPRINT_ACTIVE_LIST_COMPLETED);

        // Return a 200 OK response with list payload.
        return ResponseUtil.ok(SprintControllerResponseConstant.RESPONSE_ACTIVE_SPRINT_LIST_RETRIEVED, response);
    }
}
