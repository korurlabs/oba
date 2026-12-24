package com.korur.oba.shrine.device.controller;

// 1. Framework-level
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.shrine.device.dto.request.DevicePostureCheckRequest;
import com.korur.oba.shrine.device.dto.response.DevicePostureCheckResponse;
import com.korur.oba.shrine.device.service.DevicePostureQueryService;

/**
 * Purpose:
 * The endpoint Cloudflare's custom device posture integration calls to score an organization's Macs.
 *
 * Bigger picture:
 * It runs on its own security chain ({@link com.korur.oba.dojo.security.config.CloudflarePostureSecurityConfig}),
 * which admits only a request whose Access token verifies for a stored Cloudflare connection, so the handler
 * carries no RequiredUserAccess; the organization comes from that connection, never from the request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Ulak | Device Posture Management",
        description = "Scores Cloudflare asks for, authorized by an Access token")
public class DevicePostureController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DevicePostureController.class);

    private final DevicePostureQueryService devicePostureQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Answers the score of each device Cloudflare lists, raw in Cloudflare's shape, not in the JSON envelope,
     * because Cloudflare reads exactly {"result": {...}}; see {@link DevicePostureQueryService#checkDevices}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param caller  the Cloudflare connection the Access token was signed for
     * @param request the devices to score
     * @return the score of each device by Cloudflare's device id
     */
    @PostMapping(value = SecurityConstant.ULAK_CLOUDFLARE_POSTURE_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Score devices for Cloudflare",
            description = "Cloudflare's custom device posture provider API, authorized by the Cf-Access-Jwt-Assertion "
                    + "token Cloudflare Access forwards. Matches devices to the organization's Macs by serial number: "
                    + "100 for an enrolled Mac whose latest Kazan check passed every rule and that has no open "
                    + "finding, 0 for any other device (a failed, unknown or missing check included), an empty "
                    + "s2s_id for an unknown serial. Errors use the envelope")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "The score of each device"),
            @ApiResponse(responseCode = "400", description = "The body is not readable JSON (GEN_API_001)"),
            @ApiResponse(responseCode = "401", description = "Missing, malformed, expired or untrusted Access token"),
            @ApiResponse(responseCode = "413", description = "The body is larger than 1 MiB (GEN_API_008)"),
            @ApiResponse(responseCode = "422", description = "No device list, more than 1000 devices, or a device "
                    + "without an id or with an over-long field (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<DevicePostureCheckResponse> checkDevices(
            @Parameter(hidden = true) @AuthenticationPrincipal CloudflarePosturePrincipal caller,
            @Valid @RequestBody DevicePostureCheckRequest request) {
        // Record the request; the service records how many devices it scores
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, CommonConstant.LOG_RECEIVED_REQUEST);
        // Score them within the connection's organization
        DevicePostureCheckResponse response = devicePostureQueryService.checkDevices(caller.organizationId(), request);
        // Record that the scores are answered
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, CommonConstant.LOG_COMPLETED_REQUEST);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(response);
    }
}
