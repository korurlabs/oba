package com.korur.oba.shrine.keysequence.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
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
import com.korur.oba.dojo.security.annotation.GetUser;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.constant.controller.KeySequenceControllerLogConstant;
import com.korur.oba.shrine.keysequence.constant.controller.KeySequenceControllerResponseConstant;
import com.korur.oba.shrine.keysequence.dto.request.KeySequencePrefixesUpdateRequest;
import com.korur.oba.shrine.keysequence.dto.response.KeySequencePrefixResponse;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Serves the key prefixes of an organization: the prefix that new keys of each kind (controls, assets, risks,
 * evidence, policies, vulnerabilities) use.
 *
 * Bigger picture:
 * The prefixes are organization data, so they live in shrine and need no app grant. Members read them, because the
 * clients show them beside the keys; only an OWNER or ADMIN changes them, because they name every key handed out
 * afterwards. Each handler states its role with {@link RequiredUserAccess}. Reads go to
 * {@link KeySequenceQueryService}, the change to {@link KeySequenceService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/organizations/{organizationId}/key-sequences")
@Tag(name = "Key Sequences", description = "Key prefixes of an organization's numbered items")
public class KeySequenceController {

    // Tags every log line of this controller with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KeySequenceController.class);

    // Saves new key prefixes.
    private final KeySequenceService keySequenceService;

    // Reads the key prefixes in force.
    private final KeySequenceQueryService keySequenceQueryService;

    // Records the start and end of each request.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Returns the prefix in force for every key kind of the organization, in a fixed order.
     *
     * Bigger picture:
     * A kind the organization never saved answers its default prefix, so the list always holds all kinds. The work
     * is done by {@link KeySequenceQueryService#listPrefixes}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization whose prefixes are read
     * @return one entry per kind, wrapped in the standard response
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List key prefixes", description = "The prefix of new keys of every kind, in a fixed order; "
            + "the default prefix for a kind the organization never saved")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "403", description = "Below MEMBER (ORG_SEC_003), not a member, or membership "
                    + "or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<KeySequencePrefixResponse>>> listPrefixes(
            @PathVariable UUID organizationId) {
        // Log the incoming key prefixes read.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                KeySequenceControllerLogConstant.KEY_PREFIXES_LIST_REQUEST, organizationId);

        // Read the prefix of every kind.
        List<KeySequencePrefixResponse> response = keySequenceQueryService.listPrefixes(organizationId);

        // Log the completed read.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                KeySequenceControllerLogConstant.KEY_PREFIXES_LIST_REQUEST_COMPLETED, organizationId);

        // Return a 200 OK response with the prefixes.
        return ResponseUtil.ok(KeySequenceControllerResponseConstant.RESPONSE_KEY_PREFIXES_RETRIEVED, response);
    }

    /**
     * Purpose:
     * Saves the prefixes of the kinds in the body, all or none, and returns the prefixes now in force for every kind.
     *
     * Bigger picture:
     * Keys are permanent, so a new prefix names only items created afterwards and the numbering goes on. A kind left
     * out keeps its prefix. The work is done by {@link KeySequenceService#updatePrefixes}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who makes the change
     * @param organizationId the organization whose prefixes change
     * @param request        the new prefixes, each kind at most once
     * @return one entry per kind, wrapped in the standard response
     */
    @PutMapping
    @RequiredUserAccess(OrganizationMemberRole.ADMIN)
    @Operation(summary = "Update key prefixes", description = "Sets the prefix of new keys of the given kinds; "
            + "existing keys keep theirs and the numbering goes on. Organization owners and admins only")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Malformed body or unknown kind (GEN_API_001)"),
            @ApiResponse(responseCode = "403", description = "Below ADMIN (ORG_SEC_003), not a member, or membership "
                    + "or organization disabled (ORG_SEC_001, ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Empty list, missing kind or prefix, or a prefix that is "
                    + "not an upper-case letter followed by 1 to 9 upper-case letters or digits (GEN_VAL_001); "
                    + "a kind given more than once (KSQ_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<KeySequencePrefixResponse>>> updatePrefixes(
            @Parameter(hidden = true) @GetUser User user,
            @PathVariable UUID organizationId,
            @RequestBody @Valid KeySequencePrefixesUpdateRequest request) {
        // Log the incoming key prefixes update.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                KeySequenceControllerLogConstant.KEY_PREFIXES_UPDATE_REQUEST, organizationId,
                request.prefixes().size());

        // Delegate the update to the service layer.
        List<KeySequencePrefixResponse> response = keySequenceService.updatePrefixes(user, organizationId, request);

        // Log the completed update.
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER,
                KeySequenceControllerLogConstant.KEY_PREFIXES_UPDATE_REQUEST_COMPLETED, organizationId);

        // Return a 200 OK response with the prefixes now in force.
        return ResponseUtil.ok(KeySequenceControllerResponseConstant.RESPONSE_KEY_PREFIXES_UPDATED, response);
    }
}
