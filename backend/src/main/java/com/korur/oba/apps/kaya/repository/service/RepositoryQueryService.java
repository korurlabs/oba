package com.korur.oba.apps.kaya.repository.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.entity.Repository;

/**
 * Reads the repositories of an organization. Other domains use it to resolve a repository id,
 * never the repository table itself.
 *
 * Reads {@link Repository}; calls no other domain. Called by
 * {@link com.korur.oba.apps.kaya.repository.controller.RepositoryController}, the other services of
 * this domain, and the release, project, delivery, plan and session domains, for example
 * {@link com.korur.oba.apps.kaya.release.service.ReleaseService} and
 * {@link com.korur.oba.apps.kaya.session.service.SessionQueryService}.
 */
public interface RepositoryQueryService {

    /**
     * Lists every repository of the organization, ARCHIVED ones included, ordered by name.
     *
     * @param organizationId the organization of the request
     * @return the repositories
     */
    List<RepositoryResponse> getRepositories(UUID organizationId);

    /**
     * Reads one repository of the organization, in the same shape {@link #getRepositories} lists it, for the
     * repository page.
     *
     * @param organizationId the organization of the request
     * @param repositoryId   the repository
     * @return the repository, ARCHIVED or not
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when the
     *         organization has no such repository, as {@link #getEntityById} answers
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    RepositoryResponse getRepository(UUID organizationId, UUID repositoryId);

    /**
     * Loads a repository of the organization.
     *
     * @param organizationId the organization of the request
     * @param repositoryId   the repository
     * @return the repository
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when the
     *         organization has no such repository; a repository of another organization answers the
     *         same, so its existence is not revealed
     */
    Repository getEntityById(UUID organizationId, UUID repositoryId);

    /**
     * Loads the repositories of the organization among the given ids, ARCHIVED ones included, so a list
     * reads the names of the repositories on its page in one query.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param repositoryIds  the repository ids; may be empty
     * @return the repositories found, in no particular order; an id of another organization or an
     *         unknown id is left out, and no ids ask nothing
     */
    List<Repository> getEntitiesByIds(UUID organizationId, Collection<UUID> repositoryIds);
}
