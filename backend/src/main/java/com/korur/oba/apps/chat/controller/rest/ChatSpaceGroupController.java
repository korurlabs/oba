package com.korur.oba.apps.chat.controller.rest;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.controller.ChatControllerLogConstant;
import com.korur.oba.apps.chat.constant.controller.ChatControllerResponseConstant;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupRequest;
import com.korur.oba.apps.chat.dto.response.ChatSpaceResponse;
import com.korur.oba.apps.chat.service.ChatSpaceGroupService;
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
 * REST controller for the groups (sections) of a chat space. The
 * organization is the request's required X-Organization-ID header. Every
 * write answers the group's space.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Chat Space Groups", description = "Organization chat space group APIs")
public class ChatSpaceGroupController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatSpaceGroupController.class);
    private static final String CHAT_GROUPS_PATH = "/chat/groups";

    private final ChatSpaceGroupService chatSpaceGroupService;
    private final LoggingService loggingService;

    /**
     * Creates a group at the end of a space.
     */
    @PostMapping("/chat/spaces/{spaceId}/groups")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create chat space group", description = "OWNER or ADMIN only; at most 50 groups per space")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Group created"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or invalid body"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Space not found (KAZ_NOT_034)"),
            @ApiResponse(responseCode = "422", description = "Group limit reached (KAZ_VAL_124)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatSpaceResponse>> createGroup(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID spaceId,
            @Valid @RequestBody ChatSpaceGroupRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_GROUP_CREATE_REQUEST, spaceId);

        ChatSpaceResponse response = chatSpaceGroupService.createGroup(user, organizationId, spaceId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_GROUP_CREATE_COMPLETED, spaceId);

        return ResponseUtil.created(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_GROUP_CREATED, response);
    }

    /**
     * Renames a group.
     */
    @PutMapping(CHAT_GROUPS_PATH + "/{spaceGroupId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Rename chat space group", description = "OWNER or ADMIN only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or invalid body"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Group not found (KAZ_NOT_036)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatSpaceResponse>> updateGroup(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID spaceGroupId,
            @Valid @RequestBody ChatSpaceGroupRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_GROUP_UPDATE_REQUEST, spaceGroupId);

        ChatSpaceResponse response = chatSpaceGroupService.updateGroup(user, organizationId, spaceGroupId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_GROUP_UPDATE_COMPLETED, spaceGroupId);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_GROUP_UPDATED, response);
    }

    /**
     * Deletes a group; its channels go to the top of the space.
     */
    @DeleteMapping(CHAT_GROUPS_PATH + "/{spaceGroupId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete chat space group",
            description = "OWNER or ADMIN only; its channels stay in the space without a group, after the ones there")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Group not found (KAZ_NOT_036)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<Void>> deleteGroup(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID spaceGroupId) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_GROUP_DELETE_REQUEST, spaceGroupId);

        chatSpaceGroupService.deleteGroup(organizationId, spaceGroupId);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_GROUP_DELETE_COMPLETED, spaceGroupId);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_GROUP_DELETED);
    }
}
