package com.korur.oba.apps.skills.repository.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.repository.constant.service.RepositoryServiceLogConstant;
import com.korur.oba.apps.skills.repository.dto.request.RepositoryCreateRequest;
import com.korur.oba.apps.skills.repository.dto.request.RepositoryUpdateRequest;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.repository.helper.RemoteUrlHelper;
import com.korur.oba.apps.skills.repository.mapper.RepositoryMapper;
import com.korur.oba.apps.skills.repository.repository.RepositoryRepository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.repository.service.RepositoryService;
import com.korur.oba.apps.skills.repository.validator.RepositoryValidator;

@Service
@RequiredArgsConstructor
public class RepositoryServiceImpl implements RepositoryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(RepositoryServiceImpl.class);

    private final RepositoryRepository repositoryRepository;
    private final RepositoryQueryService repositoryQueryService;
    private final RepositoryMapper repositoryMapper;
    private final RepositoryValidator repositoryValidator;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public RepositoryResponse updateRepository(
            User actor, UUID organizationId, UUID repositoryId, RepositoryUpdateRequest request) {
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                RepositoryServiceLogConstant.UPDATING_REPOSITORY, actor.getId(), repositoryId, organizationId);

        Repository repository = repositoryQueryService.getEntityById(organizationId, repositoryId);
        String oldName = repository.getName();
        String oldTicketUrlTemplate = repository.getTicketUrlTemplate();
        RepositoryStatus oldStatus = repository.getStatus();

        repositoryMapper.updateEntity(repository, request);
        Repository saved = repositoryRepository.saveAndFlush(repository);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RepositoryServiceLogConstant.REPOSITORY_UPDATED,
                actor.getId(), repositoryId, organizationId, oldName, oldTicketUrlTemplate, oldStatus,
                saved.getName(), saved.getTicketUrlTemplate(), saved.getStatus());

        return repositoryMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public RepositoryResponse createRepository(User actor, UUID organizationId, RepositoryCreateRequest request) {
        // Skills keeps a remote in one normal form; the raw remote may carry a token, so only the normal form is used from here on.
        String normalizedRemoteUrl = RemoteUrlHelper.normalize(request.remoteUrl());
        // Refuse a remote Skills cannot read, before anything is added.
        repositoryValidator.ensureRemoteAccepted(organizationId, normalizedRemoteUrl);
        // Record who connects which remote to which organization.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RepositoryServiceLogConstant.CREATING_REPOSITORY, actor.getId(), normalizedRemoteUrl, organizationId);
        // Add the repository unless the organization has the remote already; of two simultaneous connects the second then answers 409 rather than a constraint error.
        int repositoriesAdded = repositoryRepository.insertIfAbsent(organizationId, RemoteUrlHelper.displayName(request.name(), normalizedRemoteUrl), normalizedRemoteUrl);
        // Read the repository back: either just added or already there, and rows are never deleted on their own.
        Repository repository = repositoryRepository.findByOrganizationIdAndRemoteUrl(organizationId, normalizedRemoteUrl).orElseThrow();
        // Refuse a remote the organization already has, active or archived, naming the repository and its status.
        repositoryValidator.ensureRemoteNotAlreadyConnected(actor, organizationId, repositoriesAdded, repository);
        // Record who connected which repository, for the audit trail.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RepositoryServiceLogConstant.REPOSITORY_CREATED, actor.getId(), repository.getId(), normalizedRemoteUrl, organizationId);
        return repositoryMapper.toResponse(repository);
    }

    @Override
    @Transactional
    public Repository connectRepository(UUID organizationId, String remoteUrl, String name) {
        // Skills keeps a remote in one normal form; the raw remote may carry a token, so only the normal form is used from here on.
        String normalizedRemoteUrl = RemoteUrlHelper.normalize(remoteUrl);
        // Refuse a remote Skills cannot read, before anything is added.
        repositoryValidator.ensureRemoteAccepted(organizationId, normalizedRemoteUrl);
        // Record which remote ingest reports for which organization.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RepositoryServiceLogConstant.CONNECTING_REPOSITORY, normalizedRemoteUrl, organizationId);
        // Add the repository unless the organization has the remote already; two simultaneous ingests of a new remote then add it once.
        int repositoriesAdded = repositoryRepository.insertIfAbsent(organizationId, RemoteUrlHelper.displayName(name, normalizedRemoteUrl), normalizedRemoteUrl);
        // Read the repository back: either just added or already there, and rows are never deleted on their own.
        Repository repository = repositoryRepository.findByOrganizationIdAndRemoteUrl(organizationId, normalizedRemoteUrl).orElseThrow();
        // Record a repository that ingest has just added, for the audit trail.
        recordARepositoryIngestAdded(repositoriesAdded, repository, normalizedRemoteUrl, organizationId);
        // Refuse ingest into an archived repository.
        repositoryValidator.ensureRepositoryNotArchived(organizationId, repository);
        // Ingest records into the repository, new or known.
        return repository;
    }

    /** Writes the audit line for a repository that ingest has just added. */
    private void recordARepositoryIngestAdded(int repositoriesAdded, Repository repository, String normalizedRemoteUrl, UUID organizationId) {
        // Only a repository ingest has just added gets an audit line; a known one is the normal case.
        if (repositoriesAdded > 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RepositoryServiceLogConstant.REPOSITORY_CONNECTED,
                    repository.getId(), normalizedRemoteUrl, organizationId);
        }
    }
}
