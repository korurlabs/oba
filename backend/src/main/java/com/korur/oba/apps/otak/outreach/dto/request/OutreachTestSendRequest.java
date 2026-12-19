package com.korur.oba.apps.otak.outreach.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.outreach.constant.OutreachConstant;

/**
 * Request payload that sends the current mail of an outreach as a test to one internal address.
 *
 * The sender is chosen per test, as for a real send, because a draft stores no sender. The
 * recipient must be the address of an active member or of a mail sender of the request's
 * organization, so the endpoint never mails an outsider or the real contact; the service checks
 * that, after trimming and with case ignored.
 *
 * Bound by {@link com.korur.oba.apps.otak.outreach.controller.OutreachTestSendController#sendOutreachTest}
 * and handled by {@link com.korur.oba.apps.otak.outreach.service.OutreachTestSendService#send}.
 *
 * @param mailSenderId the mail sender of the organization the test goes out from
 * @param recipient    the internal address the test goes to
 * @see com.korur.oba.apps.otak.outreach.validator.OutreachValidator#ensureInternalRecipient
 */
@Schema(description = "Sends the current mail of an outreach as a test to an internal address")
public record OutreachTestSendRequest(

        @Schema(description = "Mail sender of the organization the test goes out from",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "3f6c2a8e-5b1d-4c7a-9e2f-1a2b3c4d5e6f")
        @NotNull(message = OutreachConstant.MAIL_SENDER_REQUIRED_MESSAGE)
        UUID mailSenderId,

        @Schema(description = "Address of an active member or a mail sender of the organization",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "jane.doe@example.com")
        @NotBlank(message = OutreachConstant.RECIPIENT_REQUIRED_MESSAGE)
        @Email(message = OutreachConstant.RECIPIENT_FORMAT_MESSAGE)
        @Size(max = OutreachConstant.RECIPIENT_MAX_LENGTH, message = OutreachConstant.RECIPIENT_SIZE_MESSAGE)
        String recipient
) {
}
