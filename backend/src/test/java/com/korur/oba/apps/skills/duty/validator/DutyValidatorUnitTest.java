package com.korur.oba.apps.skills.duty.validator;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.duty.dto.request.DutyUpdateRequest;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.repository.DutyRepository;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.repository.validator.RepositoryValidator;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Proves the checks of the duty domain.
 *
 * Bigger picture:
 * Every read and write of a duty goes through these checks, so a refusal answers the same everywhere.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-29
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Duty rules")
class DutyValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID dutyId = UUID.randomUUID();
    private final UUID agentUserId = UUID.randomUUID();
    private final UUID namedUserId = UUID.randomUUID();
    private final UUID repositoryId = UUID.randomUUID();

    @Mock
    private DutyRepository dutyRepository;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private AgentValidator agentValidator;

    @Mock
    private AppAccessValidator appAccessValidator;

    @Mock
    private RepositoryQueryService repositoryQueryService;

    @Mock
    private RepositoryValidator repositoryValidator;

    // Takes the refusal logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private DutyValidator dutyValidator;

    // The user is an active person of the organization.
    private void anActivePersonOfTheOrganization(UUID userId) {
        OrganizationMember member = new OrganizationMember();
        when(organizationMemberQueryService.findMember(organizationId, userId)).thenReturn(Optional.of(member));
        when(agentValidator.isActivePersonMember(member)).thenReturn(true);
    }

    // The access check refuses the user, who has no access to Skills.
    private ValidationException aRefusalOfSkillsAccess(UUID userId) {
        ValidationException refusal = new ValidationException(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS);
        doThrow(refusal).when(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.SKILLS, List.of(userId));
        return refusal;
    }

    @Nested
    @DisplayName("Looking up one duty of the organization")
    class EnsureDutyExists {

        @Test
        @DisplayName("A duty of the organization is returned as stored")
        void dutyOfTheOrganization_isReturned() {
            // Arrange: the organization owns the duty.
            Duty storedDuty = Duty.builder().id(dutyId).organizationId(organizationId).build();
            when(dutyRepository.findByIdAndOrganizationId(dutyId, organizationId)).thenReturn(Optional.of(storedDuty));

            // Act: the duty is looked up.
            Duty foundDuty = dutyValidator.ensureDutyExists(organizationId, dutyId);

            // Assert: the stored duty comes back.
            assertThat(foundDuty).isSameAs(storedDuty);
        }

        @Test
        @DisplayName("A duty the organization does not have is refused as not found, without details")
        void noSuchDuty_isRefusedAsNotFound() {
            // Arrange: the organization has no duty with the id.
            when(dutyRepository.findByIdAndOrganizationId(dutyId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the duty's own code and echoes nothing.
            assertThatThrownBy(() -> dutyValidator.ensureDutyExists(organizationId, dutyId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("SKL_DTY_001");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }
    }

    @Nested
    @DisplayName("Looking up one duty of the organization to start or stop it")
    class EnsureDutyExistsForUpdate {

        @Test
        @DisplayName("A duty of the organization is returned as read under the lock")
        void dutyOfTheOrganization_isReturnedLocked() {
            // Arrange: the locking read finds the duty of the organization.
            Duty lockedDuty = Duty.builder().id(dutyId).organizationId(organizationId).build();
            when(dutyRepository.findByIdAndOrganizationIdForUpdate(dutyId, organizationId))
                    .thenReturn(Optional.of(lockedDuty));

            // Act: the duty is looked up.
            Duty foundDuty = dutyValidator.ensureDutyExistsForUpdate(organizationId, dutyId);

            // Assert: the locked duty comes back.
            assertThat(foundDuty).isSameAs(lockedDuty);
        }

        @Test
        @DisplayName("A duty the organization does not have is refused as not found, without details")
        void noSuchDuty_isRefusedAsNotFound() {
            // Arrange: the organization has no duty with the id.
            when(dutyRepository.findByIdAndOrganizationIdForUpdate(dutyId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the duty's own code and echoes nothing.
            assertThatThrownBy(() -> dutyValidator.ensureDutyExistsForUpdate(organizationId, dutyId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("SKL_DTY_001");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }
    }

    @Nested
    @DisplayName("Checking which version a change is based on")
    class EnsureVersion {

        private final Duty storedDuty = Duty.builder().id(dutyId).version(3L).build();

        @Test
        @DisplayName("A change based on the stored version passes")
        void storedVersion_passes() {
            // Act and Assert: the version the client read is still the stored one.
            assertThatCode(() -> dutyValidator.ensureVersion(storedDuty, 3L)).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(longs = {2L, 4L})
        @DisplayName("A change based on an older or a newer version is refused, without details")
        void otherVersion_isRefusedAsOutdated(long version) {
            // Act and Assert: the change conflicts with the stored duty, and the answer echoes nothing.
            assertThatThrownBy(() -> dutyValidator.ensureVersion(storedDuty, version))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("SKL_DTY_002");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
        }
    }

    @Nested
    @DisplayName("Checking the agent of a duty")
    class EnsureAgentUsable {

        @Test
        @DisplayName("An active agent with access to Skills may do the runs")
        void activeAgentWithAccess_passes() {
            // Arrange: the organization has the agent, and the access check refuses nobody.
            when(userQueryService.findAgent(organizationId, agentUserId))
                    .thenReturn(Optional.of(User.builder().status(UserStatus.ACTIVE).build()));

            // Act and Assert: the agent is accepted, after a check of its access to Skills.
            assertThatCode(() -> dutyValidator.ensureAgentUsable(organizationId, agentUserId)).doesNotThrowAnyException();
            verify(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.SKILLS, List.of(agentUserId));
        }

        @Test
        @DisplayName("An id that is no agent of the organization is refused, without details")
        void noSuchAgent_isRefusedWithoutAnAccessCheck() {
            // Arrange: the organization has no agent with the id.
            when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.empty());

            // Act and Assert: the agent is refused, the answer echoes nothing, and access is not looked up.
            assertThatThrownBy(() -> dutyValidator.ensureAgentUsable(organizationId, agentUserId))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("SKL_DTY_003");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
            verifyNoInteractions(appAccessValidator);
        }

        @ParameterizedTest
        @EnumSource(value = UserStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "ACTIVE")
        @DisplayName("An agent that is disabled or not active yet is refused like an unknown one")
        void agentNotActive_isRefusedWithoutAnAccessCheck(UserStatus status) {
            // Arrange: the organization has the agent, but it is not active.
            when(userQueryService.findAgent(organizationId, agentUserId))
                    .thenReturn(Optional.of(User.builder().status(status).build()));

            // Act and Assert: the agent is refused with the same code, and access is not looked up.
            assertThatThrownBy(() -> dutyValidator.ensureAgentUsable(organizationId, agentUserId))
                    .isInstanceOf(ValidationException.class).hasFieldOrPropertyWithValue("errorCode", "SKL_DTY_003");
            verifyNoInteractions(appAccessValidator);
        }

        @Test
        @DisplayName("An agent without access to Skills is refused with the answer of the access check")
        void agentWithoutAccess_isRefusedByTheAccessCheck() {
            // Arrange: the agent is active, but the access check refuses it.
            when(userQueryService.findAgent(organizationId, agentUserId))
                    .thenReturn(Optional.of(User.builder().status(UserStatus.ACTIVE).build()));
            ValidationException refusal = aRefusalOfSkillsAccess(agentUserId);

            // Act and Assert: that same refusal reaches the caller.
            assertThatThrownBy(() -> dutyValidator.ensureAgentUsable(organizationId, agentUserId)).isSameAs(refusal);
        }
    }

    @Nested
    @DisplayName("Checking the named person of a duty")
    class EnsureNamedUserUsable {

        // No member at all, and a member who is an agent or not active.
        private static List<Optional<OrganizationMember>> noActivePerson() {
            return List.of(Optional.empty(), Optional.of(new OrganizationMember()));
        }

        @Test
        @DisplayName("An active person with access to Skills may be named")
        void activePersonWithAccess_passes() {
            // Arrange: the person is active, and the access check refuses nobody.
            anActivePersonOfTheOrganization(namedUserId);

            // Act and Assert: the person is accepted, after a check of their access to Skills.
            assertThatCode(() -> dutyValidator.ensureNamedUserUsable(organizationId, namedUserId)).doesNotThrowAnyException();
            verify(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.SKILLS, List.of(namedUserId));
        }

        @ParameterizedTest(name = "case {index}")
        @MethodSource("noActivePerson")
        @DisplayName("Someone who is no member, an agent or not active may not be named")
        void noActivePerson_isRefusedWithoutAnAccessCheck(Optional<OrganizationMember> member) {
            // Arrange: the organization has no such member, or one who is no active person.
            when(organizationMemberQueryService.findMember(organizationId, namedUserId)).thenReturn(member);
            when(agentValidator.isActivePersonMember(member.orElse(null))).thenReturn(false);

            // Act and Assert: the person is refused, the answer echoes nothing, and access is not looked up.
            assertThatThrownBy(() -> dutyValidator.ensureNamedUserUsable(organizationId, namedUserId))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException refusal) -> {
                        assertThat(refusal.getErrorCode()).isEqualTo("SKL_DTY_004");
                        assertThat(refusal.getErrorValues()).isNull();
                    });
            verifyNoInteractions(appAccessValidator);
        }

        @Test
        @DisplayName("A person without access to Skills is refused with the answer of the access check")
        void personWithoutAccess_isRefusedByTheAccessCheck() {
            // Arrange: the person is active, but the access check refuses them.
            anActivePersonOfTheOrganization(namedUserId);
            ValidationException refusal = aRefusalOfSkillsAccess(namedUserId);

            // Act and Assert: that same refusal reaches the caller.
            assertThatThrownBy(() -> dutyValidator.ensureNamedUserUsable(organizationId, namedUserId)).isSameAs(refusal);
        }
    }

    @Nested
    @DisplayName("Checking the repository of a duty")
    class EnsureRepositoryUsable {

        private final Repository repository = new Repository();

        @Test
        @DisplayName("A repository of the organization is read first and then checked for being archived")
        void repositoryOfTheOrganization_isReadAndThenChecked() {
            // Arrange: the organization has the repository, and it is not archived.
            when(repositoryQueryService.getEntityById(organizationId, repositoryId)).thenReturn(repository);

            // Act: the repository is checked.
            dutyValidator.ensureRepositoryUsable(organizationId, repositoryId);

            // Assert: the repository that was read is the one that was checked.
            InOrder steps = inOrder(repositoryQueryService, repositoryValidator);
            steps.verify(repositoryQueryService).getEntityById(organizationId, repositoryId);
            steps.verify(repositoryValidator).ensureRepositoryNotArchived(organizationId, repository);
        }

        @Test
        @DisplayName("A repository the organization does not have is refused with the answer of the lookup")
        void noSuchRepository_isRefusedByTheLookup() {
            // Arrange: the organization has no such repository.
            NotFoundException refusal = new NotFoundException(ExceptionDomainSkillsError.NOT_RESOURCE_FOUND);
            when(repositoryQueryService.getEntityById(organizationId, repositoryId)).thenThrow(refusal);

            // Act and Assert: that same refusal reaches the caller, and nothing is left to check.
            assertThatThrownBy(() -> dutyValidator.ensureRepositoryUsable(organizationId, repositoryId)).isSameAs(refusal);
            verifyNoInteractions(repositoryValidator);
        }

        @Test
        @DisplayName("An archived repository is refused with the answer of the repository check")
        void archivedRepository_isRefusedByTheRepositoryCheck() {
            // Arrange: the organization has the repository, but it is archived.
            when(repositoryQueryService.getEntityById(organizationId, repositoryId)).thenReturn(repository);
            ValidationException refusal = new ValidationException(ExceptionDomainSkillsError.VAL_REPOSITORY_ARCHIVED);
            doThrow(refusal).when(repositoryValidator).ensureRepositoryNotArchived(organizationId, repository);

            // Act and Assert: that same refusal reaches the caller.
            assertThatThrownBy(() -> dutyValidator.ensureRepositoryUsable(organizationId, repositoryId)).isSameAs(refusal);
        }
    }

    @Nested
    @DisplayName("Checking only the references a change replaces")
    class EnsureChangedReferencesUsable {

        private final UUID otherId = UUID.randomUUID();
        private final Duty storedDuty = Duty.builder().id(dutyId).organizationId(organizationId).agentUserId(agentUserId)
                .namedUserId(namedUserId).repositoryId(repositoryId).build();

        // A change of the duty to these references.
        private DutyUpdateRequest aChangeTo(UUID agent, UUID namedUser, UUID repository) {
            return new DutyUpdateRequest("Sample duty", "Sample goal", "sample-workflow", 1, 0, agent, namedUser,
                    repository, "06:30", 3L);
        }

        @Test
        @DisplayName("References that stay the same are not looked up, so they do not block the change")
        void unchangedReferences_areNotLookedUp() {
            // Act: the change keeps the agent, the person and the repository.
            dutyValidator.ensureChangedReferencesUsable(storedDuty, aChangeTo(agentUserId, namedUserId, repositoryId));

            // Assert: none of them is looked up.
            verifyNoInteractions(userQueryService, organizationMemberQueryService, appAccessValidator, repositoryQueryService);
        }

        @Test
        @DisplayName("A new agent is checked, and only the agent")
        void newAgent_isTheOnlyReferenceChecked() {
            // Arrange: the organization does not have the new agent.
            when(userQueryService.findAgent(organizationId, otherId)).thenReturn(Optional.empty());

            // Act and Assert: the change is refused for its agent, and nothing else is looked up.
            assertThatThrownBy(() -> dutyValidator.ensureChangedReferencesUsable(storedDuty,
                    aChangeTo(otherId, namedUserId, repositoryId)))
                    .hasFieldOrPropertyWithValue("errorCode", "SKL_DTY_003");
            verifyNoInteractions(organizationMemberQueryService, repositoryQueryService);
        }

        @Test
        @DisplayName("A new named person is checked, and only the person")
        void newNamedUser_isTheOnlyReferenceChecked() {
            // Arrange: the new person is active.
            anActivePersonOfTheOrganization(otherId);

            // Act: the change names another person.
            dutyValidator.ensureChangedReferencesUsable(storedDuty, aChangeTo(agentUserId, otherId, repositoryId));

            // Assert: the new person's access is checked, and nothing else is looked up.
            verify(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.SKILLS, List.of(otherId));
            verifyNoInteractions(userQueryService, repositoryQueryService);
        }

        @Test
        @DisplayName("A new repository is checked, and only the repository")
        void newRepository_isTheOnlyReferenceChecked() {
            // Arrange: the organization has the new repository.
            Repository newRepository = new Repository();
            when(repositoryQueryService.getEntityById(organizationId, otherId)).thenReturn(newRepository);

            // Act: the change moves the duty to another repository.
            dutyValidator.ensureChangedReferencesUsable(storedDuty, aChangeTo(agentUserId, namedUserId, otherId));

            // Assert: the new repository is checked, and nobody is looked up.
            verify(repositoryValidator).ensureRepositoryNotArchived(organizationId, newRepository);
            verifyNoInteractions(userQueryService, organizationMemberQueryService, appAccessValidator);
        }
    }
}
