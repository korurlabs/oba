package com.korur.oba.apps.otak.outreach.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.otak.outreach.constant.OutreachConstant;
import com.korur.oba.apps.otak.outreach.enums.OutreachPurpose;

/**
 * Request payload that marks an outreach as real or test.
 *
 * Only the purpose is given: marking never changes the title, the contact, the mail or the
 * send columns, so a SENT outreach stays the record of what the contact received.
 *
 * Bound by {@link com.korur.oba.apps.otak.outreach.controller.OutreachController#changeOutreachPurpose}
 * and handled by {@link com.korur.oba.apps.otak.outreach.service.OutreachService#changePurpose}.
 *
 * @param purpose the new purpose of the outreach
 * @see com.korur.oba.apps.otak.outreach.service.impl.OutreachServiceImpl#changePurpose
 */
@Schema(description = "Marks an outreach as a real reach-out or a test")
public record OutreachPurposeRequest(

        @Schema(description = "New purpose of the outreach", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "TEST")
        @NotNull(message = OutreachConstant.PURPOSE_REQUIRED_MESSAGE)
        OutreachPurpose purpose
) {
}
