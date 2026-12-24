package com.korur.oba.shrine.device.dto.response.embedded;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;

/**
 * Purpose:
 * The software update state of a Mac: what its last status report said about an update and the macOS version
 * the organization makes it install, with the day it must be installed by.
 *
 * Bigger picture:
 * The install state and the pending version are the Mac's own words, passed on as Apple reports them; each is
 * null when the Mac did not report it. The target version and deadline come from the organization's update
 * enforcement and are null while there is none. The deadline is a calendar day: the Mac installs at the end of
 * that working day on its own clock, so the day is the same for every viewer.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "The software update state of the Mac and the update the organization requires")
public record DeviceUpdateEmbeddedResponse(

        @Schema(description = "The install state the Mac last reported, as Apple names it; null when not reported",
                nullable = true, example = "downloading")
        String installState,

        @Schema(description = "The macOS version the Mac has pending; null when none is pending or not reported",
                nullable = true, example = "15.2")
        String pendingVersion,

        @Schema(description = "The macOS version the organization makes every Mac install; null without an "
                + "update enforcement", nullable = true, example = "15.2")
        String targetVersion,

        @Schema(description = "The day by which the Mac installs the target version, at the end of that working "
                + "day on its own clock; null without an update enforcement", nullable = true,
                example = "2027-01-07")
        LocalDate deadlineDay,

        @Schema(description = "When Ulak read the Mac's last update report, ISO-8601 in UTC; null before its first",
                nullable = true, example = "2026-12-24T09:01:05Z")
        Instant collectedAt
) {
}
