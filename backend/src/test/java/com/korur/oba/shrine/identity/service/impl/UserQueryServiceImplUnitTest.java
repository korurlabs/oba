package com.korur.oba.shrine.identity.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.shrine.identity.dto.UserQueryRequest;
import com.korur.oba.shrine.identity.dto.response.UserListResponse;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.exception.ExceptionDomainIdentityError;
import com.korur.oba.shrine.identity.mapper.UserMapper;
import com.korur.oba.shrine.identity.repository.UserRepository;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class UserQueryServiceImplUnitTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private UserMapper userMapper;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Spy
    private SortResolver sortResolver = new SortResolver(new LoggingService());

    @InjectMocks
    private UserQueryServiceImpl userQueryService;

    private static User user() {
        User user = User.builder().email("user@example.com").build();
        user.setId(UUID.randomUUID());
        return user;
    }

    @Nested
    class GetAllUsers {

        @Test
        void callerWithColleagues_readsColleagueSetOfCaller() {
            UUID callerId = UUID.randomUUID();
            User colleague = user();
            UserListResponse response = org.mockito.Mockito.mock(UserListResponse.class);
            when(organizationMemberQueryService.getColleagueUserIds(callerId))
                    .thenReturn(Set.of(callerId, colleague.getId()));
            when(userRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(colleague)));
            when(userMapper.toListResponse(colleague)).thenReturn(response);

            Page<UserListResponse> result = userQueryService.getAllUsers(callerId, new UserQueryRequest());

            assertEquals(1, result.getTotalElements());
            assertEquals(response, result.getContent().get(0));
            verify(organizationMemberQueryService).getColleagueUserIds(callerId);
            verify(userRepository).findAll(any(Specification.class), any(Pageable.class));
        }

        @Test
        void emptyColleagueSet_stillQueriesWithRestrictedSpecification() {
            UUID callerId = UUID.randomUUID();
            when(organizationMemberQueryService.getColleagueUserIds(callerId)).thenReturn(Set.of());
            when(userRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of()));

            Page<UserListResponse> result = userQueryService.getAllUsers(callerId, new UserQueryRequest());

            assertEquals(0, result.getTotalElements());
        }
    }

    @Nested
    @DisplayName("Finding the user with an id")
    class GetUserEntityById {

        @Test
        @DisplayName("A live user is found")
        void liveUser_isFound() {
            // Arrange: a user who is still on the platform.
            User livePerson = user();
            when(userRepository.findById(livePerson.getId())).thenReturn(Optional.of(livePerson));

            // Act
            User foundPerson = userQueryService.getUserEntityById(livePerson.getId());

            // Assert
            assertThat(foundPerson).isSameAs(livePerson);
        }

        @Test
        @DisplayName("A deleted user that an earlier lookup left in the transaction is not found, as an unknown id is not")
        void deletedUserFromAnEarlierLookup_isNotFound() {
            // Arrange: a lookup of people including those who left put a deleted user in the transaction, and
            // findById hands that copy back.
            User deletedPerson = user();
            deletedPerson.setDeleted(true);
            when(userRepository.findById(deletedPerson.getId())).thenReturn(Optional.of(deletedPerson));

            // Act
            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> userQueryService.getUserEntityById(deletedPerson.getId()));

            // Assert: the same error an unknown id gets.
            assertEquals(ExceptionDomainIdentityError.NOT_USER_FOUND.getCode(), exception.getErrorCode());
        }

        @Test
        @DisplayName("An unknown id is not found")
        void unknownId_isNotFound() {
            // Arrange: no user has the id.
            UUID unknownId = UUID.randomUUID();
            when(userRepository.findById(unknownId)).thenReturn(Optional.empty());

            // Act
            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> userQueryService.getUserEntityById(unknownId));

            // Assert
            assertEquals(ExceptionDomainIdentityError.NOT_USER_FOUND.getCode(), exception.getErrorCode());
        }
    }

    @Nested
    class FindUserByKeycloakId {

        @Test
        void knownKeycloakId_returnsTheUserFromOneRepositoryLookup() {
            // Arrange
            String keycloakId = UUID.randomUUID().toString();
            User user = User.builder().keycloakId(keycloakId).build();
            user.setId(UUID.randomUUID());
            when(userRepository.findByKeycloakId(keycloakId)).thenReturn(Optional.of(user));

            // Act
            Optional<User> result = userQueryService.findUserByKeycloakId(keycloakId);

            // Assert
            assertThat(result).containsSame(user);
            verify(userRepository).findByKeycloakId(keycloakId);
            verifyNoMoreInteractions(userRepository);
            verifyNoInteractions(userMapper);
        }

        @Test
        void unknownKeycloakId_returnsEmpty() {
            // Arrange
            String keycloakId = UUID.randomUUID().toString();
            when(userRepository.findByKeycloakId(keycloakId)).thenReturn(Optional.empty());

            // Act
            Optional<User> result = userQueryService.findUserByKeycloakId(keycloakId);

            // Assert
            assertThat(result).isEmpty();
        }
    }

    @Nested
    class LockUserForKeyShare {

        @Test
        void knownUser_takesTheKeyShareLockOnly() {
            UUID userId = UUID.randomUUID();
            when(userRepository.lockForKeyShare(userId)).thenReturn(Optional.of(userId));

            userQueryService.lockUserForKeyShare(userId);

            verify(userRepository).lockForKeyShare(userId);
            verifyNoMoreInteractions(userRepository);
        }

        @Test
        void unknownUser_throwsNotFound() {
            UUID userId = UUID.randomUUID();
            when(userRepository.lockForKeyShare(userId)).thenReturn(Optional.empty());

            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> userQueryService.lockUserForKeyShare(userId));

            assertEquals(ExceptionDomainIdentityError.NOT_USER_FOUND.getCode(), exception.getErrorCode());
        }
    }

    @Nested
    @DisplayName("Finding people by id for history, including people who left")
    class GetUserEntitiesByIdsIncludingDeleted {

        @Test
        @DisplayName("A deleted and a live person are both found in one lookup of the organization that includes deleted rows")
        void deletedAndLivePeople_areBothFound() {
            // Arrange: in one organization, one person left the platform and the other is still there.
            UUID organizationId = UUID.randomUUID();
            User deletedPerson = user();
            deletedPerson.setDeleted(true);
            User livePerson = user();
            List<UUID> ids = List.of(deletedPerson.getId(), livePerson.getId());
            when(userRepository.findAllByIdInOrganizationIncludingDeleted(organizationId, ids))
                    .thenReturn(List.of(deletedPerson, livePerson));

            // Act
            List<User> people = userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, ids);

            // Assert: both come back through the lookup scoped to the organization, and the lookup that
            // hides deleted rows is never used.
            assertThat(people).containsExactly(deletedPerson, livePerson);
            verify(userRepository).findAllByIdInOrganizationIncludingDeleted(organizationId, ids);
            verifyNoMoreInteractions(userRepository);
        }

        @Test
        @DisplayName("No ids find nobody without a query")
        void noIds_findNobodyWithoutAQuery() {
            // Arrange: nothing to look up.
            List<UUID> ids = List.of();

            // Act
            List<User> people = userQueryService.getUserEntitiesByIdsIncludingDeleted(UUID.randomUUID(), ids);

            // Assert
            assertThat(people).isEmpty();
            verifyNoInteractions(userRepository);
        }
    }
}
