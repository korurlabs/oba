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
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.repository.dto.request.RepositoryCreateRequest;
import com.korur.oba.apps.skills.repository.dto.request.RepositoryUpdateRequest;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.repository.mapper.RepositoryMapper;
import com.korur.oba.apps.skills.repository.mock_data.RepositoryMocks;
import com.korur.oba.apps.skills.repository.repository.RepositoryRepository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.repository.validator.RepositoryValidator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RepositoryServiceImplUnitTest {

    private static final String REMOTE = "github.com/senseylabs/village";

    @Mock
    private RepositoryRepository repositoryRepository;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private RepositoryValidator repositoryValidator;
    @Mock
    private LoggingService loggingService;

    private RepositoryServiceImpl service;
    private UUID organizationId;

    @BeforeEach
    void setUp() {
        service = new RepositoryServiceImpl(repositoryRepository, repositoryQueryService, Mappers.getMapper(RepositoryMapper.class), repositoryValidator, loggingService);
        organizationId = UUID.randomUUID();
    }

    @Nested
    class UpdateRepository {

        @Test
        void changedFields_areSavedAndReturned() {
            User actor = User.builder().id(UUID.randomUUID()).build();
            Repository repository = RepositoryMocks.repository(organizationId, REMOTE, RepositoryStatus.ACTIVE);
            when(repositoryQueryService.getEntityById(organizationId, repository.getId())).thenReturn(repository);
            when(repositoryRepository.saveAndFlush(repository)).thenReturn(repository);

            RepositoryResponse result = service.updateRepository(actor, organizationId, repository.getId(),
                    new RepositoryUpdateRequest(" Skills ", "https://k.io/{key}", RepositoryStatus.ARCHIVED));

            assertEquals("Skills", result.name());
            assertEquals("https://k.io/{key}", result.ticketUrlTemplate());
            assertEquals(RepositoryStatus.ARCHIVED, result.status());
            verify(repositoryRepository).saveAndFlush(repository);
        }

        @Test
        void emptyTemplate_removesIt() {
            User actor = User.builder().id(UUID.randomUUID()).build();
            Repository repository = RepositoryMocks.repository(organizationId, REMOTE, RepositoryStatus.ACTIVE);
            repository.setTicketUrlTemplate("https://k.io/{key}");
            when(repositoryQueryService.getEntityById(organizationId, repository.getId())).thenReturn(repository);
            when(repositoryRepository.saveAndFlush(repository)).thenReturn(repository);

            RepositoryResponse result = service.updateRepository(actor, organizationId, repository.getId(),
                    new RepositoryUpdateRequest(null, "", null));

            assertNull(result.ticketUrlTemplate());
            assertEquals("Village", result.name());
        }
    }

    @Nested
    @DisplayName("Finding or adding the repository ingest records into")
    class ConnectRepository {

        @Test
        @DisplayName("A new remote is added in its normal form under the given name, trimmed, and ingest records into it")
        void newRemote_isAddedAndIngestRecordsIntoIt() {
            // Arrange: the organization does not have the remote yet, so it is added.
            Repository repository = RepositoryMocks.repository(organizationId, REMOTE, RepositoryStatus.ACTIVE);
            when(repositoryRepository.insertIfAbsent(organizationId, "Village", REMOTE)).thenReturn(1);
            when(repositoryRepository.findByOrganizationIdAndRemoteUrl(organizationId, REMOTE)).thenReturn(Optional.of(repository));

            // Act: ingest reports an SSH remote with a padded name.
            Repository ingestRepository = service.connectRepository(organizationId, "git@GitHub.com:senseylabs/Village.git", " Village ");

            // Assert: the repository is added under the trimmed name and the normal form, and ingest records into it.
            assertSame(repository, ingestRepository);
            verify(repositoryRepository).insertIfAbsent(organizationId, "Village", REMOTE);
        }

        @Test
        @DisplayName("A remote the organization already has is not added again, and ingest records into the stored repository")
        void knownRemote_ingestRecordsIntoTheStoredRepository() {
            // Arrange: the organization already has the remote, so nothing is added.
            Repository repository = RepositoryMocks.repository(organizationId, REMOTE, RepositoryStatus.ACTIVE);
            when(repositoryRepository.insertIfAbsent(any(), anyString(), anyString())).thenReturn(0);
            when(repositoryRepository.findByOrganizationIdAndRemoteUrl(organizationId, REMOTE)).thenReturn(Optional.of(repository));

            // Act: ingest reports the remote.
            Repository ingestRepository = service.connectRepository(organizationId, "https://github.com/senseylabs/village", null);

            // Assert: ingest records into the stored repository.
            assertSame(repository, ingestRepository);
        }

        @Test
        @DisplayName("Ingest into an archived repository is refused")
        void archivedRepository_ingestIsRefused() {
            // Arrange
            // The organization has the remote as an archived repository.
            Repository repository = RepositoryMocks.repository(organizationId, REMOTE, RepositoryStatus.ARCHIVED);
            when(repositoryRepository.insertIfAbsent(any(), anyString(), anyString())).thenReturn(0);
            when(repositoryRepository.findByOrganizationIdAndRemoteUrl(organizationId, REMOTE)).thenReturn(Optional.of(repository));
            // An archived repository takes no ingest.
            ValidationException archived = new ValidationException(ExceptionDomainSkillsError.VAL_REPOSITORY_ARCHIVED);
            doThrow(archived).when(repositoryValidator).ensureRepositoryNotArchived(organizationId, repository);

            // Act: ingest reports the remote.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> service.connectRepository(organizationId, "https://github.com/senseylabs/village", null));

            // Assert: ingest gets the refusal.
            assertSame(archived, refusal);
        }

        @Test
        @DisplayName("A remote Skills cannot read is refused before anything is added")
        void unreadableRemote_isRefusedBeforeAnythingIsAdded() {
            // Arrange: the remote has no normal form, so it is refused.
            BadRequestException unreadable = new BadRequestException(ExceptionApiError.BAD_REQUEST);
            doThrow(unreadable).when(repositoryValidator).ensureRemoteAccepted(organizationId, null);

            // Act: ingest reports a remote with a token and only one path part.
            BadRequestException refusal = assertThrows(BadRequestException.class,
                    () -> service.connectRepository(organizationId, "https://tok3n@github.com/only-one", null));

            // Assert: ingest gets the refusal, and nothing is added.
            assertSame(unreadable, refusal);
            verify(repositoryRepository, never()).insertIfAbsent(any(), anyString(), anyString());
        }
    }

    @Nested
    @DisplayName("Connecting a repository by its remote")
    class CreateRepository {

        private final User actor = User.builder().id(UUID.randomUUID()).build();

        @Test
        @DisplayName("A new remote is added in its normal form under the given name, trimmed")
        void newRemote_isAddedInItsNormalFormUnderTheGivenName() {
            // Arrange: the organization does not have the remote yet, so it is added.
            Repository repository = RepositoryMocks.repository(organizationId, REMOTE, RepositoryStatus.ACTIVE);
            when(repositoryRepository.insertIfAbsent(organizationId, "Village", REMOTE)).thenReturn(1);
            when(repositoryRepository.findByOrganizationIdAndRemoteUrl(organizationId, REMOTE)).thenReturn(Optional.of(repository));

            // Act: the owner connects an SSH remote with a padded name.
            RepositoryResponse connectedRepository = service.createRepository(actor, organizationId,
                    new RepositoryCreateRequest("git@GitHub.com:senseylabs/Village.git", " Village ", null));

            // Assert: the repository is added under the trimmed name and the normal form, and comes back ACTIVE.
            assertEquals(repository.getId(), connectedRepository.id());
            assertEquals(REMOTE, connectedRepository.remoteUrl());
            assertEquals(RepositoryStatus.ACTIVE, connectedRepository.status());
            verify(repositoryRepository).insertIfAbsent(organizationId, "Village", REMOTE);
        }

        @Test
        @DisplayName("Without a name, the repository is named after the last part of its remote")
        void noName_takesTheLastPartOfTheRemote() {
            // Arrange: the organization does not have the remote yet, so it is added.
            Repository repository = RepositoryMocks.repository(organizationId, REMOTE, RepositoryStatus.ACTIVE);
            when(repositoryRepository.insertIfAbsent(organizationId, "village", REMOTE)).thenReturn(1);
            when(repositoryRepository.findByOrganizationIdAndRemoteUrl(organizationId, REMOTE)).thenReturn(Optional.of(repository));

            // Act: the owner connects the remote without a name.
            service.createRepository(actor, organizationId, new RepositoryCreateRequest("https://github.com/senseylabs/village", null, null));

            // Assert: the repository is added under the last part of its remote.
            verify(repositoryRepository).insertIfAbsent(organizationId, "village", REMOTE);
        }

        @Test
        @DisplayName("A remote the organization already has is refused")
        void remoteAlreadyConnected_isRefused() {
            // Arrange
            // The organization already has the remote, so nothing is added.
            Repository repository = RepositoryMocks.repository(organizationId, REMOTE, RepositoryStatus.ACTIVE);
            when(repositoryRepository.insertIfAbsent(any(), anyString(), anyString())).thenReturn(0);
            when(repositoryRepository.findByOrganizationIdAndRemoteUrl(organizationId, REMOTE)).thenReturn(Optional.of(repository));
            // A remote added by nobody is one the organization already had.
            ConflictException alreadyConnected = new ConflictException(ExceptionDomainSkillsError.VAL_REPOSITORY_EXISTS);
            doThrow(alreadyConnected).when(repositoryValidator).ensureRemoteNotAlreadyConnected(actor, organizationId, 0, repository);

            // Act: the owner connects the same remote again.
            ConflictException refusal = assertThrows(ConflictException.class, () -> service.createRepository(actor,
                    organizationId, new RepositoryCreateRequest("https://github.com/senseylabs/village", null, null)));

            // Assert: the owner gets the refusal.
            assertSame(alreadyConnected, refusal);
        }

        @Test
        @DisplayName("A remote Skills cannot read is refused before anything is added")
        void unreadableRemote_isRefusedBeforeAnythingIsAdded() {
            // Arrange: the remote has no normal form, so it is refused.
            BadRequestException unreadable = new BadRequestException(ExceptionApiError.BAD_REQUEST);
            doThrow(unreadable).when(repositoryValidator).ensureRemoteAccepted(organizationId, null);

            // Act: the owner connects a remote with a token and only one path part.
            BadRequestException refusal = assertThrows(BadRequestException.class, () -> service.createRepository(actor,
                    organizationId, new RepositoryCreateRequest("https://tok3n@github.com/only-one", null, null)));

            // Assert: the owner gets the refusal, and nothing is added.
            assertSame(unreadable, refusal);
            verify(repositoryRepository, never()).insertIfAbsent(any(), anyString(), anyString());
        }
    }
}
