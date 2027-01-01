package com.korur.oba.apps.kaya.dutyaction.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;

/**
 * Purpose:
 * Request payload a reviewer agent sends to judge one proposed action: what it decides and why.
 *
 * Bigger picture:
 * The record has no bean validation annotations on purpose. A failed bean validation logs the rejected value, and what
 * an agent sends may repeat what a customer wrote.
 * {@link com.korur.oba.apps.kaya.dutyaction.validator.DutyActionVerdictValidator} checks the parts instead: it logs
 * no content and answers with an error code per part. A missing decision stays null, so that the validator can refuse
 * it, and {@link DutyActionDecision#fromName} refuses a decision that is not an exact name.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 * @param decision whether the proposed action may be run
 * @param reason   why the reviewer decided so
 */
@Schema(description = "Duty action verdict request")
public record DutyActionVerdictRequest(

        @Schema(description = "What the reviewer decides, exactly APPROVED or REFUSED",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "REFUSED")
        DutyActionDecision decision,

        @Schema(description = "Why the reviewer decided so, for an approval too, 1 to 2,000 characters, not only "
                + "spaces or separators",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "The campaign still brings in orders.")
        String reason
) {

    /**
     * Purpose:
     * Names the type only, without any part of the verdict.
     *
     * Bigger picture:
     * Spring can print a request body in its debug log, and what an agent sends may repeat what a customer wrote.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2027-01-01
     * @updated 2027-01-01
     * @return the description that is safe to log
     */
    @Override
    public String toString() {
        return "DutyActionVerdictRequest";
    }
}
