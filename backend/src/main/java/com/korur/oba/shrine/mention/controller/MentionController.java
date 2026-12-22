package com.korur.oba.shrine.mention.controller;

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
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.constant.controller.MentionControllerLogConstant;
import com.korur.oba.shrine.mention.constant.controller.MentionControllerResponseConstant;
import com.korur.oba.shrine.mention.dto.request.MentionResolveRequest;
import com.korur.oba.shrine.mention.dto.request.MentionTargetQueryRequest;
import com.korur.oba.shrine.mention.dto.request.MentionedInQueryRequest;
import com.korur.oba.shrine.mention.dto.response.MentionSourceResponse;
import com.korur.oba.shrine.mention.dto.response.MentionTargetResponse;
import com.korur.oba.shrine.mention.service.MentionQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Shows a member where an object is mentioned, finds items to mention by text, and turns mentioned items into their
 * current label and link.
 *
 * Bigger picture:
 * Every member may ask, a GUEST too, because {@link MentionQueryService} limits each answer to what the caller may
 * read. The organization comes from the header that {@link RequiredUserAccess} checks. An object the caller may not
 * read answers like one that does not exist, so no answer confirms a hidden object.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/mentions")
@Tag(name = "Mention | Mention Management", description = "Where objects are mentioned, what can be "
        + "mentioned and what mentions point to")
public class MentionController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MentionController.class);

    private final MentionQueryService mentionQueryService;
    private final LoggingService loggingService;

    @GetMapping("/mentioned-in")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "List where an object is mentioned", description = "The objects that mention the given "
            + "object and that the caller can read, newest mention first. Not paged: only the newest "
            + MentionConstant.MENTIONED_IN_MAX_ROWS + " mentions in the organization are read, before the ones the "
            + "caller cannot read are left out")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing (GEN_API_007) or malformed (ORG_API_001) "
                    + "X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "Not signed in"),
            @ApiResponse(responseCode = "403", description = "Account unknown or not active (GEN_SEC_002), no active "
                    + "membership or organization disabled (ORG_SEC_001, ORG_SEC_005), or an API token of another "
                    + "organization (GEN_SEC_005)"),
            @ApiResponse(responseCode = "404", description = "No object with this type and id that the caller can "
                    + "read in the organization (MEN_NOT_001)"),
            @ApiResponse(responseCode = "422", description = "Missing or unknown type, or missing or malformed id "
                    + "(GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<MentionSourceResponse>>> listMentionedIn(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject MentionedInQueryRequest request) {
        // Record the start with the kind of object only; the log line already says who asks and where.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MentionControllerLogConstant.MENTIONED_IN_REQUEST,
                request.getType());
        // Find the objects that mention this one and that the caller may read.
        List<MentionSourceResponse> sources = mentionQueryService.listMentionedIn(organizationId, user, request);
        // Record how many mentioning objects the caller gets.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MentionControllerLogConstant.MENTIONED_IN_COMPLETED,
                request.getType(), sources.size());
        // Answer with the mentioning objects, newest mention first.
        return ResponseUtil.ok(MentionControllerResponseConstant.RESPONSE_MENTIONED_IN_RETRIEVED, sources);
    }

    @GetMapping("/targets")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Search items to mention", description = "The items whose text matches the search and that "
            + "the caller can read, grouped by type, at most the given amount per type ("
            + MentionConstant.TARGETS_DEFAULT_AMOUNT + " by default). A type whose app is closed to the caller is "
            + "left out. Not paged")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing (GEN_API_007) or malformed (ORG_API_001) "
                    + "X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "Not signed in"),
            @ApiResponse(responseCode = "403", description = "Account unknown or not active (GEN_SEC_002), no active "
                    + "membership or organization disabled (ORG_SEC_001, ORG_SEC_005), or an API token of another "
                    + "organization (GEN_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Search missing, blank, not "
                    + MentionConstant.TARGETS_SEARCH_MIN_LENGTH + " to " + MentionConstant.TARGETS_SEARCH_MAX_LENGTH
                    + " characters or with a control character, an amount outside 1 to "
                    + MentionConstant.TARGETS_MAX_AMOUNT + ", an unknown or empty type, or an invalid page or "
                    + "sortDirection (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<MentionTargetResponse>>> listMentionTargets(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject MentionTargetQueryRequest request) {
        // Record the start with the types and amount only, never the search text, because it may hold a name.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MentionControllerLogConstant.TARGETS_REQUEST,
                request.getTypes(), request.getAmount());
        // Find the items that match the text and that the caller may read.
        List<MentionTargetResponse> targets = mentionQueryService.listMentionTargets(organizationId, user, request);
        // Record how many items the caller gets.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MentionControllerLogConstant.TARGETS_COMPLETED,
                request.getTypes(), request.getAmount(), targets.size());
        // Answer with the matching items, grouped by type.
        return ResponseUtil.ok(MentionControllerResponseConstant.RESPONSE_MENTION_TARGETS_RETRIEVED, targets);
    }

    @PostMapping("/resolve")
    @RequiredUserAccess(OrganizationMemberRole.GUEST)
    @Operation(summary = "Resolve mentions", description = "The current label, app and in-app path of the given "
            + "items, " + MentionConstant.RESOLVE_ITEMS_MIN_SIZE + " to " + MentionConstant.RESOLVE_ITEMS_MAX_SIZE
            + " per request, each once and in the order asked. An item the caller cannot read is left out, like one "
            + "that does not exist. Saves nothing")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Malformed body, unknown type or malformed id "
                    + "(GEN_API_001), or missing (GEN_API_007) or malformed (ORG_API_001) X-Organization-ID header"),
            @ApiResponse(responseCode = "401", description = "Not signed in"),
            @ApiResponse(responseCode = "403", description = "Account unknown or not active (GEN_SEC_002), no active "
                    + "membership or organization disabled (ORG_SEC_001, ORG_SEC_005), or an API token of another "
                    + "organization (GEN_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Items missing, empty or more than "
                    + MentionConstant.RESOLVE_ITEMS_MAX_SIZE + ", an empty item, or an item without type or id "
                    + "(GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<MentionTargetResponse>>> resolveMentions(
            @Parameter(hidden = true) @GetUser User user,
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @RequestBody @Valid MentionResolveRequest request) {
        // Record the start with the number of items only; the log line already says who asks and where.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MentionControllerLogConstant.RESOLVE_REQUEST,
                request.items().size());
        // Look up the label and link of each item the caller may read.
        List<MentionTargetResponse> targets = mentionQueryService.resolveMentions(organizationId, user, request);
        // Record how many items were asked and how many the caller gets.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, MentionControllerLogConstant.RESOLVE_COMPLETED,
                request.items().size(), targets.size());
        // Answer with the readable items in the order asked.
        return ResponseUtil.ok(MentionControllerResponseConstant.RESPONSE_MENTIONS_RESOLVED, targets);
    }
}
