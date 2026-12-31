package com.korur.oba.apps.skills.agentwork.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.service.AgentChatInputQueryServiceLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.skills.agentwork.entity.AgentChatInput;
import com.korur.oba.apps.skills.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.skills.agentwork.repository.AgentChatInputRepository;
import com.korur.oba.apps.skills.agentwork.service.AgentChatInputQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Implementation of the chat input reads. It reads only {@link AgentChatInputRepository} and the active members
 * through {@link OrganizationMemberQueryService}, never a plan, so both
 * {@link com.korur.oba.apps.skills.plan.service.impl.PlanQueryServiceImpl} and {@link AgentRunQueryServiceImpl} can
 * call it.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AgentChatInputQueryServiceImpl implements AgentChatInputQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentChatInputQueryServiceImpl.class);

    private final AgentChatInputRepository agentChatInputRepository;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AgentRunMapper agentRunMapper;
    private final LoggingService loggingService;

    @Override
    public List<AgentChatInputRef> findNewestChatInputs(UUID organizationId, UUID ticketId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentChatInputQueryServiceLogConstant.READING_CHAT_INPUTS,
                organizationId, ticketId);
        // Only people who are still active members count, so an author who left never takes a place among the 20.
        Set<UUID> activePeople = organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                EnumSet.allOf(OrganizationMemberRole.class));
        // The newest 20 inputs of those people on the ticket, newest first.
        List<AgentChatInput> newestInputs = agentChatInputRepository
                .findTop20ByOrganizationIdAndTicketIdAndAuthorUserIdInOrderByCreatedAtDescIdDesc(
                        organizationId, ticketId, activePeople);
        // The inputs are read like the thread, oldest first.
        List<AgentChatInputRef> chatInputs = agentRunMapper.toChatInputRefs(newestInputs.reversed());
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentChatInputQueryServiceLogConstant.CHAT_INPUTS_READ,
                organizationId, ticketId, chatInputs.size());
        return chatInputs;
    }
}
