package com.korur.oba.apps.skills.duty.dto.response;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.duty.dto.response.embedded.DutyReferenceResponse;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;

@Builder
@Schema(description = "A duty: work an agent repeats once a day without a ticket")
public record DutyDetailResponse(
        // Attributes
        @Schema(description = "Id", example = "7c9e6679-7425-40de-944b-e07fc1f90ae7")
        UUID id,

        @Schema(description = "Name", example = "Sample duty")
        String name,

        @Schema(description = "What the agent must achieve", example = "Sample goal")
        String goal,

        @Schema(description = "Name of the workflow a run follows", example = "sample-workflow")
        String workflowName,

        @Schema(description = "Most runs the duty may start in one day, 1 to 10", example = "1")
        int maxRunsPerDay,

        @Schema(description = "Most plan runs of tickets the duty may start in one week, 0 to 20; 0 lets it start none",
                example = "3")
        int maxTicketStartsPerWeek,

        @Schema(description = "Version of the duty, raised by every change", example = "3")
        long version,

        // Enums
        @Schema(description = "Whether the duty starts runs", example = "STOPPED")
        DutyStatus status,

        // Relations
        @Schema(description = "Agent that does the runs")
        DutyReferenceResponse agent,

        @Schema(description = "Person who is told when the duty needs attention")
        DutyReferenceResponse namedUser,

        @Schema(description = "Person who approved that the duty runs")
        DutyReferenceResponse approver,

        @Schema(description = "Repository the runs work in")
        DutyReferenceResponse repository,

        // Timestamps
        // A time of day in UTC, not an instant, so it is sent as HH:mm.
        @Schema(description = "Time of day the duty is due, once a day, HH:mm in UTC", type = "string",
                example = "06:30")
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "HH:mm")
        LocalTime startTime,

        @Schema(description = "Creation timestamp", example = "2026-12-01T09:30:00Z")
        Instant createdAt,

        @Schema(description = "Last update timestamp", example = "2026-12-05T09:15:00Z")
        Instant updatedAt
) {
}
