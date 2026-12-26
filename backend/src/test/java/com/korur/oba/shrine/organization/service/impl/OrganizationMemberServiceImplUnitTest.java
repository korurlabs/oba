package com.korur.oba.shrine.organization.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.audit.dto.request.AuditLogRequest;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.access.service.AppAccessRevocationService;
import com.korur.oba.shrine.access.service.AppAccessService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.repository.UserRepository;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.constant.service.OrganizationMemberServiceLogConstant;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberGithubLoginUpdateRequest;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberRoleUpdateRequest;
import com.korur.oba.shrine.organization.dto.request.OrganizationMemberUpdateRequest;
import com.korur.oba.shrine.organization.dto.response.OrganizationMemberResponse;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.event.AccessGrantedEvent;
import com.korur.oba.shrine.organization.event.AccessRevokedEvent;
import com.korur.oba.shrine.organization.event.MemberRoleChangedEvent;
import com.korur.oba.shrine.organization.exception.ExceptionDomainOrganizationError;
import com.korur.oba.shrine.organization.mapper.OrganizationMemberMapper;
import com.korur.oba.shrine.organization.repository.OrganizationMemberRepository;
import com.korur.oba.shrine.organization.validator.OrganizationEmailPolicyValidator;
import com.korur.oba.shrine.organization.validator.OrganizationValidator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationMemberServiceImplUnitTest {

    @Mock
    private OrganizationMemberRepository organizationMemberRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private OrganizationMemberMapper organizationMemberMapper;

    @Mock
    private OrganizationValidator organizationValidator;

    @Mock
    private OrganizationEmailPolicyValidator organizationEmailPolicyValidator;

    @Mock
    private AppAccessService appAccessService;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private AppAccessRevocationService appAccessRevocationService;

    @Mock
    private AuditLogMapper auditLogMapper;

    @Mock
    private AuditService auditService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private LoggingService loggingService;

    // Real instance: which users an agent refusal applies to is behaviour under test.
    private final UserQueryService agentUserQueryService = mock(UserQueryService.class);

    @Spy
    private AgentValidator agentValidator = new AgentValidator(agentUserQueryService, new LoggingService());

    @InjectMocks
    private OrganizationMemberServiceImpl organizationMemberServiceImpl;

    // ── Shared helpers ──────────────────────────────────────────────────────

    private void stubAuditLogMapper() {
        when(auditLogMapper.toRequest(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new AuditLogRequest(null, null, null, null, null, null, null));
    }

    private OrganizationMember activeHumanMember(UUID userId, String email, OrganizationMemberRole role) {
        OrganizationMember member = OrganizationMember.builder()
                .user(User.builder().id(userId).email(email).kind(UserKind.HUMAN).build())
                .role(role)
                .status(OrganizationMemberStatus.ACTIVE)
                .build();
        member.setId(UUID.randomUUID());
        return member;
    }

    private OrganizationMember activeOwnerMember() {
        return OrganizationMember.builder()
                .role(OrganizationMemberRole.OWNER)
                .status(OrganizationMemberStatus.ACTIVE)
                .build();
    }

    // ── Tests ────────────────────────────────────────────────────────────────

    @Nested
    class RemoveMember {

        @Test
        void validRequest_softDeletesMember() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();

            User requestingUser = User.builder().build();
            requestingUser.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember targetMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            targetMember.setId(UUID.randomUUID());

            OrganizationMember actorMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            actorMember.setId(UUID.randomUUID());

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId))
                    .thenReturn(targetMember);
            when(organizationValidator.ensureMemberExists(organizationId, requestingUser.getId()))
                    .thenReturn(actorMember);
            stubAuditLogMapper();

            // Act
            organizationMemberServiceImpl.removeMember(requestingUser, organizationId, targetUserId);

            // Assert — member is soft-deleted (not status change)
            verify(organizationMemberRepository).delete(targetMember);
            verify(auditService).log(any(AuditLogRequest.class));
            verify(applicationEventPublisher).publishEvent(
                    AccessRevokedEvent.member(targetUserId, organizationId));
            verify(appAccessService).removeMemberAccess(requestingUser, organizationId, targetUserId);
        }
    }

    @Nested
    class ChangeMemberRole {

        @Test
        void validRequest_updatesRoleAndReturnsMemberResponse() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            UUID memberId = UUID.randomUUID();

            User requestingUser = User.builder().build();
            requestingUser.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember targetMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            targetMember.setId(memberId);

            OrganizationMember actorMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            actorMember.setId(UUID.randomUUID());

            OrganizationMemberRoleUpdateRequest request = new OrganizationMemberRoleUpdateRequest(OrganizationMemberRole.ADMIN);

            OrganizationMemberResponse expectedResponse = new OrganizationMemberResponse(
                    memberId, targetUserId, "target@example.com", null, null, OrganizationMemberRole.ADMIN, OrganizationMemberStatus.ACTIVE, UserKind.HUMAN, null, null, null, null, null);

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId))
                    .thenReturn(targetMember);
            when(organizationValidator.ensureMemberExists(organizationId, requestingUser.getId()))
                    .thenReturn(actorMember);
            when(organizationMemberRepository.save(targetMember)).thenReturn(targetMember);
            when(organizationMemberMapper.toResponse(targetMember)).thenReturn(expectedResponse);

            // Act
            OrganizationMemberResponse result = organizationMemberServiceImpl.changeMemberRole(
                    requestingUser, organizationId, targetUserId, request);

            // Assert
            assertNotNull(result);
            assertEquals(OrganizationMemberRole.ADMIN, result.role());
            verify(organizationMemberRepository).save(targetMember);
        }

        @Test
        void validRequest_findsAppHoldersBeforeTheRoleWriteAndPublishesTheLossesAfterIt() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();

            User requestingUser = User.builder().build();
            requestingUser.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember targetMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            targetMember.setId(UUID.randomUUID());

            OrganizationMember actorMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            actorMember.setId(UUID.randomUUID());

            OrganizationMemberRoleUpdateRequest request = new OrganizationMemberRoleUpdateRequest(OrganizationMemberRole.GUEST);
            Map<App, Set<UUID>> holders = Map.of(
                    App.KAZAN, Set.of(targetUserId),
                    App.KAYA, Set.of(targetUserId));

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId))
                    .thenReturn(targetMember);
            when(organizationValidator.ensureMemberExists(organizationId, requestingUser.getId()))
                    .thenReturn(actorMember);
            when(appAccessQueryService.findAppHolders(
                    organizationId, EnumSet.allOf(App.class), Set.of(targetUserId)))
                    .thenAnswer((InvocationOnMock invocation) -> {
                        assertEquals(OrganizationMemberRole.MEMBER, targetMember.getRole(),
                                "the holders are read with the role before the change");
                        return holders;
                    });
            when(organizationMemberRepository.save(targetMember)).thenReturn(targetMember);

            // Act
            organizationMemberServiceImpl.changeMemberRole(requestingUser, organizationId, targetUserId, request);

            // Assert
            InOrder order = inOrder(appAccessQueryService, appAccessRevocationService, organizationMemberRepository);
            order.verify(appAccessQueryService).findAppHolders(
                    organizationId, EnumSet.allOf(App.class), Set.of(targetUserId));
            order.verify(organizationMemberRepository).save(targetMember);
            order.verify(appAccessRevocationService).publishLostAppAccess(organizationId, holders);
            assertEquals(OrganizationMemberRole.GUEST, targetMember.getRole());
            verify(applicationEventPublisher).publishEvent(new MemberRoleChangedEvent(targetUserId, organizationId));
        }

        @Test
        void ownerRoleRequestedByAdmin_throwsForbiddenAndSavesNothing() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            User requestingUser = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
            OrganizationMember targetMember = OrganizationMember.builder()
                    .user(User.builder().id(targetUserId).kind(UserKind.HUMAN).build())
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            OrganizationMember actorMember = OrganizationMember.builder()
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            OrganizationMemberRoleUpdateRequest request = new OrganizationMemberRoleUpdateRequest(OrganizationMemberRole.OWNER);

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId)).thenReturn(targetMember);
            when(organizationValidator.ensureMemberExists(organizationId, requestingUser.getId())).thenReturn(actorMember);
            doThrow(new ForbiddenException())
                    .when(organizationValidator).ensureOnlyOwnerGrantsOwner(OrganizationMemberRole.ADMIN, OrganizationMemberRole.OWNER);

            // Act & Assert
            assertThrows(ForbiddenException.class, () ->
                    organizationMemberServiceImpl.changeMemberRole(
                            requestingUser, organizationId, targetUserId, request));
            verify(organizationMemberRepository, never()).save(any());
        }

        @Test
        void ownerDemotesOwner_checksTheLastOwnerBeforeSaving() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            User requestingUser = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
            OrganizationMember targetMember = OrganizationMember.builder()
                    .user(User.builder().id(targetUserId).kind(UserKind.HUMAN).build())
                    .role(OrganizationMemberRole.OWNER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            OrganizationMember actorMember = OrganizationMember.builder()
                    .role(OrganizationMemberRole.OWNER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            OrganizationMemberRoleUpdateRequest request = new OrganizationMemberRoleUpdateRequest(OrganizationMemberRole.ADMIN);

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId)).thenReturn(targetMember);
            when(organizationValidator.ensureMemberExists(organizationId, requestingUser.getId())).thenReturn(actorMember);
            when(organizationMemberRepository.save(targetMember)).thenReturn(targetMember);

            // Act
            organizationMemberServiceImpl.changeMemberRole(requestingUser, organizationId, targetUserId, request);

            // Assert
            InOrder order = inOrder(organizationValidator, organizationMemberRepository);
            order.verify(organizationValidator).ensureNotLastOwner(organizationId, targetMember);
            order.verify(organizationMemberRepository).save(targetMember);
            assertEquals(OrganizationMemberRole.ADMIN, targetMember.getRole());
        }

        @Test
        void lastOwnerDemoted_throwsConflictAndSavesNothing() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            User requestingUser = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
            OrganizationMember targetMember = OrganizationMember.builder()
                    .user(User.builder().id(targetUserId).kind(UserKind.HUMAN).build())
                    .role(OrganizationMemberRole.OWNER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            OrganizationMember actorMember = OrganizationMember.builder()
                    .role(OrganizationMemberRole.OWNER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            OrganizationMemberRoleUpdateRequest request = new OrganizationMemberRoleUpdateRequest(OrganizationMemberRole.MEMBER);

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId)).thenReturn(targetMember);
            when(organizationValidator.ensureMemberExists(organizationId, requestingUser.getId())).thenReturn(actorMember);
            doThrow(new ConflictException())
                    .when(organizationValidator).ensureNotLastOwner(organizationId, targetMember);

            // Act & Assert
            assertThrows(ConflictException.class, () ->
                    organizationMemberServiceImpl.changeMemberRole(
                            requestingUser, organizationId, targetUserId, request));
            verify(organizationMemberRepository, never()).save(any());
            assertEquals(OrganizationMemberRole.OWNER, targetMember.getRole());
        }

        @Test
        void ownerPromotesToOwner_skipsTheLastOwnerCheck() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            User requestingUser = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
            OrganizationMember targetMember = OrganizationMember.builder()
                    .user(User.builder().id(targetUserId).kind(UserKind.HUMAN).build())
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            OrganizationMember actorMember = OrganizationMember.builder()
                    .role(OrganizationMemberRole.OWNER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            OrganizationMemberRoleUpdateRequest request = new OrganizationMemberRoleUpdateRequest(OrganizationMemberRole.OWNER);

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId)).thenReturn(targetMember);
            when(organizationValidator.ensureMemberExists(organizationId, requestingUser.getId())).thenReturn(actorMember);
            when(organizationMemberRepository.save(targetMember)).thenReturn(targetMember);

            // Act
            organizationMemberServiceImpl.changeMemberRole(requestingUser, organizationId, targetUserId, request);

            // Assert
            verify(organizationValidator).ensureOnlyOwnerGrantsOwner(OrganizationMemberRole.OWNER, OrganizationMemberRole.OWNER);
            verify(organizationValidator, never()).ensureNotLastOwner(any(), any());
            assertEquals(OrganizationMemberRole.OWNER, targetMember.getRole());
        }

        @Test
        void selfRoleUpdate_throwsForbiddenException() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID sameUserId = UUID.randomUUID();

            User requestingUser = User.builder().build();
            requestingUser.setId(sameUserId);

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMemberRoleUpdateRequest request = new OrganizationMemberRoleUpdateRequest(OrganizationMemberRole.ADMIN);

            doThrow(new ForbiddenException())
                    .when(organizationValidator).ensureNotSelfRoleUpdate(sameUserId, sameUserId);

            // Act & Assert
            assertThrows(ForbiddenException.class, () ->
                    organizationMemberServiceImpl.changeMemberRole(
                            requestingUser, organizationId, sameUserId, request));
        }

        @Test
        @DisplayName("Raising a member to a role the e-mail policy refuses throws its code and keeps the old role")
        void raiseRefusedByPolicy_throwsOrgVal004AndSavesNothing() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            User actor = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
            OrganizationMember target = activeHumanMember(targetUserId, "t@gmail.com", OrganizationMemberRole.GUEST);
            when(organizationValidator.ensureMemberExists(organizationId, targetUserId)).thenReturn(target);
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId())).thenReturn(activeOwnerMember());
            doThrow(new ValidationException(ExceptionDomainOrganizationError.VAL_MEMBER_EMAIL_DOMAIN_NOT_ALLOWED))
                    .when(organizationEmailPolicyValidator)
                    .ensureRoleRaiseAllowed(organizationId, target, OrganizationMemberRole.MEMBER);

            // Act
            ValidationException exception = assertThrows(ValidationException.class,
                    () -> organizationMemberServiceImpl.changeMemberRole(actor, organizationId, targetUserId,
                            new OrganizationMemberRoleUpdateRequest(OrganizationMemberRole.MEMBER)));

            // Assert
            assertEquals("ORG_VAL_004", exception.getErrorCode());
            assertEquals(OrganizationMemberRole.GUEST, target.getRole());
            verify(organizationMemberRepository, never()).save(any());
        }

        @Test
        @DisplayName("Lowering a member's role is passed to the e-mail policy, which lets it through, and the lower role is saved")
        void loweringAllowed_passesTheMemberToThePolicyAndSavesTheLowerRole() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            User actor = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
            OrganizationMember target = activeHumanMember(targetUserId, "t@gmail.com", OrganizationMemberRole.ADMIN);
            when(organizationValidator.ensureMemberExists(organizationId, targetUserId)).thenReturn(target);
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId())).thenReturn(activeOwnerMember());
            when(organizationMemberRepository.save(target)).thenReturn(target);

            // Act
            organizationMemberServiceImpl.changeMemberRole(actor, organizationId, targetUserId,
                    new OrganizationMemberRoleUpdateRequest(OrganizationMemberRole.GUEST));

            // Assert
            verify(organizationEmailPolicyValidator).ensureRoleRaiseAllowed(organizationId, target,
                    OrganizationMemberRole.GUEST);
            assertEquals(OrganizationMemberRole.GUEST, target.getRole());
            verify(organizationMemberRepository).save(target);
        }
    }

    @Nested
    class SaveMember {

        @Test
        @DisplayName("An active member is saved and gains access")
        void activeMember_isSavedAndGainsAccess() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            OrganizationMember member = OrganizationMember.builder()
                    .organization(Organization.builder().id(organizationId).build())
                    .user(User.builder().id(userId).build())
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            member.setId(UUID.randomUUID());

            when(organizationMemberRepository.save(member)).thenReturn(member);

            // Act
            OrganizationMember result = organizationMemberServiceImpl.saveMember(member);

            // Assert
            assertNotNull(result);
            assertEquals(member.getId(), result.getId());
            verify(organizationMemberRepository).save(member);
            verify(applicationEventPublisher).publishEvent(AccessGrantedEvent.member(userId, organizationId));
        }

        @Test
        @DisplayName("A disabled member is saved without gaining access")
        void disabledMember_isSavedWithoutAccess() {
            // Arrange
            OrganizationMember member = OrganizationMember.builder()
                    .status(OrganizationMemberStatus.DISABLED)
                    .build();
            when(organizationMemberRepository.save(member)).thenReturn(member);

            // Act
            organizationMemberServiceImpl.saveMember(member);

            // Assert
            verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
        }
    }

    @Nested
    class RestoreMember {

        @Test
        void deletedMemberExists_restoresSuccessfully() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();

            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember deletedMember = OrganizationMember.builder()
                    .organization(organization)
                    .user(User.builder().id(targetUserId).kind(UserKind.HUMAN).build())
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            deletedMember.setId(UUID.randomUUID());

            OrganizationMember actorMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            actorMember.setId(UUID.randomUUID());

            when(organizationMemberRepository.findDeletedByOrgIdAndUserId(organizationId, targetUserId))
                    .thenReturn(Optional.of(deletedMember));
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId()))
                    .thenReturn(actorMember);
            stubAuditLogMapper();

            // Act
            organizationMemberServiceImpl.restoreMember(actor, organizationId, targetUserId);

            // Assert
            verify(organizationMemberRepository).restoreByIdWithoutGithubLogin(deletedMember.getId());
            verify(auditService).log(any(AuditLogRequest.class));
            // The membership held no login, so no login change is audited.
            verify(auditLogMapper, never()).toRequest(any(), any(), eq("MEMBER_GITHUB_LOGIN_CHANGED"), any(), any(),
                    any(), any());
        }

        @Test
        void deletedMemberWithGithubLogin_restoresItWithoutTheLoginAndAuditsTheClearing() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            User actor = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
            OrganizationMember deletedMember = OrganizationMember.builder()
                    .user(User.builder().id(targetUserId).kind(UserKind.HUMAN).build())
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .githubLogin("octocat")
                    .build();
            deletedMember.setId(UUID.randomUUID());
            OrganizationMember actorMember = OrganizationMember.builder()
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            when(organizationMemberRepository.findDeletedByOrgIdAndUserId(organizationId, targetUserId))
                    .thenReturn(Optional.of(deletedMember));
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId())).thenReturn(actorMember);
            stubAuditLogMapper();

            // Act
            organizationMemberServiceImpl.restoreMember(actor, organizationId, targetUserId);

            // Assert
            verify(organizationMemberRepository).restoreByIdWithoutGithubLogin(deletedMember.getId());
            Map<String, Object> clearedValues = new HashMap<>();
            clearedValues.put("githubLogin", null);
            verify(auditLogMapper).toRequest(eq(organizationId), eq(actor.getId()),
                    eq("MEMBER_GITHUB_LOGIN_CHANGED"), eq("OrganizationMember"), eq(deletedMember.getId()),
                    eq(Map.of("githubLogin", "octocat")), eq(clearedValues));
            verify(auditLogMapper).toRequest(eq(organizationId), eq(actor.getId()), eq("MEMBER_RESTORED"),
                    eq("OrganizationMember"), eq(deletedMember.getId()), any(), any());
            verify(auditService, times(2)).log(any(AuditLogRequest.class));
        }

        @Test
        void noDeletedMember_throwsNotFoundException() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();

            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            when(organizationMemberRepository.findDeletedByOrgIdAndUserId(organizationId, targetUserId))
                    .thenReturn(Optional.empty());

            // Act & Assert
            assertThrows(NotFoundException.class, () ->
                    organizationMemberServiceImpl.restoreMember(actor, organizationId, targetUserId));

            verify(organizationMemberRepository, never()).restoreByIdWithoutGithubLogin(any());
        }

        @Test
        @DisplayName("Restoring a member whose e-mail the policy no longer allows for the stored role throws and restores nothing")
        void restoreRefusedByPolicy_throwsAndRestoresNothing() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            User actor = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
            OrganizationMember removed = activeHumanMember(targetUserId, "t@gmail.com", OrganizationMemberRole.MEMBER);
            when(organizationMemberRepository.findDeletedByOrgIdAndUserId(organizationId, targetUserId))
                    .thenReturn(Optional.of(removed));
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId())).thenReturn(activeOwnerMember());
            doThrow(new ValidationException(ExceptionDomainOrganizationError.VAL_MEMBER_EMAIL_DOMAIN_NOT_ALLOWED))
                    .when(organizationEmailPolicyValidator)
                    .ensureEmailAllowedForRole(organizationId, "t@gmail.com", OrganizationMemberRole.MEMBER);

            // Act
            ValidationException exception = assertThrows(ValidationException.class,
                    () -> organizationMemberServiceImpl.restoreMember(actor, organizationId, targetUserId));

            // Assert
            assertEquals("ORG_VAL_004", exception.getErrorCode());
            verify(organizationMemberRepository, never()).restoreByIdWithoutGithubLogin(any());
            verify(auditService, never()).log(any(AuditLogRequest.class));
        }
    }

    /** What a person gets back when their membership does. */
    @Nested
    class ReturnToOrganization {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID targetUserId = UUID.randomUUID();
        private final User actor = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();

        private OrganizationMember memberWithNames(String firstName, String lastName, OrganizationMemberStatus status) {
            OrganizationMember member = activeHumanMember(targetUserId, "mert@korur.example",
                    OrganizationMemberRole.MEMBER);
            member.getUser().setProfile(UserProfile.builder().firstName(firstName).lastName(lastName).build());
            member.setStatus(status);
            return member;
        }

        private void restore(OrganizationMember removed) {
            when(organizationMemberRepository.findDeletedByOrgIdAndUserId(organizationId, targetUserId))
                    .thenReturn(Optional.of(removed));
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId()))
                    .thenReturn(activeOwnerMember());
            stubAuditLogMapper();
            organizationMemberServiceImpl.restoreMember(actor, organizationId, targetUserId);
        }

        @Test
        @DisplayName("A restored person who had finished onboarding is active and has a default organization again")
        void restoreMember_onboardedPerson_undoesTheRemoval() {
            // Act
            restore(memberWithNames("Mert", "Aksoy", OrganizationMemberStatus.ACTIVE));

            // Assert
            verify(userRepository).changeUserStatus(targetUserId, UserStatus.PENDING_ONBOARDING, UserStatus.ACTIVE);
            verify(userRepository).setDefaultOrganizationIfMissing(targetUserId, organizationId);
        }

        @Test
        @DisplayName("A restored membership that is disabled does not become the default organization")
        void restoreMember_disabledMembership_setsNoDefault() {
            // Act
            restore(memberWithNames("Mert", "Aksoy", OrganizationMemberStatus.DISABLED));

            // Assert
            verify(userRepository).changeUserStatus(targetUserId, UserStatus.PENDING_ONBOARDING, UserStatus.ACTIVE);
            verify(userRepository, never()).setDefaultOrganizationIfMissing(any(), any());
        }

        @Test
        @DisplayName("A restored person without both names never finished onboarding and keeps their status")
        void restoreMember_neverOnboarded_changesNoStatus() {
            // Act
            restore(memberWithNames("Mert", " ", OrganizationMemberStatus.ACTIVE));

            // Assert
            verifyNoInteractions(userRepository);
        }

        @Test
        @DisplayName("Enabling a member gives a person without a default organization this one")
        void enableMember_setsTheDefaultWhenMissing() {
            // Arrange
            when(organizationValidator.ensureMemberExists(organizationId, targetUserId))
                    .thenReturn(memberWithNames("Mert", "Aksoy", OrganizationMemberStatus.DISABLED));
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId()))
                    .thenReturn(activeOwnerMember());
            stubAuditLogMapper();

            // Act
            organizationMemberServiceImpl.updateMemberStatus(actor, organizationId, targetUserId,
                    OrganizationMemberStatus.ACTIVE);

            // Assert
            verify(userRepository).setDefaultOrganizationIfMissing(targetUserId, organizationId);
        }
    }

    @Nested
    class RestoreMemberWithoutGithubLogin {

        private final UUID organizationId = UUID.randomUUID();
        private final User actor = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();

        private OrganizationMember removedMember(String githubLogin) {
            OrganizationMember member = OrganizationMember.builder()
                    .user(User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build())
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .githubLogin(githubLogin)
                    .build();
            member.setId(UUID.randomUUID());
            return member;
        }

        @Test
        void membershipWithLogin_restoresItAndAuditsTheClearedLoginByTheActor() {
            OrganizationMember member = removedMember("octocat");
            stubAuditLogMapper();

            organizationMemberServiceImpl.restoreMemberWithoutGithubLogin(actor, organizationId, member);

            verify(organizationMemberRepository).restoreByIdWithoutGithubLogin(member.getId());
            Map<String, Object> clearedValues = new HashMap<>();
            clearedValues.put("githubLogin", null);
            verify(auditLogMapper).toRequest(eq(organizationId), eq(actor.getId()),
                    eq("MEMBER_GITHUB_LOGIN_CHANGED"), eq("OrganizationMember"), eq(member.getId()),
                    eq(Map.of("githubLogin", "octocat")), eq(clearedValues));
            verify(auditService).log(any(AuditLogRequest.class));
            verify(loggingService).info(any(), eq(LogLayer.SERVICE),
                    eq(OrganizationMemberServiceLogConstant.ORG_MEMBER_GITHUB_LOGIN_CHANGED),
                    eq(organizationId), eq(member.getId()), eq(false));
        }

        @Test
        void membershipWithoutLogin_restoresItAndAuditsNothing() {
            OrganizationMember member = removedMember(null);

            organizationMemberServiceImpl.restoreMemberWithoutGithubLogin(actor, organizationId, member);

            verify(organizationMemberRepository).restoreByIdWithoutGithubLogin(member.getId());
            verify(applicationEventPublisher).publishEvent(
                    AccessGrantedEvent.member(member.getUser().getId(), organizationId));
            verifyNoInteractions(auditLogMapper, auditService);
        }
    }

    @Nested
    class UpdateMemberStatus_Disable {

        @Test
        void activeMember_setsStatusToDisabled() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();

            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember member = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            member.setId(UUID.randomUUID());

            OrganizationMember actorMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            actorMember.setId(UUID.randomUUID());

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId))
                    .thenReturn(member);
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId()))
                    .thenReturn(actorMember);
            when(organizationMemberRepository.save(member)).thenReturn(member);
            stubAuditLogMapper();

            // Act
            organizationMemberServiceImpl.updateMemberStatus(actor, organizationId, targetUserId, OrganizationMemberStatus.DISABLED);

            // Assert
            assertEquals(OrganizationMemberStatus.DISABLED, member.getStatus());
            verify(organizationMemberRepository).save(member);
            verify(auditService).log(any(AuditLogRequest.class));
            verify(applicationEventPublisher).publishEvent(
                    AccessRevokedEvent.member(targetUserId, organizationId));
        }

        @Test
        void alreadyDisabledMember_throwsConflictException() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();

            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember member = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.DISABLED)
                    .build();
            member.setId(UUID.randomUUID());

            OrganizationMember actorMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            actorMember.setId(UUID.randomUUID());

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId))
                    .thenReturn(member);
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId()))
                    .thenReturn(actorMember);
            doThrow(new ConflictException()).when(organizationValidator).ensureMemberIsActive(member);

            // Act & Assert
            assertThrows(ConflictException.class, () ->
                    organizationMemberServiceImpl.updateMemberStatus(actor, organizationId, targetUserId, OrganizationMemberStatus.DISABLED));

            verify(organizationMemberRepository, never()).save(any());
        }
    }

    @Nested
    class UpdateMemberStatus_Enable {

        @Test
        void disabledMember_setsStatusToActive() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();

            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember member = OrganizationMember.builder()
                    .user(User.builder().id(targetUserId).build())
                    .organization(organization)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.DISABLED)
                    .build();
            member.setId(UUID.randomUUID());

            OrganizationMember actorMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            actorMember.setId(UUID.randomUUID());

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId))
                    .thenReturn(member);
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId()))
                    .thenReturn(actorMember);
            when(organizationMemberRepository.save(member)).thenReturn(member);
            stubAuditLogMapper();

            // Act
            organizationMemberServiceImpl.updateMemberStatus(actor, organizationId, targetUserId, OrganizationMemberStatus.ACTIVE);

            // Assert
            assertEquals(OrganizationMemberStatus.ACTIVE, member.getStatus());
            verify(organizationMemberRepository).save(member);
            verify(auditService).log(any(AuditLogRequest.class));
            verify(applicationEventPublisher).publishEvent(
                    AccessGrantedEvent.member(targetUserId, organizationId));
        }

        @Test
        void nonDisabledMember_throwsConflictException() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();

            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember member = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            member.setId(UUID.randomUUID());

            OrganizationMember actorMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            actorMember.setId(UUID.randomUUID());

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId))
                    .thenReturn(member);
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId()))
                    .thenReturn(actorMember);
            doThrow(new ConflictException()).when(organizationValidator).ensureMemberIsDisabled(member);

            // Act & Assert
            assertThrows(ConflictException.class, () ->
                    organizationMemberServiceImpl.updateMemberStatus(actor, organizationId, targetUserId, OrganizationMemberStatus.ACTIVE));

            verify(organizationMemberRepository, never()).save(any());
        }
    }

    @Nested
    class LeaveOrganization {

        @Test
        void memberLeaves_softDeletesMembership() {
            // Arrange
            UUID organizationId = UUID.randomUUID();

            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember member = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            member.setId(UUID.randomUUID());

            when(organizationValidator.ensureMemberExists(organizationId, user.getId()))
                    .thenReturn(member);
            stubAuditLogMapper();

            // Act
            organizationMemberServiceImpl.leaveOrganization(user, organizationId);

            // Assert — membership is soft-deleted.
            verify(organizationMemberRepository).delete(member);
            verify(auditService).log(any(AuditLogRequest.class));
            verify(applicationEventPublisher).publishEvent(
                    AccessRevokedEvent.member(user.getId(), organizationId));
            verify(appAccessService).removeMemberAccess(user, organizationId, user.getId());
        }

        @Test
        void soleOwner_throwsConflictException() {
            // Arrange
            UUID organizationId = UUID.randomUUID();

            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember member = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.OWNER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            member.setId(UUID.randomUUID());

            when(organizationValidator.ensureMemberExists(organizationId, user.getId()))
                    .thenReturn(member);
            doThrow(new ConflictException()).when(organizationValidator).ensureNotSoleOwner(organizationId, member);

            // Act & Assert
            assertThrows(ConflictException.class, () ->
                    organizationMemberServiceImpl.leaveOrganization(user, organizationId));

            verify(organizationMemberRepository, never()).delete(any(OrganizationMember.class));
        }

        @Test
        void lastMembership_setsUserToPendingOnboarding() {
            // Arrange
            UUID organizationId = UUID.randomUUID();

            User user = User.builder().status(UserStatus.ACTIVE).build();
            user.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);
            user.setDefaultOrganization(organization);

            OrganizationMember member = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            member.setId(UUID.randomUUID());

            when(organizationValidator.ensureMemberExists(organizationId, user.getId()))
                    .thenReturn(member);
            stubAuditLogMapper();
            // After soft-delete, no memberships remain.
            when(organizationMemberRepository.findByUser_Id(user.getId()))
                    .thenReturn(Collections.emptyList());

            // Act
            organizationMemberServiceImpl.leaveOrganization(user, organizationId);

            // Assert — direct queries used to avoid EAGER collection merge issues.
            verify(userRepository).reassignDefaultOrganization(user.getId(), organizationId);
            verify(userRepository).changeUserStatus(user.getId(), UserStatus.ACTIVE,
                    UserStatus.PENDING_ONBOARDING);
        }
    }

    @Nested
    class AppAccessKeptOnDisableAndRestore {

        private OrganizationMember stubMember(UUID organizationId, OrganizationMemberRole role,
                                              OrganizationMemberStatus status) {
            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);
            OrganizationMember member = OrganizationMember.builder()
                    .organization(organization)
                    .role(role)
                    .status(status)
                    .build();
            member.setId(UUID.randomUUID());
            return member;
        }

        @Test
        void disableMember_keepsGroupRowsAndGrants() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());
            OrganizationMember member = stubMember(organizationId, OrganizationMemberRole.MEMBER,
                    OrganizationMemberStatus.ACTIVE);
            OrganizationMember actorMember = stubMember(organizationId, OrganizationMemberRole.ADMIN,
                    OrganizationMemberStatus.ACTIVE);
            when(organizationValidator.ensureMemberExists(organizationId, targetUserId)).thenReturn(member);
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId())).thenReturn(actorMember);
            when(organizationMemberRepository.save(member)).thenReturn(member);
            stubAuditLogMapper();

            // Act
            organizationMemberServiceImpl.updateMemberStatus(
                    actor, organizationId, targetUserId, OrganizationMemberStatus.DISABLED);

            // Assert
            verifyNoInteractions(appAccessService);
        }

        @Test
        void enableMember_keepsGroupRowsAndGrants() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());
            OrganizationMember member = stubMember(organizationId, OrganizationMemberRole.MEMBER,
                    OrganizationMemberStatus.DISABLED);
            member.setUser(User.builder().id(targetUserId).kind(UserKind.HUMAN).build());
            OrganizationMember actorMember = stubMember(organizationId, OrganizationMemberRole.ADMIN,
                    OrganizationMemberStatus.ACTIVE);
            when(organizationValidator.ensureMemberExists(organizationId, targetUserId)).thenReturn(member);
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId())).thenReturn(actorMember);
            when(organizationMemberRepository.save(member)).thenReturn(member);
            stubAuditLogMapper();

            // Act
            organizationMemberServiceImpl.updateMemberStatus(
                    actor, organizationId, targetUserId, OrganizationMemberStatus.ACTIVE);

            // Assert
            verifyNoInteractions(appAccessService);
        }

        @Test
        void restoreMember_doesNotRestoreGroupRowsOrGrants() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();
            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());
            OrganizationMember deletedMember = stubMember(organizationId, OrganizationMemberRole.MEMBER,
                    OrganizationMemberStatus.ACTIVE);
            deletedMember.setUser(User.builder().id(targetUserId).kind(UserKind.HUMAN).build());
            OrganizationMember actorMember = stubMember(organizationId, OrganizationMemberRole.ADMIN,
                    OrganizationMemberStatus.ACTIVE);
            when(organizationMemberRepository.findDeletedByOrgIdAndUserId(organizationId, targetUserId))
                    .thenReturn(Optional.of(deletedMember));
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId())).thenReturn(actorMember);
            stubAuditLogMapper();

            // Act
            organizationMemberServiceImpl.restoreMember(actor, organizationId, targetUserId);

            // Assert
            verifyNoInteractions(appAccessService);
        }
    }

    @Nested
    class AdminCannotModifyOwner {

        @Test
        void adminModifyingOwner_changeMemberRole_throwsForbiddenException() {
            // Arrange — actor is ADMIN, target member is OWNER. Validator guard rejects.
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();

            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember targetMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.OWNER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            targetMember.setId(UUID.randomUUID());

            OrganizationMember actorMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            actorMember.setId(UUID.randomUUID());

            OrganizationMemberRoleUpdateRequest request = new OrganizationMemberRoleUpdateRequest(OrganizationMemberRole.ADMIN);

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId))
                    .thenReturn(targetMember);
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId()))
                    .thenReturn(actorMember);
            doThrow(new ForbiddenException())
                    .when(organizationValidator)
                    .ensureAdminCannotModifyOwner(OrganizationMemberRole.ADMIN, targetMember);

            // Act & Assert — guard short-circuits before any mutation.
            assertThrows(ForbiddenException.class, () ->
                    organizationMemberServiceImpl.changeMemberRole(actor, organizationId, targetUserId, request));

            verify(organizationMemberRepository, never()).save(any());
        }

        @Test
        void adminModifyingOwner_removeMember_throwsForbiddenException() {
            // Arrange — actor is ADMIN, target member is OWNER. Validator guard rejects.
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();

            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember targetMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.OWNER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            targetMember.setId(UUID.randomUUID());

            OrganizationMember actorMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            actorMember.setId(UUID.randomUUID());

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId))
                    .thenReturn(targetMember);
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId()))
                    .thenReturn(actorMember);
            doThrow(new ForbiddenException())
                    .when(organizationValidator)
                    .ensureAdminCannotModifyOwner(OrganizationMemberRole.ADMIN, targetMember);

            // Act & Assert — guard short-circuits before delete.
            assertThrows(ForbiddenException.class, () ->
                    organizationMemberServiceImpl.removeMember(actor, organizationId, targetUserId));

            verify(organizationMemberRepository, never()).delete(any(OrganizationMember.class));
            verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        void adminModifyingOwner_updateMemberStatus_throwsForbiddenException() {
            // Arrange — actor is ADMIN, target member is OWNER. Validator guard rejects.
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();

            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember targetMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.OWNER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            targetMember.setId(UUID.randomUUID());

            OrganizationMember actorMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            actorMember.setId(UUID.randomUUID());

            when(organizationValidator.ensureMemberExists(organizationId, targetUserId))
                    .thenReturn(targetMember);
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId()))
                    .thenReturn(actorMember);
            doThrow(new ForbiddenException())
                    .when(organizationValidator)
                    .ensureAdminCannotModifyOwner(OrganizationMemberRole.ADMIN, targetMember);

            // Act & Assert — guard short-circuits before any save.
            assertThrows(ForbiddenException.class, () ->
                    organizationMemberServiceImpl.updateMemberStatus(
                            actor, organizationId, targetUserId, OrganizationMemberStatus.DISABLED));

            verify(organizationMemberRepository, never()).save(any());
        }

        @Test
        void adminModifyingOwner_restoreMember_throwsForbiddenException() {
            // Arrange — actor is ADMIN, soft-deleted target was an OWNER. Validator guard rejects.
            UUID organizationId = UUID.randomUUID();
            UUID targetUserId = UUID.randomUUID();

            User actor = User.builder().build();
            actor.setId(UUID.randomUUID());

            Organization organization = Organization.builder().name("Test Org").build();
            organization.setId(organizationId);

            OrganizationMember deletedMember = OrganizationMember.builder()
                    .organization(organization)
                    .user(User.builder().id(targetUserId).kind(UserKind.HUMAN).build())
                    .role(OrganizationMemberRole.OWNER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            deletedMember.setId(UUID.randomUUID());

            OrganizationMember actorMember = OrganizationMember.builder()
                    .organization(organization)
                    .role(OrganizationMemberRole.ADMIN)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            actorMember.setId(UUID.randomUUID());

            when(organizationMemberRepository.findDeletedByOrgIdAndUserId(organizationId, targetUserId))
                    .thenReturn(Optional.of(deletedMember));
            when(organizationValidator.ensureMemberExists(organizationId, actor.getId()))
                    .thenReturn(actorMember);
            doThrow(new ForbiddenException())
                    .when(organizationValidator)
                    .ensureAdminCannotModifyOwner(OrganizationMemberRole.ADMIN, deletedMember);

            // Act & Assert — guard short-circuits before restore.
            assertThrows(ForbiddenException.class, () ->
                    organizationMemberServiceImpl.restoreMember(actor, organizationId, targetUserId));

            verify(organizationMemberRepository, never()).restoreByIdWithoutGithubLogin(any());
        }
    }

    @Nested
    class UpdateMemberGithubLogin {

        private final UUID organizationId = UUID.randomUUID();
        private User admin;
        private User person;
        private OrganizationMember personMember;

        @BeforeEach
        void setUpPerson() {
            admin = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
            person = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
            personMember = OrganizationMember.builder()
                    .user(person)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            personMember.setId(UUID.randomUUID());
        }

        private void stubPerson() {
            when(organizationValidator.ensureMemberExists(organizationId, person.getId())).thenReturn(personMember);
        }

        @Test
        void validLogin_setsTheLoginOfThisMembershipAuditsAndReturnsIt() {
            stubPerson();
            stubAuditLogMapper();
            when(organizationMemberRepository.saveAndFlush(personMember)).thenReturn(personMember);
            OrganizationMemberResponse expected = new OrganizationMemberResponse(personMember.getId(), person.getId(),
                    "person@example.com", null, null, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE,
                    UserKind.HUMAN, null, null, null, "octocat", null);
            when(organizationMemberMapper.toResponse(personMember)).thenReturn(expected);

            OrganizationMemberResponse result = organizationMemberServiceImpl.updateMemberGithubLogin(admin,
                    organizationId, person.getId(), new OrganizationMemberGithubLoginUpdateRequest("octocat"));

            assertEquals(expected, result);
            assertEquals("octocat", personMember.getGithubLogin());
            verify(organizationValidator).ensureMemberRoleAtLeast(organizationId, admin.getId(),
                    OrganizationMemberRole.ADMIN);
            verify(organizationValidator).ensureGithubLoginFree(organizationId, "octocat", personMember.getId());
            Map<String, Object> oldValues = new HashMap<>();
            oldValues.put("githubLogin", null);
            verify(auditLogMapper).toRequest(eq(organizationId), eq(admin.getId()),
                    eq("MEMBER_GITHUB_LOGIN_CHANGED"), eq("OrganizationMember"), eq(personMember.getId()),
                    eq(oldValues), eq(Map.of("githubLogin", "octocat")));
            verify(auditService).log(any());
        }

        @Test
        void nullLogin_clearsItWithoutTheFreeCheckAndAuditsTheOldOne() {
            stubPerson();
            stubAuditLogMapper();
            personMember.setGithubLogin("octocat");
            when(organizationMemberRepository.saveAndFlush(personMember)).thenReturn(personMember);

            organizationMemberServiceImpl.updateMemberGithubLogin(admin, organizationId, person.getId(),
                    new OrganizationMemberGithubLoginUpdateRequest(null));

            assertNull(personMember.getGithubLogin());
            verify(organizationValidator, never()).ensureGithubLoginFree(any(), any(), any());
            Map<String, Object> newValues = new HashMap<>();
            newValues.put("githubLogin", null);
            verify(auditLogMapper).toRequest(eq(organizationId), eq(admin.getId()),
                    eq("MEMBER_GITHUB_LOGIN_CHANGED"), eq("OrganizationMember"), eq(personMember.getId()),
                    eq(Map.of("githubLogin", "octocat")), eq(newValues));
        }

        @Test
        void actorBelowAdmin_throwsForbiddenAndLooksUpNoMember() {
            doThrow(new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE))
                    .when(organizationValidator)
                    .ensureMemberRoleAtLeast(organizationId, admin.getId(), OrganizationMemberRole.ADMIN);

            ForbiddenException exception = assertThrows(ForbiddenException.class,
                    () -> organizationMemberServiceImpl.updateMemberGithubLogin(admin, organizationId,
                            person.getId(), new OrganizationMemberGithubLoginUpdateRequest("octocat")));

            assertEquals("GEN_SEC_003", exception.getErrorCode());
            verify(organizationValidator, never()).ensureMemberExists(any(), any());
            verifyNoInteractions(organizationMemberRepository, auditService);
        }

        @Test
        void personOutsideTheOrganization_throwsNotFoundAndSavesNothing() {
            when(organizationValidator.ensureMemberExists(organizationId, person.getId()))
                    .thenThrow(new NotFoundException(ExceptionDomainOrganizationError.NOT_ORGANIZATION_MEMBER_FOUND));

            assertThrows(NotFoundException.class,
                    () -> organizationMemberServiceImpl.updateMemberGithubLogin(admin, organizationId,
                            person.getId(), new OrganizationMemberGithubLoginUpdateRequest("octocat")));

            verifyNoInteractions(organizationMemberRepository, auditService);
        }

        @Test
        void loginOfAnotherMember_throwsConflictAndSavesNothing() {
            stubPerson();
            doThrow(new ConflictException(ExceptionDomainOrganizationError.STA_GITHUB_LOGIN_TAKEN,
                    Map.of("githubLogin", "octocat")))
                    .when(organizationValidator).ensureGithubLoginFree(organizationId, "octocat", personMember.getId());

            ConflictException exception = assertThrows(ConflictException.class,
                    () -> organizationMemberServiceImpl.updateMemberGithubLogin(admin, organizationId,
                            person.getId(), new OrganizationMemberGithubLoginUpdateRequest("octocat")));

            assertEquals("ORG_STA_007", exception.getErrorCode());
            assertNull(personMember.getGithubLogin());
            verifyNoInteractions(organizationMemberRepository, auditService);
        }

        @Test
        void loginIndexViolatedByParallelRequest_throwsConflictAndAuditsNothing() {
            stubPerson();
            DataIntegrityViolationException violation = new DataIntegrityViolationException("violation");
            when(organizationMemberRepository.saveAndFlush(personMember)).thenThrow(violation);
            doThrow(new ConflictException(ExceptionDomainOrganizationError.STA_GITHUB_LOGIN_TAKEN))
                    .when(organizationValidator)
                    .ensureNoGithubLoginConflict(violation, organizationId, "octocat", personMember.getId());

            ConflictException exception = assertThrows(ConflictException.class,
                    () -> organizationMemberServiceImpl.updateMemberGithubLogin(admin, organizationId,
                            person.getId(), new OrganizationMemberGithubLoginUpdateRequest("octocat")));

            assertEquals("ORG_STA_007", exception.getErrorCode());
            verifyNoInteractions(auditService);
        }

        @Test
        void otherIntegrityViolation_rethrowsIt() {
            stubPerson();
            DataIntegrityViolationException violation = new DataIntegrityViolationException("violation");
            when(organizationMemberRepository.saveAndFlush(personMember)).thenThrow(violation);

            DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                    () -> organizationMemberServiceImpl.updateMemberGithubLogin(admin, organizationId,
                            person.getId(), new OrganizationMemberGithubLoginUpdateRequest("octocat")));

            assertSame(violation, thrown);
            verify(organizationValidator)
                    .ensureNoGithubLoginConflict(violation, organizationId, "octocat", personMember.getId());
            verifyNoInteractions(auditService);
        }
    }

    @Nested
    @DisplayName("updateMember: an administrator updates a person's membership")
    class UpdateMember {

        private final UUID organizationId = UUID.randomUUID();

        private User admin;

        private User person;

        private OrganizationMember personMember;

        @BeforeEach
        void setUpPerson() {
            admin = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
            person = User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).build();
            personMember = OrganizationMember.builder()
                    .user(person)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            personMember.setId(UUID.randomUUID());
        }

        /** Lets the mocked mapper apply the request's positions the way the full update does. */
        private void applyPositionsOnUpdate(OrganizationMemberUpdateRequest request) {
            doAnswer(invocation -> {
                personMember.getPositions().clear();
                personMember.getPositions().addAll(request.positions());
                return null;
            }).when(organizationMemberMapper).updateEntity(personMember, request);
        }

        @Test
        @DisplayName("The mapper applies the request as a full update, the audit lists the old and the new positions "
                + "in the order of the position list, and the member is returned")
        void newPositions_appliedThroughTheMapperAuditsAndReturnsTheMember() {
            // Arrange: a person who is the CTO becomes DPO and CISO.
            personMember.getPositions().add(OrganizationMemberPosition.CTO);
            OrganizationMemberUpdateRequest request = new OrganizationMemberUpdateRequest(
                    List.of(OrganizationMemberPosition.DPO, OrganizationMemberPosition.CISO));
            when(organizationValidator.ensureMemberExists(organizationId, person.getId())).thenReturn(personMember);
            when(organizationMemberMapper.toPositionsInOrder(any())).thenCallRealMethod();
            applyPositionsOnUpdate(request);
            stubAuditLogMapper();
            when(organizationMemberRepository.save(personMember)).thenReturn(personMember);
            OrganizationMemberResponse expected = new OrganizationMemberResponse(personMember.getId(), person.getId(),
                    "person@example.com", null, null, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE,
                    UserKind.HUMAN, null, null, null, null,
                    List.of(OrganizationMemberPosition.CISO, OrganizationMemberPosition.DPO));
            when(organizationMemberMapper.toResponse(personMember)).thenReturn(expected);

            // Act
            OrganizationMemberResponse result = organizationMemberServiceImpl.updateMember(admin,
                    organizationId, person.getId(), request);

            // Assert: the mapper applied the request, and the audit names the old and the new positions.
            assertEquals(expected, result);
            verify(organizationMemberMapper).updateEntity(personMember, request);
            verify(organizationValidator).ensureMemberRoleAtLeast(organizationId, admin.getId(),
                    OrganizationMemberRole.ADMIN);
            verify(auditLogMapper).toRequest(eq(organizationId), eq(admin.getId()), eq("MEMBER_UPDATED"),
                    eq("OrganizationMember"), eq(personMember.getId()), eq(Map.of("positions", List.of("CTO"))),
                    eq(Map.of("positions", List.of("CISO", "DPO"))));
            verify(auditService).log(any());
        }

        @Test
        @DisplayName("An empty list clears every position and the audit records the cleared ones")
        void emptyList_clearsThePositionsAndAuditsTheOldOnes() {
            // Arrange: a person who is the CTO.
            personMember.getPositions().add(OrganizationMemberPosition.CTO);
            OrganizationMemberUpdateRequest request = new OrganizationMemberUpdateRequest(List.of());
            when(organizationValidator.ensureMemberExists(organizationId, person.getId())).thenReturn(personMember);
            when(organizationMemberMapper.toPositionsInOrder(any())).thenCallRealMethod();
            applyPositionsOnUpdate(request);
            stubAuditLogMapper();
            when(organizationMemberRepository.save(personMember)).thenReturn(personMember);

            // Act
            organizationMemberServiceImpl.updateMember(admin, organizationId, person.getId(), request);

            // Assert
            assertTrue(personMember.getPositions().isEmpty());
            verify(auditLogMapper).toRequest(eq(organizationId), eq(admin.getId()), eq("MEMBER_UPDATED"),
                    eq("OrganizationMember"), eq(personMember.getId()), eq(Map.of("positions", List.of("CTO"))),
                    eq(Map.of("positions", List.of())));
        }

        @Test
        @DisplayName("Only an ADMIN or OWNER updates a membership, so a lower role is refused before any member is read")
        void actorBelowAdmin_throwsForbiddenAndLooksUpNoMember() {
            // Arrange
            doThrow(new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE))
                    .when(organizationValidator)
                    .ensureMemberRoleAtLeast(organizationId, admin.getId(), OrganizationMemberRole.ADMIN);

            // Act
            ForbiddenException exception = assertThrows(ForbiddenException.class,
                    () -> organizationMemberServiceImpl.updateMember(admin, organizationId,
                            person.getId(), new OrganizationMemberUpdateRequest(
                                    List.of(OrganizationMemberPosition.CISO))));

            // Assert
            assertEquals("GEN_SEC_003", exception.getErrorCode());
            verify(organizationValidator, never()).ensureMemberExists(any(), any());
            verifyNoInteractions(organizationMemberRepository, organizationMemberMapper, auditService);
        }

        @Test
        @DisplayName("A person outside the organization is not found and nothing is saved")
        void personOutsideTheOrganization_throwsNotFoundAndSavesNothing() {
            // Arrange
            when(organizationValidator.ensureMemberExists(organizationId, person.getId()))
                    .thenThrow(new NotFoundException(ExceptionDomainOrganizationError.NOT_ORGANIZATION_MEMBER_FOUND));

            // Act and Assert
            assertThrows(NotFoundException.class,
                    () -> organizationMemberServiceImpl.updateMember(admin, organizationId,
                            person.getId(), new OrganizationMemberUpdateRequest(
                                    List.of(OrganizationMemberPosition.CISO))));
            verifyNoInteractions(organizationMemberRepository, auditService);
        }
    }

    @Nested
    class AgentRefusals {

        private final UUID organizationId = UUID.randomUUID();
        private User admin;
        private User agent;
        private OrganizationMember agentMember;

        @BeforeEach
        void setUpAgent() {
            admin = User.builder().id(UUID.randomUUID()).build();
            agent = User.builder().id(UUID.randomUUID()).kind(UserKind.AGENT).build();
            agentMember = OrganizationMember.builder()
                    .user(agent)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            agentMember.setId(UUID.randomUUID());
        }

        @Test
        void removeMember_agentTarget_throwsAgentTargetRefusedAndRemovesNothing() {
            when(organizationValidator.ensureMemberExists(organizationId, agent.getId())).thenReturn(agentMember);

            ValidationException exception = assertThrows(ValidationException.class,
                    () -> organizationMemberServiceImpl.removeMember(admin, organizationId, agent.getId()));

            assertEquals("AGT_VAL_001", exception.getErrorCode());
            verify(organizationMemberRepository, never()).delete(any(OrganizationMember.class));
            verifyNoInteractions(appAccessService, applicationEventPublisher);
        }

        @Test
        void restoreMember_agentTarget_throwsAgentTargetRefusedAndRestoresNothing() {
            when(organizationMemberRepository.findDeletedByOrgIdAndUserId(organizationId, agent.getId()))
                    .thenReturn(Optional.of(agentMember));

            ValidationException exception = assertThrows(ValidationException.class,
                    () -> organizationMemberServiceImpl.restoreMember(admin, organizationId, agent.getId()));

            assertEquals("AGT_VAL_001", exception.getErrorCode());
            verify(organizationMemberRepository, never()).restoreByIdWithoutGithubLogin(any());
        }

        @Test
        void restoreMember_deletedAgentUserMissing_throwsUserNotFoundAndRestoresNothing() {
            OrganizationMember orphanMember = OrganizationMember.builder()
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.ACTIVE)
                    .build();
            orphanMember.setId(UUID.randomUUID());
            when(organizationMemberRepository.findDeletedByOrgIdAndUserId(organizationId, agent.getId()))
                    .thenReturn(Optional.of(orphanMember));

            NotFoundException exception = assertThrows(NotFoundException.class,
                    () -> organizationMemberServiceImpl.restoreMember(admin, organizationId, agent.getId()));

            assertEquals("IDN_NOT_001", exception.getErrorCode());
            verify(organizationMemberRepository, never()).restoreByIdWithoutGithubLogin(any());
            verify(loggingService).warn(any(), eq(LogLayer.SERVICE),
                    eq(OrganizationMemberServiceLogConstant.ORG_MEMBER_RESTORE_USER_MISSING),
                    eq(organizationId), eq(agent.getId()));
            verifyNoInteractions(auditService);
        }

        @Test
        void updateMemberStatus_agentTarget_throwsAgentTargetRefusedAndKeepsStatus() {
            when(organizationValidator.ensureMemberExists(organizationId, agent.getId())).thenReturn(agentMember);

            ValidationException exception = assertThrows(ValidationException.class,
                    () -> organizationMemberServiceImpl.updateMemberStatus(admin, organizationId, agent.getId(),
                            OrganizationMemberStatus.DISABLED));

            assertEquals("AGT_VAL_001", exception.getErrorCode());
            assertEquals(OrganizationMemberStatus.ACTIVE, agentMember.getStatus());
            verify(organizationMemberRepository, never()).save(any(OrganizationMember.class));
        }

        @Test
        void changeMemberRole_agentTargetToAdmin_throwsAgentTargetRefusedAndKeepsRole() {
            when(organizationValidator.ensureMemberExists(organizationId, agent.getId())).thenReturn(agentMember);

            ValidationException exception = assertThrows(ValidationException.class,
                    () -> organizationMemberServiceImpl.changeMemberRole(admin, organizationId, agent.getId(),
                            new OrganizationMemberRoleUpdateRequest(OrganizationMemberRole.ADMIN)));

            assertEquals("AGT_VAL_001", exception.getErrorCode());
            assertEquals(OrganizationMemberRole.MEMBER, agentMember.getRole());
            verify(organizationMemberRepository, never()).save(any(OrganizationMember.class));
        }

        @Test
        void updateMemberGithubLogin_agentCaller_throwsForbiddenBeforeTheRoleCheckAndSetsNothing() {
            UUID personId = UUID.randomUUID();

            ForbiddenException exception = assertThrows(ForbiddenException.class,
                    () -> organizationMemberServiceImpl.updateMemberGithubLogin(agent, organizationId, personId,
                            new OrganizationMemberGithubLoginUpdateRequest("octocat")));

            assertEquals("AGT_SEC_002", exception.getErrorCode());
            assertEquals("MEMBER_GITHUB_LOGIN", exception.getErrorValues().get("action"));
            // Refused before the role check, so the role an agent's membership holds never decides it.
            verifyNoInteractions(organizationValidator, organizationMemberRepository, auditService);
        }

        @Test
        void updateMemberGithubLogin_agentTarget_throwsAgentTargetRefusedAndSetsNothing() {
            when(organizationValidator.ensureMemberExists(organizationId, agent.getId())).thenReturn(agentMember);

            ValidationException exception = assertThrows(ValidationException.class,
                    () -> organizationMemberServiceImpl.updateMemberGithubLogin(admin, organizationId, agent.getId(),
                            new OrganizationMemberGithubLoginUpdateRequest("octocat")));

            assertEquals("AGT_VAL_001", exception.getErrorCode());
            verify(organizationMemberRepository, never()).saveAndFlush(any());
            verifyNoInteractions(auditService);
        }

        @Test
        void updateMemberPositions_agentCaller_throwsForbiddenBeforeTheRoleCheckAndSetsNothing() {
            UUID personId = UUID.randomUUID();

            ForbiddenException exception = assertThrows(ForbiddenException.class,
                    () -> organizationMemberServiceImpl.updateMember(agent, organizationId, personId,
                            new OrganizationMemberUpdateRequest(List.of(OrganizationMemberPosition.CISO))));

            assertEquals("AGT_SEC_002", exception.getErrorCode());
            assertEquals("MEMBER_UPDATE", exception.getErrorValues().get("action"));
            verifyNoInteractions(organizationValidator, organizationMemberRepository, auditService);
        }

        @Test
        void updateMemberPositions_agentTarget_throwsAgentTargetRefusedAndSetsNothing() {
            when(organizationValidator.ensureMemberExists(organizationId, agent.getId())).thenReturn(agentMember);

            ValidationException exception = assertThrows(ValidationException.class,
                    () -> organizationMemberServiceImpl.updateMember(admin, organizationId, agent.getId(),
                            new OrganizationMemberUpdateRequest(List.of(OrganizationMemberPosition.CISO))));

            assertEquals("AGT_VAL_001", exception.getErrorCode());
            assertTrue(agentMember.getPositions().isEmpty());
            verify(organizationMemberRepository, never()).save(any(OrganizationMember.class));
            verifyNoInteractions(auditService);
        }

        @Test
        void leaveOrganization_agentCaller_throwsForbiddenAndLeavesNothing() {
            ForbiddenException exception = assertThrows(ForbiddenException.class,
                    () -> organizationMemberServiceImpl.leaveOrganization(agent, organizationId));

            assertEquals("AGT_SEC_002", exception.getErrorCode());
            verifyNoInteractions(organizationValidator, organizationMemberRepository, applicationEventPublisher);
        }
    }
}
