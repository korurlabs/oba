package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.apple.constant.controller.UlakMdmControllerLogConstant;
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.connect.apple.helper.AppleMdmPlistHelper;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.service.DeviceCheckInService;

/**
 * Purpose:
 * The MDM check-in endpoint a managed Mac calls.
 *
 * Bigger picture:
 * It runs on its own security chain without a JWT: the signature filter verifies Mdm-Signature over the
 * raw body against the path connection's device CA, so only an enrolled Mac reaches this controller, as
 * the principal that names its organization, device and enrollment. The connection segment of the path
 * was read by the filter. The body is taken as the bytes the filter checked, so what is read is exactly
 * what was signed. A handled message answers 200 with an empty body, which is what the MDM client
 * expects; it reads no CustomResponse envelope.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/ulak/mdm")
@Tag(name = "Ulak MDM", description = "Endpoints a managed Mac calls, authorized by its Mdm-Signature")
public class UlakMdmController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UlakMdmController.class);

    private final AppleMdmPlistHelper appleMdmPlistHelper;
    private final DeviceCheckInService deviceCheckInService;
    private final LoggingService loggingService;

    /**
     * Receives one check-in message of a Mac.
     */
    @PutMapping("/{connectionId}/checkin")
    @Operation(summary = "Receive Mac check-in",
            description = "Handles Authenticate, TokenUpdate and CheckOut of an enrolled Mac and answers 200 with "
                    + "an empty body. Authorized by the Mdm-Signature header, a detached CMS signature over the body "
                    + "by the Mac's identity certificate, not a JWT")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Message handled"),
            @ApiResponse(responseCode = "400", description = "The body is not a readable check-in message Ulak "
                    + "handles (APL_API_017)"),
            @ApiResponse(responseCode = "401", description = "Missing or wrong signature, an unknown connection, or "
                    + "a message the enrollment's state, identity or push topic does not allow"),
            @ApiResponse(responseCode = "410", description = "A user channel message (DEV_STA_003)"),
            @ApiResponse(responseCode = "413", description = "The body is larger than 1 MiB (APL_API_016)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<Void> checkIn(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakDevicePrincipal principal,
            @RequestBody byte[] body) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, UlakMdmControllerLogConstant.CHECK_IN_REQUEST,
                principal.enrollmentId(), body.length);

        // Read the message from the plist body; an unreadable one is refused before the device domain runs.
        DeviceCheckInMessage message = appleMdmPlistHelper.readCheckIn(body);
        // Each message moves the enrollment in its own transaction.
        applyCheckIn(principal, message);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, UlakMdmControllerLogConstant.CHECK_IN_COMPLETED,
                principal.enrollmentId(), message.messageType());
        return ResponseEntity.ok().build();
    }

    // Hands the message to the transition of its type. Each transition is a transactional method of the
    // service proxy; a dispatching method inside the service would call it on itself, past the proxy, and
    // the message would run without its transaction and device-row lock. So the choice is made here.
    private void applyCheckIn(UlakDevicePrincipal principal, DeviceCheckInMessage message) {
        switch (message.messageType()) {
            // UserAuthenticate is the Authenticate of a user channel, which the first step refuses with 410.
            case AUTHENTICATE, USER_AUTHENTICATE -> deviceCheckInService.authenticate(principal, message);
            case TOKEN_UPDATE -> deviceCheckInService.updateToken(principal, message);
            case CHECK_OUT -> deviceCheckInService.checkOut(principal, message);
        }
    }
}
