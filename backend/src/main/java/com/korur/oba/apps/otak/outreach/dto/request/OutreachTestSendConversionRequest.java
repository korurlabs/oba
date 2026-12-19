package com.korur.oba.apps.otak.outreach.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.outreach.constant.OutreachConstant;

/**
 * Request payload that turns a sent rehearsal outreach into a test send of the real outreach it
 * rehearsed. The outreach in the path is the rehearsal and is deleted; the target keeps the
 * record of what the rehearsal looked like.
 *
 * Bound by {@link com.korur.oba.apps.otak.outreach.controller.OutreachTestSendController#convertOutreachToTestSend}
 * and handled by {@link com.korur.oba.apps.otak.outreach.service.OutreachTestSendService#convert}.
 *
 * @param targetOutreachId the MAIL outreach of the organization that receives the test send
 */
@Schema(description = "Turns a sent rehearsal outreach into a test send of another outreach")
public record OutreachTestSendConversionRequest(

        @Schema(description = "MAIL outreach of the organization that receives the test send",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "3f6c2a8e-5b1d-4c7a-9e2f-1a2b3c4d5e6f")
        @NotNull(message = OutreachConstant.TARGET_OUTREACH_REQUIRED_MESSAGE)
        UUID targetOutreachId
) {
}
