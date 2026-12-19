package com.korur.oba.apps.kazan.chat.listener;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;
import com.korur.oba.apps.kazan.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.kazan.chat.event.ChatVoiceChangedEvent;
import com.korur.oba.connect.livekit.client.LiveKitRoomClient;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Carries a committed end of access over to LiveKit: the users who can no longer read a voice channel are
 * disconnected from its room, and the room of a deleted channel is closed, which disconnects everyone in it.
 *
 * It runs after the commit, so a rolled-back change disconnects nobody and LiveKit is never called inside a
 * transaction. A failure is logged at error and not re-thrown: the change has committed and the request
 * succeeded. A user left connected by a failure has no participant row any more, so the sidebar no longer
 * shows them, and the reconciliation round disconnects them, or closes the room, on its next pass.
 */
@Component
@RequiredArgsConstructor
public class ChatVoiceRoomListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatVoiceRoomListener.class);

    private final LiveKitRoomClient liveKitRoomClient;
    private final LiveKitProperties liveKitProperties;
    private final LoggingService loggingService;

    /**
     * Disconnects the users who lost access, or closes the room of a deleted channel. Without LiveKit nobody
     * can be connected, so there is nothing to do.
     *
     * @param event the committed change
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onVoiceChanged(ChatVoiceChangedEvent event) {
        // Without LiveKit nobody can be connected, so there is nothing to carry over.
        boolean liveKitConfigured = liveKitProperties.isConfigured();
        // The channel's call lives in the room named after it.
        String roomName = ChatConstant.VOICE_ROOM_PREFIX + event.channelId();
        // A deleted channel's room is closed, which disconnects everyone in it.
        closeDeletedChannelRoom(event, liveKitConfigured, roomName);
        // Otherwise each user who lost access is disconnected from the room.
        disconnectLostReaders(event, liveKitConfigured, roomName);
    }

    private void closeDeletedChannelRoom(ChatVoiceChangedEvent event, boolean liveKitConfigured, String roomName) {
        if (!liveKitConfigured || !event.roomClosed()) {
            return;
        }
        try {
            liveKitRoomClient.deleteRoom(roomName);
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged at error for alerting; the change has committed, an after-commit
            // listener has no caller to re-throw to, and the channel's participant rows are already gone.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ChatExceptionLogConstant.CHAT_VOICE_DISCONNECT_FAILED,
                    failure, event.channelId(), event.disconnectedUserIds(), event.roomClosed());
        }
    }

    private void disconnectLostReaders(ChatVoiceChangedEvent event, boolean liveKitConfigured, String roomName) {
        if (!liveKitConfigured || event.roomClosed()) {
            return;
        }
        try {
            for (UUID userId : event.disconnectedUserIds()) {
                liveKitRoomClient.removeParticipant(roomName, userId.toString());
            }
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged at error for alerting; the change has committed, an after-commit
            // listener has no caller to re-throw to, and the users' participant rows are already gone.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, ChatExceptionLogConstant.CHAT_VOICE_DISCONNECT_FAILED,
                    failure, event.channelId(), event.disconnectedUserIds(), event.roomClosed());
        }
    }
}
