package com.korur.oba.apps.kazan.compliance.dto.internal;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;

/**
 * Purpose:
 * Holds how one enrolled Mac did on every device rule at one check.
 *
 * Bigger picture:
 * The Mac is named by its serial number, the external id of its discovered asset, so findings and evidence can tie
 * each result to the asset the discovery sync keeps. Log lines name it by its device ID instead, because a serial
 * number identifies a person's laptop. The values the Mac reported, the baseline and the check time travel with the
 * results, so the evidence snapshot can record what each outcome was judged on.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Builder
public record ComplianceDevicePostureInternal(

        @Schema(description = "The Mac's device ID, the only name a log line gives it")
        UUID deviceId,

        @Schema(description = "The Mac's serial number, the external id of its discovered asset")
        String serialNumber,

        @Schema(description = "One result per device rule, in the order of the rule keys")
        List<ComplianceDeviceRuleResultInternal> results,

        @Schema(description = "What the Mac last reported, as the rules read it")
        ComplianceDeviceObservationInternal observation,

        @Schema(description = "The effective baseline the Mac was checked against")
        DeviceBaselineEntry baseline,

        @Schema(description = "The instant of the check (UTC)")
        Instant checkedAt
) {
}
