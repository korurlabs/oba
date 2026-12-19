package com.korur.oba.apps.kazan.chat.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;
import com.korur.oba.apps.kazan.chat.constant.ChatExceptionLogConstant;
import com.korur.oba.apps.kazan.chat.service.ChatVoiceQueryService;
import com.korur.oba.apps.kazan.chat.service.ChatVoiceService;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Corrects, every minute, who Kazan shows in each voice channel against who LiveKit has connected, so a
 * participant whose leave webhook was lost, or everyone in a room LiveKit forgot on a restart, disappears from
 * the sidebar within two minutes. The same round disconnects whoever can no longer read their channel, so a
 * disconnect that failed when access ended heals itself.
 *
 * Only occupied channels are checked. A channel LiveKit cannot be asked about is logged as an error and keeps
 * its participants until the next round, so an outage never empties the sidebar; the other channels are
 * checked regardless. Every instance runs the round: removing a session that is already gone changes nothing.
 */
@Component
@RequiredArgsConstructor
public class ChatVoiceReconcileScheduler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatVoiceReconcileScheduler.class);

    private final ChatVoiceService chatVoiceService;
    private final ChatVoiceQueryService chatVoiceQueryService;
    private final LiveKitProperties liveKitProperties;
    private final LoggingService loggingService;

    /**
     * Reconciles every occupied voice channel.
     */
    @Scheduled(fixedDelayString = ChatConstant.VOICE_RECONCILE_INTERVAL,
            initialDelayString = ChatConstant.VOICE_RECONCILE_INITIAL_DELAY)
    public void reconcileChannels() {
        if (!liveKitProperties.isConfigured()) {
            return;
        }
        for (UUID channelId : chatVoiceQueryService.listOccupiedChannelIds()) {
            try {
                chatVoiceService.reconcileChannel(channelId);
            } catch (RuntimeException e) {
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job
                // has no caller to rethrow to, the other channels must still be checked, and the next round
                // checks this one again.
                loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, ChatExceptionLogConstant.CHAT_VOICE_RECONCILE_FAILED,
                        e, channelId);
            }
        }
    }
}
