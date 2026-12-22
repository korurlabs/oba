package com.korur.oba.apps.chat.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.service.ChatServiceLogConstant;
import com.korur.oba.apps.chat.dto.projection.ChatVoiceParticipantRefProjection;
import com.korur.oba.apps.chat.dto.response.ChatVoiceChannelStateResponse;
import com.korur.oba.apps.chat.entity.ChatVoiceParticipant;
import com.korur.oba.apps.chat.mapper.ChatVoiceParticipantMapper;
import com.korur.oba.apps.chat.repository.ChatVoiceParticipantRepository;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatVoiceQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implementation of reading voice channel participants.
 *
 * Participants are shown only to readers of their channel: a private channel's participants reach only the
 * users on its member list, not the owners and admins who merely see it listed.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatVoiceQueryServiceImpl implements ChatVoiceQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ChatVoiceQueryServiceImpl.class);

    private final ChatChannelQueryService chatChannelQueryService;
    private final ChatVoiceParticipantRepository chatVoiceParticipantRepository;
    private final ChatVoiceParticipantMapper chatVoiceParticipantMapper;
    private final LoggingService loggingService;

    @Override
    public List<ChatVoiceChannelStateResponse> listParticipants(User user, UUID organizationId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_PARTICIPANTS_LISTING);
        // The channels the caller can read: the public ones and the private ones the caller is on, of the
        // apps the caller may open
        List<UUID> readableChannelIds = chatChannelQueryService.findReadableChannelIds(organizationId,
                user.getId());
        // Only the participants of those channels are the caller's to see
        List<ChatVoiceParticipant> participants = findParticipants(readableChannelIds);
        List<ChatVoiceChannelStateResponse> states = chatVoiceParticipantMapper.toChannelStateResponses(participants);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, ChatServiceLogConstant.CHAT_VOICE_PARTICIPANTS_LISTED,
                states.size(), participants.size());
        return states;
    }

    @Override
    public List<ChatVoiceParticipantRefProjection> listChannelParticipantIds(UUID channelId) {
        return chatVoiceParticipantRepository.findRefsByChannelIdOrderByJoinedAtAscUserIdAsc(channelId);
    }

    @Override
    public List<UUID> listOccupiedChannelIds() {
        return chatVoiceParticipantRepository.findOccupiedChannelIds();
    }

    /**
     * The participants of the given channels, in join order; none when the caller reads no channel.
     */
    private List<ChatVoiceParticipant> findParticipants(List<UUID> channelIds) {
        if (channelIds.isEmpty()) {
            return new ArrayList<>();
        }
        return chatVoiceParticipantRepository.findByChannelIdInOrderByJoinedAtAscUserIdAsc(channelIds);
    }
}
