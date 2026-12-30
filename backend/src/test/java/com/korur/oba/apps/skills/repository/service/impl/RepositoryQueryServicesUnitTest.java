package com.korur.oba.apps.skills.repository.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 2. Third-party
import org.mapstruct.factory.Mappers;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.repository.mapper.RepositoryMapper;
import com.korur.oba.apps.skills.repository.mock_data.RepositoryMocks;
import com.korur.oba.apps.skills.repository.repository.RepositoryRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RepositoryQueryServicesUnitTest {

    @Mock
    private RepositoryRepository repositoryRepository;
    @Mock
    private LoggingService loggingService;

    private RepositoryQueryServiceImpl repositoryQuery;
    private UUID organizationId;
    private Repository repository;

    @BeforeEach
    void setUp() {
        repositoryQuery = new RepositoryQueryServiceImpl(repositoryRepository,
                Mappers.getMapper(RepositoryMapper.class), loggingService);
        organizationId = UUID.randomUUID();
        repository = RepositoryMocks.repository(organizationId, "github.com/o/r", RepositoryStatus.ACTIVE);
    }

    @Test
    void getRepositories_returnsResponsesInRepositoryOrder() {
        when(repositoryRepository.findByOrganizationIdOrderByNameAscRemoteUrlAsc(organizationId))
                .thenReturn(List.of(repository));

        List<RepositoryResponse> result = repositoryQuery.getRepositories(organizationId);

        assertEquals(1, result.size());
        assertEquals(repository.getId(), result.get(0).id());
    }

    @Test
    void getEntityById_foundInOrganization_returnsEntity() {
        when(repositoryRepository.findByIdAndOrganizationId(repository.getId(), organizationId))
                .thenReturn(Optional.of(repository));

        assertSame(repository, repositoryQuery.getEntityById(organizationId, repository.getId()));
    }

    @Test
    void getEntityById_notInOrganization_throwsNotFoundWithRepositoryId() {
        UUID id = UUID.randomUUID();
        when(repositoryRepository.findByIdAndOrganizationId(id, organizationId)).thenReturn(Optional.empty());

        NotFoundException exception = assertThrows(NotFoundException.class,
                () -> repositoryQuery.getEntityById(organizationId, id));

        assertEquals("SKL_NF_001", exception.getErrorCode());
        assertEquals(id.toString(), exception.getErrorValues().get("repositoryId"));
    }

    @Nested
    @DisplayName("Reading the repositories of a page by their ids")
    class GetEntitiesByIds {

        @Test
        @DisplayName("The repositories of the organization among the ids are read in one query")
        void idsOfTheOrganization_areReadInOneQuery() {
            // Arrange: one repository of the organization is asked for.
            Set<UUID> repositoryIds = Set.of(repository.getId());
            when(repositoryRepository.findByOrganizationIdAndIdIn(organizationId, repositoryIds))
                    .thenReturn(List.of(repository));

            // Act: the repositories are read.
            List<Repository> repositories = repositoryQuery.getEntitiesByIds(organizationId, repositoryIds);

            // Assert: the repository is returned.
            assertEquals(List.of(repository), repositories);
        }

        @Test
        @DisplayName("A page without repositories reads none")
        void noIds_readNoRepositories() {
            // Act: an empty page asks for no repositories.
            List<Repository> repositories = repositoryQuery.getEntitiesByIds(organizationId, Set.of());

            // Assert: nothing is read or returned.
            assertTrue(repositories.isEmpty());
            verifyNoInteractions(repositoryRepository);
        }
    }

    @Nested
    @DisplayName("Naming a repository of the organization as GitHub does")
    class GetOwnerAndName {

        @Test
        @DisplayName("A repository of the organization is named owner/name, without the host of its stored remote")
        void repositoryOfTheOrganization_isNamedWithoutItsHost() {
            // Arrange: the organization has the repository stored as github.com/korurlabs/oba.
            Repository oba = RepositoryMocks.repository(organizationId, "github.com/korurlabs/oba",
                    RepositoryStatus.ACTIVE);
            when(repositoryRepository.findByIdAndOrganizationId(oba.getId(), organizationId))
                    .thenReturn(Optional.of(oba));

            // Act: the repository is named.
            String ownerAndName = repositoryQuery.getOwnerAndName(organizationId, oba.getId());

            // Assert: GitHub's name of it, owner and name without the host.
            assertEquals("korurlabs/oba", ownerAndName);
        }

        @Test
        @DisplayName("A repository outside the organization answers SKL_NF_001 naming the repository id, as an "
                + "unknown id does")
        void repositoryOutsideTheOrganization_answersNotFound() {
            // Arrange: the organization has no repository of that id; it may belong to another organization.
            UUID id = UUID.randomUUID();
            when(repositoryRepository.findByIdAndOrganizationId(id, organizationId)).thenReturn(Optional.empty());

            // Act: the repository is named within the organization.
            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> repositoryQuery.getOwnerAndName(organizationId, id));

            // Assert: the refusal names the code and the repository id, so the repository's existence is not revealed.
            assertEquals("SKL_NF_001", exception.getErrorCode());
            assertEquals(id.toString(), exception.getErrorValues().get("repositoryId"));
        }
    }

    @Nested
    @DisplayName("Reading one repository of the organization for the repository page")
    class GetRepository {

        @Test
        @DisplayName("A repository of the organization is answered in the shape of the list")
        void repositoryOfTheOrganization_isAnsweredLikeTheList() {
            // Arrange: the organization has the repository.
            when(repositoryRepository.findByIdAndOrganizationId(repository.getId(), organizationId))
                    .thenReturn(Optional.of(repository));

            // Act: the repository page asks for it.
            RepositoryResponse repositoryResponse = repositoryQuery.getRepository(organizationId, repository.getId());

            // Assert: the response carries the repository's id, remote and status.
            assertEquals(repository.getId(), repositoryResponse.id());
            assertEquals("github.com/o/r", repositoryResponse.remoteUrl());
            assertEquals(RepositoryStatus.ACTIVE, repositoryResponse.status());
        }

        @Test
        @DisplayName("An id outside the organization answers SKL_NF_001 naming the repository id")
        void repositoryOutsideTheOrganization_answersNotFound() {
            // Arrange: the organization has no repository of that id.
            UUID id = UUID.randomUUID();
            when(repositoryRepository.findByIdAndOrganizationId(id, organizationId)).thenReturn(Optional.empty());

            // Act: the repository page asks for it.
            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> repositoryQuery.getRepository(organizationId, id));

            // Assert: the refusal names the code and the repository id.
            assertEquals("SKL_NF_001", exception.getErrorCode());
            assertEquals(id.toString(), exception.getErrorValues().get("repositoryId"));
        }
    }
}
