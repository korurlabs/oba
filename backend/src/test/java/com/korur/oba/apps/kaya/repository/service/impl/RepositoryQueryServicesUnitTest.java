package com.korur.oba.apps.kaya.repository.service.impl;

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
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.entity.Repository;
import com.korur.oba.apps.kaya.repository.enums.RepositoryStatus;
import com.korur.oba.apps.kaya.repository.mapper.RepositoryMapper;
import com.korur.oba.apps.kaya.repository.mock_data.RepositoryMocks;
import com.korur.oba.apps.kaya.repository.repository.RepositoryRepository;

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

        assertEquals("KAY_NF_001", exception.getErrorCode());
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
            List<Repository> result = repositoryQuery.getEntitiesByIds(organizationId, repositoryIds);

            // Assert: the repository is returned.
            assertEquals(List.of(repository), result);
        }

        @Test
        @DisplayName("No ids read no repositories")
        void noIds_readNoRepositories() {
            // Act: an empty page asks for no repositories.
            List<Repository> result = repositoryQuery.getEntitiesByIds(organizationId, Set.of());

            // Assert: nothing is read or returned.
            assertTrue(result.isEmpty());
            verifyNoInteractions(repositoryRepository);
        }
    }

    @Nested
    @DisplayName("getRepository")
    class GetRepository {

        @Test
        @DisplayName("answers the repository of the organization in the shape of the list")
        void foundInOrganization_returnsResponse() {
            // Arrange
            when(repositoryRepository.findByIdAndOrganizationId(repository.getId(), organizationId))
                    .thenReturn(Optional.of(repository));

            // Act
            RepositoryResponse result = repositoryQuery.getRepository(organizationId, repository.getId());

            // Assert
            assertEquals(repository.getId(), result.id());
            assertEquals("github.com/o/r", result.remoteUrl());
            assertEquals(RepositoryStatus.ACTIVE, result.status());
        }

        @Test
        @DisplayName("answers KAY_NF_001 with repositoryId for an id outside the organization")
        void notInOrganization_throwsNotFound() {
            // Arrange
            UUID id = UUID.randomUUID();
            when(repositoryRepository.findByIdAndOrganizationId(id, organizationId)).thenReturn(Optional.empty());

            // Act
            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> repositoryQuery.getRepository(organizationId, id));

            // Assert
            assertEquals("KAY_NF_001", exception.getErrorCode());
            assertEquals(id.toString(), exception.getErrorValues().get("repositoryId"));
        }
    }
}
