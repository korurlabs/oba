package com.korur.oba.apps.skills.ingest.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.apps.skills.ingest.constant.controller.IngestControllerLogConstant;
import com.korur.oba.apps.skills.ingest.constant.controller.IngestControllerResponseConstant;
import com.korur.oba.apps.skills.ingest.dto.request.IngestBatchRequest;
import com.korur.oba.apps.skills.ingest.dto.response.IngestBatchResponse;
import com.korur.oba.apps.skills.ingest.service.IngestService;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;

/**
 * The recorder's batch endpoint, on the machine token chain: the bearer machine token names the
 * organization, the user and the machine, so the request carries no JWT and no X-Organization-ID.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/skills/ingest")
@Tag(name = "Ingest", description = "Recorder batches, authenticated by a machine token")
public class IngestController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(IngestController.class);

    private final IngestService ingestService;
    private final LoggingService loggingService;

    /**
     * Applies one batch of a session and acknowledges the highest seq up to which Skills holds every seq.
     */
    @PostMapping("/batches")
    @Operation(summary = "Send a recorder batch",
            description = "Bearer machine token. Events with a seq Skills already holds are skipped, so a batch "
                    + "may be sent again after a lost acknowledgement. A batch needs events or usage. A handoff or plan "
                    + "whose content holds U+0000 is a binary file and is not stored, whatever its length; U+0000 in any "
                    + "other text is stored as U+FFFD")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Batch applied; acknowledgedSeq is the highest seq up to "
                    + "which every seq from 1 is held"),
            @ApiResponse(responseCode = "400", description = "SKL_VAL_009: usage out of range; SKL_VAL_013: an event "
                    + "is invalid; SKL_VAL_014: no events and no usage; GEN_API_001: remote URL not accepted"),
            @ApiResponse(responseCode = "401", description = "SKL_SEC_003: token missing, unknown, revoked or expired, "
                    + "machine retired, or organization deleted"),
            @ApiResponse(responseCode = "403", description = "ORG_SEC_005: the organization is disabled; the token stays "
                    + "valid, so send the batch again later"),
            @ApiResponse(responseCode = "409", description = "SKL_VAL_001: session of another user"),
            @ApiResponse(responseCode = "413", description = "SKL_VAL_012: body over 8 MiB"),
            @ApiResponse(responseCode = "422", description = "SKL_VAL_002: repository archived; GEN_VAL_001: a field "
                    + "is invalid"),
            @ApiResponse(responseCode = "429", description = "SKL_SEC_004: more than 120 batches in a minute; "
                    + "Retry-After gives the seconds until the token's window ends"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<IngestBatchResponse>> ingestBatch(
            @Parameter(hidden = true) @AuthenticationPrincipal MachinePrincipal principal,
            @Valid @RequestBody IngestBatchRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, IngestControllerLogConstant.BATCH_REQUEST,
                request.sessionId(), principal.machineId());
        IngestBatchResponse response = ingestService.ingestBatch(principal, request);
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, IngestControllerLogConstant.BATCH_COMPLETED,
                response.sessionId(), response.acknowledgedSeq());
        return ResponseUtil.ok(IngestControllerResponseConstant.RESPONSE_BATCH_ACKNOWLEDGED, response);
    }
}
