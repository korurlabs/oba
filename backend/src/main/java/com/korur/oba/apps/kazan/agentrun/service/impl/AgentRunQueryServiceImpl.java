package com.korur.oba.apps.kazan.agentrun.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.kazan.agentrun.repository.AgentRunRepository;
import com.korur.oba.apps.kazan.agentrun.service.AgentRunQueryService;

/**
 * Implementation of agent run read operations.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AgentRunQueryServiceImpl implements AgentRunQueryService {

    private final AgentRunRepository agentRunRepository;

    @Override
    public Optional<AgentRunOfPullRequestProjection> findRunOfPullRequest(UUID organizationId,
                                                                          String repositoryFullName, int number) {
        return agentRunRepository.findRunOfPullRequest(organizationId, repositoryFullName, number);
    }
}
