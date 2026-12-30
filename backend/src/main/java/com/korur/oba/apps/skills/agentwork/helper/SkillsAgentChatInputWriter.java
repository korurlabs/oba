package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.helper.SkillsAgentChatInputWriterLogConstant;
import com.korur.oba.apps.skills.agentwork.entity.AgentChatInput;
import com.korur.oba.apps.skills.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.skills.agentwork.repository.AgentChatInputRepository;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.service.AgentChatInputWriter;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Skills' side of the chat input a person gives an agent: the implementation of {@link AgentChatInputWriter}, the
 * one bean Kazan calls to keep a reply in the agent's thread for a ticket, or to remove it again.
 *
 * Each input is a row of {@link AgentChatInput}, read by a plan run's brief through
 * {@link com.korur.oba.apps.skills.agentwork.service.AgentRunQueryService#getBrief}. The author's name is stored as
 * {@link AgentRunMapper#toDisplayName} gives it, the name a run's comments show, never an email address. Both
 * methods join the caller's transaction, so a change that fails in Kazan leaves no input behind.
 */
@Component
@RequiredArgsConstructor
public class SkillsAgentChatInputWriter implements AgentChatInputWriter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(SkillsAgentChatInputWriter.class);

    private final AgentChatInputRepository agentChatInputRepository;
    private final AgentRunMapper agentRunMapper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public void keep(User person, UUID organizationId, UUID ticketId, UUID chatMessageId, String text) {
        // Store the reply for the ticket with the name the plan shows for its author.
        agentChatInputRepository.save(AgentChatInput.builder()
                .organizationId(organizationId)
                .ticketId(ticketId)
                .authorUserId(person.getId())
                .authorName(agentRunMapper.toDisplayName(person))
                .chatMessageId(chatMessageId)
                .text(text)
                .build());
        // Record who gave input on which ticket, without the words, which are the person's own.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, SkillsAgentChatInputWriterLogConstant.CHAT_INPUT_KEPT,
                organizationId, ticketId, chatMessageId, person.getId());
    }

    @Override
    @Transactional
    public void forget(UUID chatMessageId) {
        // The thread no longer shows the kept words, so no plan may read them any more.
        long removedInputs = agentChatInputRepository.deleteByChatMessageId(chatMessageId);
        // Record whether the message had an input; at debug level, since most changed messages never had one.
        loggingService.debug(LOG_PREFIX, LogLayer.HELPER, SkillsAgentChatInputWriterLogConstant.CHAT_INPUT_FORGOTTEN,
                chatMessageId, removedInputs);
    }
}
