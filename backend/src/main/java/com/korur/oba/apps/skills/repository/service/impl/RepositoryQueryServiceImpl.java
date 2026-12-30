package com.korur.oba.apps.skills.repository.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.skills.repository.constant.RepositoryConstant;
import com.korur.oba.apps.skills.repository.constant.service.RepositoryServiceLogConstant;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.mapper.RepositoryMapper;
import com.korur.oba.apps.skills.repository.repository.RepositoryRepository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RepositoryQueryServiceImpl implements RepositoryQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(RepositoryQueryServiceImpl.class);

    private final RepositoryRepository repositoryRepository;
    private final RepositoryMapper repositoryMapper;
    private final LoggingService loggingService;

    @Override
    public List<RepositoryResponse> getRepositories(UUID organizationId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RepositoryServiceLogConstant.LISTING_REPOSITORIES, organizationId);

        return repositoryMapper.toResponses(
                repositoryRepository.findByOrganizationIdOrderByNameAscRemoteUrlAsc(organizationId));
    }

    @Override
    public RepositoryResponse getRepository(UUID organizationId, UUID repositoryId) {
        // Record what was asked, to explain a 404 on the repository page.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RepositoryServiceLogConstant.READING_REPOSITORY,
                repositoryId, organizationId);
        // A repository of another organization answers the same 404 as an unknown id.
        Repository repository = getEntityById(organizationId, repositoryId);
        // The page shows the repository in the same shape as the list.
        return repositoryMapper.toResponse(repository);
    }

    @Override
    public Repository getEntityById(UUID organizationId, UUID repositoryId) {
        // Looked up within the organization, so a repository of another organization answers the
        // same 404 as an unknown id.
        return repositoryRepository.findByIdAndOrganizationId(repositoryId, organizationId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE,
                    RepositoryServiceLogConstant.REPOSITORY_NOT_FOUND, repositoryId, organizationId);
            return new NotFoundException(ExceptionDomainSkillsError.NOT_RESOURCE_FOUND,
                    Map.of(RepositoryConstant.FIELD_REPOSITORY_ID, repositoryId.toString()));
        });
    }

    @Override
    public String getOwnerAndName(UUID organizationId, UUID repositoryId) {
        // Record what was asked, to trace a repository name the reviewer agent was shown or refused on.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RepositoryServiceLogConstant.NAMING_REPOSITORY,
                repositoryId, organizationId);
        // A repository of another organization answers the same 404 as an unknown id.
        String remoteUrl = getEntityById(organizationId, repositoryId).getRemoteUrl();
        // The stored remote is "host/owner/name" and GitHub names a repository without its host.
        String ownerAndName = remoteUrl.substring(remoteUrl.indexOf(RepositoryConstant.PATH_SEPARATOR) + 1);
        // Record the name given, to compare it with the reviewer agent's repository list.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RepositoryServiceLogConstant.REPOSITORY_NAMED,
                repositoryId, organizationId, ownerAndName);
        return ownerAndName;
    }

    @Override
    public List<Repository> getEntitiesByIds(UUID organizationId, Collection<UUID> repositoryIds) {
        // The organization's repositories among the ids; an id of another organization stays unknown.
        return findRepositoriesOfTheOrganization(organizationId, repositoryIds);
    }

    private List<Repository> findRepositoriesOfTheOrganization(UUID organizationId, Collection<UUID> repositoryIds) {
        // Without ids there is nothing to read, so no query runs.
        if (repositoryIds.isEmpty()) {
            return List.of();
        }
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RepositoryServiceLogConstant.LOADING_REPOSITORIES,
                repositoryIds.size(), organizationId);
        // Only the organization's own rows are read, so an id of another organization stays unknown.
        return repositoryRepository.findByOrganizationIdAndIdIn(organizationId, repositoryIds);
    }
}
