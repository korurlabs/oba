package com.korur.oba.apps.kaya.dutyaction.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.JsonNode;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;

/**
 * Purpose:
 * Request payload a session sends to propose one action for its duty: what to do, with which values, why, and what it
 * expects of it.
 *
 * Bigger picture:
 * The record has no bean validation annotations on purpose. A failed bean validation logs the rejected value, and what
 * an agent sends may repeat what a customer wrote.
 * {@link com.korur.oba.apps.kaya.dutyaction.validator.DutyActionProposalValidator} checks the parts instead: it logs
 * no content and answers with an error code per part. The values are kept as the JSON that was sent, so a value that
 * is not a text can be refused instead of being turned into one.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 * @param kind        the name of the kind of action
 * @param values      what the action applies to and with which settings, as a text for each name
 * @param reason      why the agent proposes the action
 * @param expectation what the agent expects the action to bring about
 */
@Schema(description = "Duty action proposal request")
public record DutyActionProposalRequest(

        @Schema(description = "Kind of action, exactly as on the list", implementation = DutyActionKind.class,
                requiredMode = Schema.RequiredMode.REQUIRED, example = "ADS_CAMPAIGN_PAUSE")
        String kind,

        @Schema(description = "What the action applies to, as an object of texts with exactly the names that the kind "
                + "takes: ADS_CAMPAIGN_PAUSE takes campaign, TAGS_TAG_PAUSE takes tag, and SOCIAL_POST_PUBLISH takes "
                + "network and text. A text has 1 to 2,000 characters, not only spaces or separators, and no hidden "
                + "character such as a zero-width space. Tabs and line breaks are allowed. An emoji written with a "
                + "variation selector or a zero-width joiner is refused too",
                implementation = Object.class, types = "object", additionalPropertiesSchema = String.class,
                requiredMode = Schema.RequiredMode.REQUIRED, example = "{\"campaign\": \"sample-campaign\"}")
        JsonNode values,

        @Schema(description = "Why the agent proposes the action, 1 to 2,000 characters, not only spaces or separators",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "The campaign spends without any orders.")
        String reason,

        @Schema(description = "What the agent expects of the action, 1 to 2,000 characters, not only spaces or "
                + "separators",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Lower costs with the same number of orders.")
        String expectation
) {

    /**
     * Purpose:
     * Names the type only, without any part of the proposal.
     *
     * Bigger picture:
     * Spring can print a request body in its debug log, and what an agent sends may repeat what a customer wrote.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @return the description that is safe to log
     */
    @Override
    public String toString() {
        return "DutyActionProposalRequest";
    }
}
