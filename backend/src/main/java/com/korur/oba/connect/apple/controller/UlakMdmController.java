package com.korur.oba.connect.apple.controller;

// 1. Framework-level
import org.springframework.http.MediaType;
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
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.apple.constant.controller.UlakMdmControllerLogConstant;
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.connect.apple.helper.AppleMdmPlistHelper;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.dto.DeviceConnectMessage;
import com.korur.oba.shrine.device.service.DeviceCheckInService;

/**
 * Purpose:
 * The MDM check-in and connect endpoints a managed Mac calls.
 *
 * Bigger picture:
 * It runs on its own security chain without a JWT: the signature filter verifies Mdm-Signature over the
 * raw body against the path connection's device CA, so only an enrolled Mac reaches this controller, as
 * the principal that names its organization, device and enrollment. The connection segment of the path
 * was read by the filter. The body is taken as the bytes the filter checked, so what is read is exactly
 * what was signed. A handled check-in answers 200 with an empty body, except DeclarativeManagement, which
 * answers with Apple's JSON body; a connect answers 200 with the
 * next command as a property list or with an empty body when there is none, which is what the MDM client
 * expects; it reads no CustomResponse envelope.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-21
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
                    + "an empty body; answers DeclarativeManagement for the tokens, declaration-items and "
                    + "declaration/{class}/{identifier} endpoints with Apple's JSON body, and stores a status report "
                    + "with an empty answer. Authorized by the Mdm-Signature header, a detached CMS signature "
                    + "over the body by the Mac's identity certificate, not a JWT")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Message handled; a JSON body for DeclarativeManagement"),
            @ApiResponse(responseCode = "400", description = "The body is not a readable check-in message Ulak "
                    + "handles (APL_API_017), or a status report is not JSON (DEV_API_002)"),
            @ApiResponse(responseCode = "401", description = "Missing or wrong signature, an unknown connection, or "
                    + "a message the enrollment's state, identity or push topic does not allow"),
            @ApiResponse(responseCode = "404", description = "A declaration the organization does not have "
                    + "(DEV_NOT_005)"),
            @ApiResponse(responseCode = "410", description = "A user channel message (DEV_STA_003)"),
            @ApiResponse(responseCode = "413", description = "The body is larger than 1 MiB (APL_API_016)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<byte[]> checkIn(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakDevicePrincipal principal,
            @RequestBody byte[] body) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, UlakMdmControllerLogConstant.CHECK_IN_REQUEST,
                principal.enrollmentId(), body.length);

        // Read the message from the plist body; an unreadable one is refused before the device domain runs.
        DeviceCheckInMessage message = appleMdmPlistHelper.readCheckIn(body);
        // Each message moves the enrollment, or reads the declarations, in its own transaction.
        Optional<byte[]> answer = applyCheckIn(principal, message);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, UlakMdmControllerLogConstant.CHECK_IN_COMPLETED,
                principal.enrollmentId(), message.messageType());
        return buildCheckInResponse(answer);
    }

    /**
     * Reports on the command a Mac was given and hands out its next one.
     */
    @PutMapping("/{connectionId}/connect")
    @Operation(summary = "Exchange Mac commands",
            description = "Records the Mac's Acknowledged, Error, CommandFormatError or NotNow for the command it "
                    + "names and answers 200 with its next command as a property list, or with an empty body when "
                    + "none is waiting. Idle only asks for the next command. Authorized by the Mdm-Signature header, "
                    + "a detached CMS signature over the body by the Mac's identity certificate, not a JWT")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Status recorded; the next command, or an empty body"),
            @ApiResponse(responseCode = "400", description = "The body is not a readable connect message Ulak "
                    + "handles (APL_API_017)"),
            @ApiResponse(responseCode = "401", description = "Missing or wrong signature, an unknown connection, an "
                    + "enrollment that has no commands, or a report on a command the Mac was not given"),
            @ApiResponse(responseCode = "413", description = "The body is larger than 4 MiB (APL_API_016)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<byte[]> connect(
            @Parameter(hidden = true) @AuthenticationPrincipal UlakDevicePrincipal principal,
            @RequestBody byte[] body) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, UlakMdmControllerLogConstant.CONNECT_REQUEST,
                principal.enrollmentId(), body.length);

        // Read the message from the plist body; an unreadable one is refused before the device domain runs.
        DeviceConnectMessage message = appleMdmPlistHelper.readConnect(body);
        // Record the status and take the next command in one transaction.
        Optional<byte[]> delivery = deviceCheckInService.connect(principal, message);
        // Answer with the command, or with an empty body when none is waiting.
        ResponseEntity<byte[]> response = buildConnectResponse(delivery);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, UlakMdmControllerLogConstant.CONNECT_COMPLETED,
                principal.enrollmentId(), message.status(), delivery.isPresent());
        return response;
    }

    // Hands the message to the transition of its type. Each transition is a transactional method of the
    // service proxy; a dispatching method inside the service would call it on itself, past the proxy, and
    // the message would run without its transaction and device-row lock. So the choice is made here.
    // Only DeclarativeManagement answers with a body, and not for a status report.
    private Optional<byte[]> applyCheckIn(UlakDevicePrincipal principal, DeviceCheckInMessage message) {
        switch (message.messageType()) {
            // UserAuthenticate is the Authenticate of a user channel, which the first step refuses with 410.
            case AUTHENTICATE, USER_AUTHENTICATE -> deviceCheckInService.authenticate(principal, message);
            case TOKEN_UPDATE -> deviceCheckInService.updateToken(principal, message);
            case CHECK_OUT -> deviceCheckInService.checkOut(principal, message);
            case DECLARATIVE_MANAGEMENT -> {
                return deviceCheckInService.answerDeclarativeManagement(principal, message);
            }
        }
        return Optional.empty();
    }

    // The declarative management answer as JSON, or an empty body for the other check-ins.
    private ResponseEntity<byte[]> buildCheckInResponse(Optional<byte[]> answer) {
        if (answer.isEmpty()) {
            return ResponseEntity.ok().build();
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(answer.get());
    }

    // The next command as an XML property list, or an empty body when the Mac has none.
    private ResponseEntity<byte[]> buildConnectResponse(Optional<byte[]> delivery) {
        if (delivery.isEmpty()) {
            return ResponseEntity.ok().build();
        }
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_XML).body(delivery.get());
    }
}
