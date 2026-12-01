package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentWorkflowServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentWorkflowPublishRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkflowVersionResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentWorkflowVersion;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentWorkflowVersionMapper;
import com.korur.oba.apps.kaya.agentwork.repository.AgentWorkflowVersionRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentWorkflowVersionService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentWorkflowVersionValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.FileHashUtil;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implementation of agent workflow version write operations.
 *
 * The publishes of one workflow of one organization are serialised by a transaction-scoped advisory
 * lock, so each reads the highest version number only after the publish before it committed: two
 * publishes at once never pick the same number, and the active flag moves from the old version to
 * the new one in the same transaction, so the workflow is never without an active version once it
 * was published.
 */
@Service
@RequiredArgsConstructor
public class AgentWorkflowVersionServiceImpl implements AgentWorkflowVersionService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentWorkflowVersionServiceImpl.class);

    private final AgentWorkflowVersionRepository agentWorkflowVersionRepository;
    private final AgentWorkflowVersionMapper agentWorkflowVersionMapper;
    private final AgentWorkflowVersionValidator agentWorkflowVersionValidator;
    private final AgentValidator agentValidator;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public AgentWorkflowVersionResponse publish(User user, UUID organizationId, AgentWorkflowPublishRequest request) {
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_AGENT_WORKFLOW_PUBLISH);
        agentWorkflowVersionValidator.ensurePublisherIsAdmin(organizationId, user);

        String name = request.name();
        agentWorkflowVersionRepository.lockPublishes(AgentWorkflowConstant.PUBLISH_LOCK_KEY_PREFIX + organizationId
                + AgentWorkflowConstant.LOCK_KEY_SEPARATOR + name);
        int versionNumber = agentWorkflowVersionRepository.findMaxVersionNumber(organizationId, name) + 1;
        Instant now = Instant.now(clock);
        agentWorkflowVersionRepository.deactivate(organizationId, name, now);
        String contentSha256 = FileHashUtil.sha256Hex(request.content().getBytes(StandardCharsets.UTF_8));
        AgentWorkflowVersion version = agentWorkflowVersionRepository.saveAndFlush(agentWorkflowVersionMapper.toEntity(
                request, organizationId, versionNumber, contentSha256, user.getId(), now));

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentWorkflowServiceLogConstant.WORKFLOW_PUBLISHED,
                organizationId, name, versionNumber, contentSha256, request.sourceCommit(), user.getId());
        return agentWorkflowVersionMapper.toResponse(version, user);
    }
}
