package com.korur.oba.apps.chat.controller.rest;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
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
import com.korur.oba.apps.chat.constant.controller.ChatControllerLogConstant;
import com.korur.oba.apps.chat.constant.controller.ChatControllerResponseConstant;
import com.korur.oba.apps.chat.dto.request.ChatSpaceCreateRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.service.ChatSpaceQueryService;
import com.korur.oba.apps.chat.service.ChatSpaceService;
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
 * REST controller for chat spaces, the sets of channels only their readers
 * see. The organization is the request's required X-Organization-ID header.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Chat | Space Management", description = "Organization chat space APIs")
public class ChatSpaceController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatSpaceController.class);
    private static final String CHAT_SPACES_PATH = "/chat/spaces";

    private final ChatSpaceQueryService chatSpaceQueryService;
    private final ChatSpaceService chatSpaceService;
    private final LoggingService loggingService;

    /**
     * Lists the spaces the caller sees in the organization's order: every
     * space for an owner or admin, the spaces the caller reads otherwise.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the caller; any ACTIVE member of the organization
     * @param organizationId the request's organization
     * @return the spaces, organization group names only for an owner or admin
     */
    @GetMapping(CHAT_SPACES_PATH)
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List chat spaces",
            description = "The spaces the caller reads by name or through an organization group; OWNER and ADMIN "
                    + "get every space, with member false where they do not read it. Organization group names "
                    + "are filled for OWNER and ADMIN only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "Membership or organization disabled"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<ChatSpaceResponse>>> listSpaces(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACES_LIST_REQUEST);

        List<ChatSpaceResponse> response = chatSpaceQueryService.listSpaces(user, organizationId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACES_LIST_COMPLETED);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACES_RETRIEVED, response);
    }

    /**
     * Creates a space at the end of the organization's order, with the
     * creator and the requested users named on it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param user           the caller, an OWNER or ADMIN
     * @param organizationId the request's organization
     * @param request        the name and the users to name besides the creator
     * @return the new space
     */
    @PostMapping(CHAT_SPACES_PATH)
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create chat space",
            description = "OWNER or ADMIN only; the creator and memberIds are named on it; at most 50 spaces")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Space created"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "422", description = "Blank or too long name, missing memberIds, a null entry or more than 200 "
                    + "(GEN_VAL_001), space limit reached (KAZ_VAL_121), a named user who is no ACTIVE member "
                    + "(KAZ_VAL_122) or may not open Chat (APP_VAL_002)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatSpaceResponse>> createSpace(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @RequestBody ChatSpaceCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACE_CREATE_REQUEST);

        ChatSpaceResponse response = chatSpaceService.createSpace(user, organizationId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, ChatControllerLogConstant.CHAT_SPACE_CREATE_COMPLETED);

        return ResponseUtil.created(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_CREATED, response);
    }
}
