package com.korur.oba.shrine.organization.validator.unit;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.constant.OrganizationConstant;
import com.korur.oba.shrine.organization.constant.exception.OrganizationExceptionLogConstant;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.repository.OrganizationMemberRepository;
import com.korur.oba.shrine.organization.repository.OrganizationRepository;
import com.korur.oba.shrine.organization.validator.OrganizationValidator;

@ExtendWith(MockitoExtension.class)
class OrganizationValidatorUnitTest {

    @Mock
    private OrganizationRepository organizationRepository;

    @Mock
    private OrganizationMemberRepository organizationMemberRepository;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private OrganizationValidator organizationValidator;

    @Nested
    class EnsureOrganizationExists {

        @Test
        void organizationExists_returnsOrganizationWithoutLogging() {
            UUID organizationId = UUID.randomUUID();
            Organization organization = Organization.builder().name("Org").build();
            when(organizationRepository.findById(organizationId)).thenReturn(Optional.of(organization));

            Organization result = organizationValidator.ensureOrganizationExists(organizationId);

            assertSame(organization, result);
            verify(loggingService, never()).warn(any(), any(), any(String.class), any(Object[].class));
        }

        @Test
        void organizationNotFound_throwsNotFoundAndLogsWarnWithId() {
            UUID organizationId = UUID.randomUUID();
            when(organizationRepository.findById(organizationId)).thenReturn(Optional.empty());

            assertThrows(NotFoundException.class,
                    () -> organizationValidator.ensureOrganizationExists(organizationId));

            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(OrganizationExceptionLogConstant.ORG_NOT_FOUND), eq(organizationId));
            verify(loggingService, never()).error(any(), any(), any(String.class), any(Object[].class));
        }
    }

    @Nested
    class EnsureMemberExists {

        @Test
        void memberExists_returnsMemberWithoutLogging() {
            UUID organizationId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            OrganizationMember member = OrganizationMember.builder().build();
            when(organizationMemberRepository.findByOrganization_IdAndUser_Id(organizationId, userId))
                    .thenReturn(Optional.of(member));

            OrganizationMember result = organizationValidator.ensureMemberExists(organizationId, userId);

            assertSame(member, result);
            verify(loggingService, never()).warn(any(), any(), any(String.class), any(Object[].class));
        }

        @Test
        void memberNotFound_throwsNotFoundAndLogsWarnWithIds() {
            UUID organizationId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            when(organizationMemberRepository.findByOrganization_IdAndUser_Id(organizationId, userId))
                    .thenReturn(Optional.empty());

            assertThrows(NotFoundException.class,
                    () -> organizationValidator.ensureMemberExists(organizationId, userId));

            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(OrganizationExceptionLogConstant.ORG_MEMBER_NOT_FOUND),
                    eq(organizationId), eq(userId));
            verify(loggingService, never()).error(any(), any(), any(String.class), any(Object[].class));
        }
    }

    @Nested
    class EnsureMemberRoleAtLeast {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID userId = UUID.randomUUID();

        private OrganizationMember memberWithRole(OrganizationMemberRole role) {
            OrganizationMember member = OrganizationMember.builder().role(role).build();
            when(organizationMemberRepository.findByOrganization_IdAndUser_Id(organizationId, userId))
                    .thenReturn(Optional.of(member));
            return member;
        }

        @Test
        void roleEqualsTheMinimum_returnsTheMember() {
            OrganizationMember member = memberWithRole(OrganizationMemberRole.ADMIN);

            assertSame(member, organizationValidator.ensureMemberRoleAtLeast(organizationId, userId,
                    OrganizationMemberRole.ADMIN));
        }

        @Test
        void roleAboveTheMinimum_returnsTheMember() {
            OrganizationMember member = memberWithRole(OrganizationMemberRole.OWNER);

            assertSame(member, organizationValidator.ensureMemberRoleAtLeast(organizationId, userId,
                    OrganizationMemberRole.ADMIN));
        }

        @Test
        void roleBelowTheMinimum_throwsIncorrectRoleWithBothRolesAndLogsWarn() {
            memberWithRole(OrganizationMemberRole.MEMBER);

            ForbiddenException exception = assertThrows(ForbiddenException.class,
                    () -> organizationValidator.ensureMemberRoleAtLeast(organizationId, userId,
                            OrganizationMemberRole.ADMIN));

            assertEquals("GEN_SEC_003", exception.getErrorCode());
            assertEquals("ADMIN", exception.getErrorValues().get("requiredRole"));
            assertEquals("MEMBER", exception.getErrorValues().get("actualRole"));
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(OrganizationExceptionLogConstant.MEMBER_ROLE_BELOW_REQUIRED), eq(organizationId), eq(userId),
                    eq(OrganizationMemberRole.MEMBER), eq(OrganizationMemberRole.ADMIN));
        }
    }

    @Nested
    class EnsureOnlyOwnerGrantsOwner {

        @Test
        void ownerGrantsOwner_passes() {
            assertDoesNotThrow(() -> organizationValidator.ensureOnlyOwnerGrantsOwner(
                    OrganizationMemberRole.OWNER, OrganizationMemberRole.OWNER));
        }

        @Test
        void adminGrantsAdmin_passes() {
            assertDoesNotThrow(() -> organizationValidator.ensureOnlyOwnerGrantsOwner(
                    OrganizationMemberRole.ADMIN, OrganizationMemberRole.ADMIN));
        }

        @Test
        void adminGrantsOwner_throwsForbiddenOnlyOwnerCanGrantOwnerAndLogsWarn() {
            ForbiddenException exception = assertThrows(ForbiddenException.class,
                    () -> organizationValidator.ensureOnlyOwnerGrantsOwner(
                            OrganizationMemberRole.ADMIN, OrganizationMemberRole.OWNER));

            assertEquals("ORG_SEC_007", exception.getErrorCode());
            assertEquals("OWNER", exception.getErrorValues().get(OrganizationConstant.FIELD_REQUIRED_ROLE));
            assertEquals("ADMIN", exception.getErrorValues().get(OrganizationConstant.FIELD_ACTUAL_ROLE));
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(OrganizationExceptionLogConstant.ORG_OWNER_ROLE_GRANT_REFUSED), eq(OrganizationMemberRole.ADMIN));
        }
    }

    @Nested
    class EnsureNotLastOwner {

        private final UUID organizationId = UUID.randomUUID();

        private OrganizationMember member(OrganizationMemberRole role, OrganizationMemberStatus status) {
            OrganizationMember member = OrganizationMember.builder().role(role).status(status).build();
            member.setId(UUID.randomUUID());
            return member;
        }

        @Test
        void notAnOwner_passesWithoutLockOrCount() {
            organizationValidator.ensureNotLastOwner(organizationId,
                    member(OrganizationMemberRole.ADMIN, OrganizationMemberStatus.ACTIVE));

            verify(organizationRepository, never()).lockById(any());
            verify(organizationMemberRepository, never()).countActiveOwners(any());
        }

        @Test
        void disabledOwner_passesWithoutLockOrCount() {
            organizationValidator.ensureNotLastOwner(organizationId,
                    member(OrganizationMemberRole.OWNER, OrganizationMemberStatus.DISABLED));

            verify(organizationRepository, never()).lockById(any());
            verify(organizationMemberRepository, never()).countActiveOwners(any());
        }

        @Test
        void activeOwnerWithAnotherActiveOwner_locksTheOrganizationThenPasses() {
            when(organizationMemberRepository.countActiveOwners(organizationId)).thenReturn(2L);

            organizationValidator.ensureNotLastOwner(organizationId,
                    member(OrganizationMemberRole.OWNER, OrganizationMemberStatus.ACTIVE));

            InOrder order = inOrder(organizationRepository, organizationMemberRepository);
            order.verify(organizationRepository).lockById(organizationId);
            order.verify(organizationMemberRepository).countActiveOwners(organizationId);
        }

        @Test
        void lastActiveOwner_throwsConflictLastOwnerAndLogsError() {
            OrganizationMember owner = member(OrganizationMemberRole.OWNER, OrganizationMemberStatus.ACTIVE);
            when(organizationMemberRepository.countActiveOwners(organizationId)).thenReturn(1L);

            ConflictException exception = assertThrows(ConflictException.class,
                    () -> organizationValidator.ensureNotLastOwner(organizationId, owner));

            assertEquals("ORG_STA_008", exception.getErrorCode());
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR),
                    eq(OrganizationExceptionLogConstant.MEMBER_LAST_OWNER), eq(organizationId), eq(owner.getId()));
        }
    }

    @Nested
    class EnsureGithubLoginFree {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID memberId = UUID.randomUUID();

        private OrganizationMember holder(UUID id) {
            OrganizationMember member = OrganizationMember.builder().githubLogin("Octocat").build();
            member.setId(id);
            return member;
        }

        @Test
        void noMemberHoldsTheLogin_passes() {
            when(organizationMemberRepository.findByOrganizationIdAndGithubLogin(organizationId, "octocat"))
                    .thenReturn(Optional.empty());

            assertDoesNotThrow(() -> organizationValidator.ensureGithubLoginFree(organizationId, "octocat", memberId));
        }

        @Test
        void theMemberItselfHoldsTheLogin_passes() {
            when(organizationMemberRepository.findByOrganizationIdAndGithubLogin(organizationId, "octocat"))
                    .thenReturn(Optional.of(holder(memberId)));

            assertDoesNotThrow(() -> organizationValidator.ensureGithubLoginFree(organizationId, "octocat", memberId));
        }

        @Test
        void anotherMemberHoldsTheLogin_throwsConflictWithTheLoginAndLogsWarn() {
            when(organizationMemberRepository.findByOrganizationIdAndGithubLogin(organizationId, "octocat"))
                    .thenReturn(Optional.of(holder(UUID.randomUUID())));

            ConflictException exception = assertThrows(ConflictException.class,
                    () -> organizationValidator.ensureGithubLoginFree(organizationId, "octocat", memberId));

            assertEquals("ORG_STA_007", exception.getErrorCode());
            assertEquals("octocat", exception.getErrorValues().get("githubLogin"));
            verify(loggingService).warn(any(), eq(LogLayer.VALIDATOR),
                    eq(OrganizationExceptionLogConstant.MEMBER_GITHUB_LOGIN_TAKEN),
                    eq(organizationId), eq("octocat"), eq(memberId));
        }
    }

    @Nested
    class EnsureNoGithubLoginConflict {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID memberId = UUID.randomUUID();

        private DataIntegrityViolationException violationOf(String constraintName) {
            return new DataIntegrityViolationException("violation",
                    new ConstraintViolationException("violation", new SQLException("duplicate"), constraintName));
        }

        @Test
        void loginIndexViolated_throwsConflict() {
            DataIntegrityViolationException violation = violationOf(OrganizationConstant.GITHUB_LOGIN_UNIQUE_INDEX);

            ConflictException exception = assertThrows(ConflictException.class,
                    () -> organizationValidator.ensureNoGithubLoginConflict(violation, organizationId, "octocat",
                            memberId));

            assertEquals("ORG_STA_007", exception.getErrorCode());
        }

        @Test
        void otherConstraintViolated_returnsSoTheCallerRethrows() {
            DataIntegrityViolationException violation = violationOf("organization_members_organization_id_user_id_uk");

            assertDoesNotThrow(() -> organizationValidator.ensureNoGithubLoginConflict(violation, organizationId,
                    "octocat", memberId));
            verify(loggingService, never()).warn(any(), any(), any(String.class), any(Object[].class));
        }

        @Test
        void noConstraintInTheCauses_returnsSoTheCallerRethrows() {
            DataIntegrityViolationException violation = new DataIntegrityViolationException("violation");

            assertDoesNotThrow(() -> organizationValidator.ensureNoGithubLoginConflict(violation, organizationId,
                    "octocat", memberId));
        }
    }
}
