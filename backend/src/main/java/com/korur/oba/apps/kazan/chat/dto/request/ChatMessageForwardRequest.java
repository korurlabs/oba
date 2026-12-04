package com.korur.oba.apps.kazan.chat.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;

/**
 * Request payload used to forward a message to other conversations.
 */
@Schema(description = "Forward chat message request")
public record ChatMessageForwardRequest(

        @Schema(description = "The channels, direct messages or group chats to forward to, each one the caller "
                + "can read; at most 5, a repeated one counts once", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotEmpty(message = "At least one conversation is required")
        @Size(max = ChatConstant.MAX_FORWARD_TARGETS, message = "A message is forwarded to at most 5 conversations")
        List<UUID> channelIds
) {
}
