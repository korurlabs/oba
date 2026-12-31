package com.korur.oba.apps.skills.repository.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.entity.Repository;

/**
 * Reads the repositories of an organization. Other domains use it to resolve a repository id,
 * never the repository table itself.
 *
 * Reads {@link Repository}; calls no other domain. Called by
 * {@link com.korur.oba.apps.skills.repository.controller.RepositoryController}, the other services of
 * this domain, and the release, project, delivery, plan and session domains, for example
 * {@link com.korur.oba.apps.skills.release.service.ReleaseService} and
 * {@link com.korur.oba.apps.skills.session.service.SessionQueryService}.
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
     * Purpose:
     * Reads one repository of the organization, in the same shape {@link #getRepositories} lists it.
     *
     * Bigger picture:
     * Serves the repository page through {@link com.korur.oba.apps.skills.repository.controller.RepositoryController}.
     * An ARCHIVED repository is answered too, as the list shows it.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param repositoryId   the repository
     * @return the repository, ARCHIVED or not
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when the
     *         organization has no such repository, as {@link #getEntityById} answers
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
     * Purpose:
     * Names a repository of the organization the way GitHub does, as "owner/name". A repository is stored by its
     * remote, "host/owner/name" in lower case, and GitHub names it without the host.
     *
     * Bigger picture:
     * The reviewer agent reviews pull requests of the repositories on its list, which names them as GitHub does.
     * The plan domain reads this name to check a plan's repository against that list and to show it to the
     * reviewer agent, for example through
     * {@link com.korur.oba.apps.skills.plan.mapper.PlanMapper#toAgentPlanReviewResponse}, so the host is stripped in
     * this one place.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the request
     * @param repositoryId   the repository
     * @return the repository as "owner/name", in the lower case it is stored in
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when the
     *         organization has no such repository, as {@link #getEntityById} answers
     */
    String getOwnerAndName(UUID organizationId, UUID repositoryId);

    /**
     * Purpose:
     * Loads the repositories of the organization among the given ids, ARCHIVED ones included, in one query.
     *
     * Bigger picture:
     * A list of another domain, such as the session wall, the plans or the lessons, names the repositories on its
     * page without one query per row. An archived repository keeps its name on the rows that refer to it.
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
