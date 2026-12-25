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
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupCreateRequest;
import com.korur.oba.apps.chat.dto.request.ChatSpaceGroupUpdateRequest;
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
 * organization is the request's required X-Organization-ID header. A
 * create and a rename answer the group's space; a delete answers no data.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-23
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Chat | Space Group Management", description = "Organization chat space group APIs")
public class ChatSpaceGroupController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatSpaceGroupController.class);
    private static final String CHAT_SPACES_PATH = "/chat/spaces";
    private static final String CHAT_GROUPS_PATH = "/chat/groups";

    private final ChatSpaceGroupService chatSpaceGroupService;
    private final LoggingService loggingService;

    /**
     * Creates a group after the last group of a space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param user           the caller, an OWNER or ADMIN
     * @param organizationId the request's organization
     * @param spaceId        ID of the space
     * @param request        the name
     * @return the space
     */
    @PostMapping(CHAT_SPACES_PATH + "/{spaceId}/groups")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Create chat space group",
            description = "OWNER or ADMIN only; the group goes after the last one; at most 50 groups per space")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Group created"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Space not found (KAZ_NOT_034)"),
            @ApiResponse(responseCode = "422", description = "Blank or too long name (GEN_VAL_001), or the space has "
                    + "50 groups already (KAZ_VAL_124)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatSpaceResponse>> createGroup(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID spaceId,
            @Valid @RequestBody ChatSpaceGroupCreateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_GROUP_CREATE_REQUEST, spaceId);

        ChatSpaceResponse response = chatSpaceGroupService.createGroup(user, organizationId, spaceId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_GROUP_CREATE_COMPLETED, spaceId);

        return ResponseUtil.created(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_GROUP_CREATED, response);
    }

    /**
     * Renames a group, based on the version the client read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-25
     * @param user           the caller, an OWNER or ADMIN
     * @param organizationId the request's organization
     * @param spaceGroupId   ID of the group
     * @param request        the new name and the version read
     * @return the group's space, the group with its new version
     */
    @PutMapping(CHAT_GROUPS_PATH + "/{spaceGroupId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Rename chat space group", description = "OWNER or ADMIN only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header or malformed body"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
            @ApiResponse(responseCode = "403", description = "MEMBER or GUEST role, membership or organization disabled (ORG_SEC_003)"),
            @ApiResponse(responseCode = "404", description = "Group not found (KAZ_NOT_036)"),
            @ApiResponse(responseCode = "409", description = "The group was renamed since the version read "
                    + "(KAZ_STA_051)"),
            @ApiResponse(responseCode = "422", description = "Blank or too long name, or no version (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<ChatSpaceResponse>> updateGroup(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID spaceGroupId,
            @Valid @RequestBody ChatSpaceGroupUpdateRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_GROUP_UPDATE_REQUEST, spaceGroupId);

        ChatSpaceResponse response = chatSpaceGroupService.updateGroup(user, organizationId, spaceGroupId, request);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                ChatControllerLogConstant.CHAT_SPACE_GROUP_UPDATE_COMPLETED, spaceGroupId);

        return ResponseUtil.ok(ChatControllerResponseConstant.RESPONSE_CHAT_SPACE_GROUP_UPDATED, response);
    }

    /**
     * Deletes a group; its channels stay in the space without a group, after
     * the space's channels that are in no group.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-23
     * @updated 2026-12-24
     * @param organizationId the request's organization
     * @param spaceGroupId   ID of the group
     * @return an empty success response
     */
    @DeleteMapping(CHAT_GROUPS_PATH + "/{spaceGroupId}")
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Delete chat space group",
            description = "OWNER or ADMIN only; its channels stay in the space without a group, after the "
                    + "channels that are in no group")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "No valid JWT"),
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
