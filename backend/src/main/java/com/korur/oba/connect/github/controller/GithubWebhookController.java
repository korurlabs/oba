package com.korur.oba.connect.github.controller;

// 1. Framework-level
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.constant.controller.GithubWebhookControllerLogConstant;
import com.korur.oba.connect.github.constant.controller.GithubWebhookControllerResponseConstant;
import com.korur.oba.connect.github.dto.GithubWebhookPrincipal;
import com.korur.oba.connect.github.dto.response.GithubWebhookResponse;
import com.korur.oba.connect.github.service.GithubWebhookService;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.ResponseUtil;

/**
 * Webhook that the GitHub App's deliveries reach. It runs on its own security chain without a JWT:
 * the signature filter checks X-Hub-Signature-256 over the raw body, so only GitHub reaches this
 * controller, as the principal that carries the organization of the installation. The body is
 * taken as the raw bytes the filter checked, not bound to a type first, so what is read is exactly
 * what was signed. What a delivery causes is decided by the listeners of the events
 * {@link com.korur.oba.connect.github.service.GithubWebhookService} publishes.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/integrations/github")
@Tag(name = "GitHub integration", description = "GitHub App webhook that reports pull request and workflow activity")
public class GithubWebhookController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GithubWebhookController.class);

    private final GithubWebhookService githubWebhookService;
    private final LoggingService loggingService;

    /**
     * Receives one GitHub App webhook delivery.
     */
    @PostMapping
    @Operation(summary = "Receive GitHub delivery",
            description = "Publishes an application event for a pull_request, pull_request_review, "
                    + "pull_request_review_comment, issue_comment on a pull request, or workflow_run delivery of the "
                    + "configured installation. Every other event, ping included, is answered 200 and changes nothing. "
                    + "Authorized by the X-Hub-Signature-256 signature over the body, not a JWT")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "The body of a subscribed event is unreadable (GHB_API_001), "
                    + "or the X-GitHub-Delivery header of a signed delivery is missing or no GUID (GHB_API_002)"),
            @ApiResponse(responseCode = "401", description = "Missing or wrong signature, a body above 2 MB, "
                    + "or no webhook secret configured"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<GithubWebhookResponse>> receiveDelivery(
            @Parameter(hidden = true) @AuthenticationPrincipal GithubWebhookPrincipal principal,
            @RequestHeader(name = GithubConstant.HEADER_EVENT, required = false) String event,
            @RequestHeader(name = GithubConstant.HEADER_DELIVERY, required = false) String deliveryId,
            @RequestBody byte[] body) {
        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                GithubWebhookControllerLogConstant.GITHUB_WEBHOOK_REQUEST,
                deliveryId,
                event,
                body.length);

        GithubWebhookResponse response =
                githubWebhookService.receiveDelivery(principal.organizationId(), event, deliveryId, body);

        loggingService.observe(
                LOG_PREFIX,
                LogLayer.CONTROLLER,
                GithubWebhookControllerLogConstant.GITHUB_WEBHOOK_COMPLETED,
                deliveryId,
                event,
                response.published());

        return ResponseUtil.ok(GithubWebhookControllerResponseConstant.RESPONSE_DELIVERY_RECEIVED, response);
    }
}
