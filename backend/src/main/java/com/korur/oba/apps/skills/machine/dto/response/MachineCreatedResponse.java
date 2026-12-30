package com.korur.oba.apps.skills.machine.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK

// 4. Internal

@Builder
@Schema(description = "A registered machine and its recorder token, which is shown only in this response")
public record MachineCreatedResponse(
        @Schema(description = "The machine")
        MachineResponse machine,

        @Schema(description = "The recorder token in plaintext; Skills keeps only its hash", example = "kyt_Q2xhdWRlQ29kZVJlY29yZGVyVG9rZW5FeGFtcGxlMDA")
        String token
) {
}
