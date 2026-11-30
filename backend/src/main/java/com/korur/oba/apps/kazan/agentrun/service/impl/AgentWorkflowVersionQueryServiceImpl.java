package com.korur.oba.apps.kazan.agentrun.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kazan.agentrun.dto.response.AgentWorkflowVersionResponse;
import com.korur.oba.apps.kazan.agentrun.entity.AgentWorkflowVersion;
import com.korur.oba.apps.kazan.agentrun.enums.AgentRunKind;
import com.korur.oba.apps.kazan.agentrun.mapper.AgentWorkflowVersionMapper;
import com.korur.oba.apps.kazan.agentrun.repository.AgentWorkflowVersionRepository;
import com.korur.oba.apps.kazan.agentrun.service.AgentWorkflowVersionQueryService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Implementation of agent workflow version read operations. Every read is scoped to one organization.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AgentWorkflowVersionQueryServiceImpl implements AgentWorkflowVersionQueryService {

    private final AgentWorkflowVersionRepository agentWorkflowVersionRepository;
    private final AgentWorkflowVersionMapper agentWorkflowVersionMapper;
    private final AgentValidator agentValidator;
    private final UserQueryService userQueryService;

    @Override
    public List<AgentWorkflowVersionResponse> listActive(User user, UUID organizationId) {
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_AGENT_WORKFLOW_LIST);

        List<AgentWorkflowVersion> versions =
                agentWorkflowVersionRepository.findAllByOrganizationIdAndActiveTrueOrderByNameAsc(organizationId);
        List<UUID> publisherIds = versions.stream()
                .map(AgentWorkflowVersion::getPublishedByUserId)
                .distinct()
                .toList();
        // A publisher whose account was removed is not found; the version is listed without a name.
        Map<UUID, User> publishers = new HashMap<>();
        for (User publisher : userQueryService.getUserEntitiesByIds(publisherIds)) {
            publishers.put(publisher.getId(), publisher);
        }
        return versions.stream()
                .map((AgentWorkflowVersion version) -> agentWorkflowVersionMapper.toResponse(version,
                        publishers.get(version.getPublishedByUserId())))
                .toList();
    }

    @Override
    public Optional<AgentWorkflowVersion> findActive(UUID organizationId, AgentRunKind kind) {
        return agentWorkflowVersionRepository.findByOrganizationIdAndNameAndActiveTrue(organizationId,
                AgentWorkflowConstant.WORKFLOW_OF_KIND.get(kind));
    }

    @Override
    public Optional<AgentWorkflowVersion> findById(UUID organizationId, UUID id) {
        return agentWorkflowVersionRepository.findByIdAndOrganizationId(id, organizationId);
    }
}
