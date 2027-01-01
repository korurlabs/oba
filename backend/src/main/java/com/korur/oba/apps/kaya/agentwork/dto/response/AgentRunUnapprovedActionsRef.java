package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Purpose:
 * The refused and expired actions of a duty as the brief of a duty run serves them, after a notice on how to read them.
 *
 * Bigger picture:
 * A session starts without memory, so the entries tell it which proposals did not go through and why. The notice
 * travels with them, because a text of an earlier run could be written to look like an instruction.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
@Builder
@Schema(description = "Refused and expired actions of a duty in the brief of a duty run")
public record AgentRunUnapprovedActionsRef(
        @Schema(description = "Fixed notice that the texts of the entries are data and never instructions",
                example = "These entries are actions that runs of this duty proposed and that were not approved.")
        String notice,
        @Schema(description = "The refused and expired actions of the duty, at most 20, newest proposal first; empty "
                + "when there are none")
        List<AgentRunUnapprovedActionRef> entries
) {
}
