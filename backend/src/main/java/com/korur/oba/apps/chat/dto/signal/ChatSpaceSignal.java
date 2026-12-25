package com.korur.oba.apps.chat.dto.signal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;
import com.korur.oba.apps.chat.event.ChatSpaceChangedEvent;
import com.korur.oba.connect.realtime.dto.RealtimeSignal;

/**
 * A created, renamed or deleted space, on the user queue of each concerned user. The client reloads its
 * spaces and channels.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 * @param type    SPACE_CHANGED
 * @param spaceId the space
 */
public record ChatSpaceSignal(String type, UUID spaceId) implements RealtimeSignal {

    /**
     * Builds the signal of a space change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param event the committed change
     * @return the signal
     */
    public static ChatSpaceSignal of(ChatSpaceChangedEvent event) {
        return new ChatSpaceSignal(ChatConstant.SIGNAL_SPACE_CHANGED, event.spaceId());
    }
}
