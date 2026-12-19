package com.korur.oba.apps.kazan.chat.scheduler;

// 1. Framework-level
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.LinkedHashSet;
import java.util.Set;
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
 * the sidebar within two minutes. The same round disconnects whoever can no longer read their channel, and
 * closes a room whose channel was deleted, so a disconnect or close that failed when access ended heals itself.
 *
 * The channels checked are those Kazan shows someone in and those LiveKit holds an open room for. A channel
 * LiveKit cannot be asked about is logged as an error and keeps its participants until the next round, so an
 * outage never empties the sidebar; the other channels are checked regardless. When LiveKit cannot list its
 * rooms, the round still checks the occupied channels and only the rooms without participants wait for the
 * next round. Every instance runs the round: removing a session that is already gone changes nothing.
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
     * Reconciles every occupied voice channel and every channel with an open room.
     */
    @Scheduled(fixedDelayString = ChatConstant.VOICE_RECONCILE_INTERVAL,
            initialDelayString = ChatConstant.VOICE_RECONCILE_INITIAL_DELAY)
    public void reconcileChannels() {
        if (!liveKitProperties.isConfigured()) {
            return;
        }
        // The channels Kazan shows someone in, and those LiveKit has a room open for
        Set<UUID> channelIds = findChannelsToCheck();
        for (UUID channelId : channelIds) {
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

    /**
     * The occupied channels and those with an open room. When LiveKit cannot list its rooms only the occupied
     * channels are returned, so a refusal of the list alone does not stop the ghost cleanup of the sidebar.
     */
    private Set<UUID> findChannelsToCheck() {
        Set<UUID> channelIds = new LinkedHashSet<>(chatVoiceQueryService.listOccupiedChannelIds());
        try {
            channelIds.addAll(chatVoiceService.listOpenRoomChannelIds());
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a scheduled job has no
            // caller to rethrow to, the occupied channels are still checked, and the next round lists the rooms
            // again.
            loggingService.error(LOG_PREFIX, LogLayer.SCHEDULER, ChatExceptionLogConstant.CHAT_VOICE_ROOMS_LIST_FAILED,
                    e);
        }
        return channelIds;
    }
}
