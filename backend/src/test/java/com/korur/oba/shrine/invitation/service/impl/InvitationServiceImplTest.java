package com.korur.oba.shrine.invitation.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.notification.service.EmailNotificationService;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.identity.service.UserService;
import com.korur.oba.shrine.invitation.dto.request.InvitationCreateRequest;
import com.korur.oba.shrine.invitation.dto.request.InvitationDecisionRequest;
import com.korur.oba.shrine.invitation.dto.response.InvitationResponse;
import com.korur.oba.shrine.invitation.entity.Invitation;
import com.korur.oba.shrine.invitation.enums.InvitationDecision;
import com.korur.oba.shrine.invitation.enums.InvitationStatus;
import com.korur.oba.shrine.invitation.exception.ExceptionDomainInvitationError;
import com.korur.oba.shrine.invitation.mapper.InvitationMapper;
import com.korur.oba.shrine.invitation.repository.InvitationRepository;
import com.korur.oba.shrine.invitation.validator.InvitationValidator;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.exception.ExceptionDomainOrganizationError;
import com.korur.oba.shrine.organization.service.OrganizationMemberService;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;
import com.korur.oba.shrine.organization.validator.OrganizationEmailPolicyValidator;

@ExtendWith(MockitoExtension.class)
class InvitationServiceImplTest {

    @Mock
    private InvitationRepository invitationRepository;

    @Mock
    private InvitationMapper invitationMapper;

    @Mock
    private InvitationValidator invitationValidator;

    @Mock
    private OrganizationQueryService organizationQueryService;

    @Mock
    private OrganizationMemberService organizationMemberService;

    @Mock
    private com.korur.oba.shrine.organization.repository.OrganizationMemberRepository organizationMemberRepository;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private UserService userService;

    @Mock
    private EmailNotificationService emailNotificationService;

    @Mock
    private LoggingService loggingService;

    @Mock
    private OrganizationEmailPolicyValidator organizationEmailPolicyValidator;

    // Real instance: which users an agent refusal applies to is behaviour under test. Its user lookup is
    // not a field, so it is never injected in place of the service's own.
    @Spy
    private AgentValidator agentValidator = new AgentValidator(mock(UserQueryService.class), new LoggingService());

    @InjectMocks
    private InvitationServiceImpl invitationServiceImpl;

    // ── Shared helpers ────────────────────────────────────────────────────────

    private User stubUser(String email) {
        UserProfile profile = UserProfile.builder()
                .firstName("Jane")
                .lastName("Doe")
                .build();
        User user = User.builder()
                .email(email)
                .profile(profile)
                .build();
        user.setId(UUID.randomUUID());
        return user;
    }

    private Organization stubOrganization() {
        Organization org = Organization.builder().name("Acme Corp").build();
        org.setId(UUID.randomUUID());
        return org;
    }

    private Invitation stubPendingInvitation(Organization org, User invitedBy, String email) {
        Invitation invitation = Invitation.builder()
                .organization(org)
                .email(email)
                .role(OrganizationMemberRole.MEMBER)
                .status(InvitationStatus.PENDING)
                .invitedBy(invitedBy)
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        invitation.setId(UUID.randomUUID());
        return invitation;
    }

    private InvitationResponse stubResponse(UUID invitationId) {
        return new InvitationResponse(
                invitationId, UUID.randomUUID(), "Acme Corp",
                "invitee@example.com", OrganizationMemberRole.MEMBER,
                InvitationStatus.PENDING, "admin@example.com",
                null, Instant.now().plusSeconds(3600), null, Instant.now());
    }

    // ── AgentRefusals ─────────────────────────────────────────────────────────

    @Nested
    class AgentRefusals {

        private User agentUser(String email) {
            User agent = stubUser(email);
            agent.setKind(UserKind.AGENT);
            return agent;
        }

        @Test
        void createInvitation_inviteeIsAnAgent_throwsAgentTargetRefusedAndInvitesNobody() {
            User currentUser = stubUser("admin@example.com");
            UUID organizationId = UUID.randomUUID();
            String agentEmail = "agent-" + UUID.randomUUID() + "@agents.oba.invalid";
            InvitationCreateRequest request = new InvitationCreateRequest(agentEmail, OrganizationMemberRole.ADMIN);
            when(userQueryService.findUserByEmail(agentEmail)).thenReturn(Optional.of(agentUser(agentEmail)));

            ValidationException exception = assertThrows(ValidationException.class, () ->
                    invitationServiceImpl.createInvitation(currentUser, organizationId, request));

            assertEquals("AGT_VAL_001", exception.getErrorCode());
            assertEquals("INVITATION_CREATE", exception.getErrorValues().get("action"));
            verify(invitationRepository, never()).save(any());
            verifyNoInteractions(emailNotificationService);
        }

        @Test
        void processDecision_agentAcceptsAnInvitation_throwsAgentActionRefusedAndJoinsNothing() {
            User agent = agentUser("agent-" + UUID.randomUUID() + "@agents.oba.invalid");
            InvitationDecisionRequest request = new InvitationDecisionRequest(UUID.randomUUID(), InvitationDecision.ACCEPT);

            ForbiddenException exception = assertThrows(ForbiddenException.class, () ->
                    invitationServiceImpl.processDecision(agent, request));

            assertEquals("AGT_SEC_002", exception.getErrorCode());
            assertEquals("INVITATION_DECIDE", exception.getErrorValues().get("action"));
            verifyNoInteractions(invitationRepository, organizationMemberRepository, organizationMemberService,
                    userService);
        }
    }

    // ── CreateInvitation ──────────────────────────────────────────────────────

    @Nested
    class CreateInvitation {

        @Test
        void validRequest_createsPendingInvitationWithExpiryAndSendsEmail() {
            // Arrange
            User currentUser = stubUser("admin@example.com");
            UUID organizationId = UUID.randomUUID();
            InvitationCreateRequest request = new InvitationCreateRequest("invitee@example.com", OrganizationMemberRole.MEMBER);

            Organization organization = stubOrganization();
            organization.setId(organizationId);

            Invitation savedInvitation = stubPendingInvitation(organization, currentUser, "invitee@example.com");
            InvitationResponse expectedResponse = stubResponse(savedInvitation.getId());

            when(userQueryService.findUserByEmail(request.email())).thenReturn(Optional.empty());
            when(organizationQueryService.getOrganizationEntityById(organizationId)).thenReturn(organization);
            when(invitationRepository.save(any(Invitation.class))).thenReturn(savedInvitation);
            when(invitationMapper.toResponse(savedInvitation)).thenReturn(expectedResponse);

            // Act
            InvitationResponse result = invitationServiceImpl.createInvitation(currentUser, organizationId, request);

            // Assert
            assertNotNull(result);
            assertEquals(expectedResponse.id(), result.id());

            ArgumentCaptor<Invitation> invitationCaptor = ArgumentCaptor.forClass(Invitation.class);
            verify(invitationRepository).save(invitationCaptor.capture());
            Invitation captured = invitationCaptor.getValue();
            assertEquals(InvitationStatus.PENDING, captured.getStatus());
            assertNotNull(captured.getExpiresAt());
            assertEquals("invitee@example.com", captured.getEmail());

            verify(emailNotificationService).sendEmail(any());
        }

        @Test
        void existingActiveMember_throwsValidationException() {
            // Arrange
            User currentUser = stubUser("admin@example.com");
            UUID organizationId = UUID.randomUUID();
            InvitationCreateRequest request = new InvitationCreateRequest("member@example.com", OrganizationMemberRole.MEMBER);

            User existingUser = stubUser("member@example.com");
            when(userQueryService.findUserByEmail(request.email())).thenReturn(Optional.of(existingUser));

            doThrow(new ValidationException(ExceptionDomainInvitationError.VAL_ALREADY_MEMBER))
                    .when(invitationValidator).ensureNotAlreadyMember(organizationId, existingUser.getId());

            // Act & Assert
            ValidationException exception = assertThrows(ValidationException.class, () ->
                    invitationServiceImpl.createInvitation(currentUser, organizationId, request));

            assertEquals(ExceptionDomainInvitationError.VAL_ALREADY_MEMBER.getCode(), exception.getErrorCode());
            verify(invitationRepository, never()).save(any());
        }

        @Test
        void pendingInvitationAlreadyExists_throwsValidationException() {
            // Arrange
            User currentUser = stubUser("admin@example.com");
            UUID organizationId = UUID.randomUUID();
            InvitationCreateRequest request = new InvitationCreateRequest("invitee@example.com", OrganizationMemberRole.MEMBER);

            when(userQueryService.findUserByEmail(request.email())).thenReturn(Optional.empty());
            doThrow(new ValidationException(ExceptionDomainInvitationError.VAL_PENDING_INVITATION_EXISTS))
                    .when(invitationValidator).ensureNoPendingInvitation(organizationId, request.email());

            // Act & Assert
            ValidationException exception = assertThrows(ValidationException.class, () ->
                    invitationServiceImpl.createInvitation(currentUser, organizationId, request));

            assertEquals(ExceptionDomainInvitationError.VAL_PENDING_INVITATION_EXISTS.getCode(), exception.getErrorCode());
            verify(invitationRepository, never()).save(any());
        }

        @Test
        void inviterEmailMatchesRequestEmail_throwsValidationException() {
            // Arrange
            User currentUser = stubUser("self@example.com");
            UUID organizationId = UUID.randomUUID();
            InvitationCreateRequest request = new InvitationCreateRequest("self@example.com", OrganizationMemberRole.MEMBER);

            doThrow(new ValidationException(ExceptionDomainInvitationError.VAL_CANNOT_INVITE_SELF))
                    .when(invitationValidator).ensureCannotInviteSelf(currentUser, request.email());

            // Act & Assert
            ValidationException exception = assertThrows(ValidationException.class, () ->
                    invitationServiceImpl.createInvitation(currentUser, organizationId, request));

            assertEquals(ExceptionDomainInvitationError.VAL_CANNOT_INVITE_SELF.getCode(), exception.getErrorCode());
            verify(invitationRepository, never()).save(any());
        }

        @Test
        void roleIsOwner_throwsValidationException() {
            // Arrange
            User currentUser = stubUser("admin@example.com");
            UUID organizationId = UUID.randomUUID();
            InvitationCreateRequest request = new InvitationCreateRequest("invitee@example.com", OrganizationMemberRole.OWNER);

            doThrow(new ValidationException(ExceptionDomainInvitationError.VAL_CANNOT_INVITE_AS_OWNER))
                    .when(invitationValidator).ensureRoleNotOwner(OrganizationMemberRole.OWNER);

            // Act & Assert
            ValidationException exception = assertThrows(ValidationException.class, () ->
                    invitationServiceImpl.createInvitation(currentUser, organizationId, request));

            assertEquals(ExceptionDomainInvitationError.VAL_CANNOT_INVITE_AS_OWNER.getCode(), exception.getErrorCode());
            verify(invitationRepository, never()).save(any());
        }

        @ParameterizedTest
        @EnumSource(value = ExceptionDomainOrganizationError.class,
                names = {"VAL_MEMBER_EMAIL_DOMAIN_NOT_ALLOWED", "VAL_GUEST_EMAIL_DOMAIN_NOT_ALLOWED", "VAL_GUESTS_NOT_ACCEPTED"})
        @DisplayName("An invitation the e-mail policy refuses for its role throws the policy's code and saves and sends nothing")
        void createRefusedByPolicy_throwsItsCodeAndSavesNothing(ExceptionDomainOrganizationError refusal) {
            // Arrange
            User currentUser = stubUser("admin@korur.com");
            UUID organizationId = UUID.randomUUID();
            InvitationCreateRequest request = new InvitationCreateRequest("x@gmail.com", OrganizationMemberRole.GUEST);
            doThrow(new ValidationException(refusal)).when(organizationEmailPolicyValidator)
                    .ensureEmailAllowedForRole(organizationId, "x@gmail.com", OrganizationMemberRole.GUEST);

            // Act
            ValidationException exception = assertThrows(ValidationException.class,
                    () -> invitationServiceImpl.createInvitation(currentUser, organizationId, request));

            // Assert
            assertEquals(refusal.getCode(), exception.getErrorCode());
            verify(invitationRepository, never()).save(any(Invitation.class));
            verify(emailNotificationService, never()).sendEmail(any());
        }
    }

    // ── ProcessDecision ───────────────────────────────────────────────────────

    @Nested
    class ProcessDecision {

        @Test
        void acceptPendingInvitation_setsStatusAcceptedAndCreatesMember() {
            // Arrange
            User user = stubUser("invitee@example.com");
            user.setDefaultOrganization(null);

            Organization org = stubOrganization();
            Invitation invitation = stubPendingInvitation(org, stubUser("admin@example.com"), "invitee@example.com");
            invitation.setExpiresAt(Instant.now().plusSeconds(3600));

            InvitationDecisionRequest request = new InvitationDecisionRequest(invitation.getId(), InvitationDecision.ACCEPT);
            InvitationResponse expectedResponse = stubResponse(invitation.getId());

            when(invitationRepository.findByIdInLiveOrganization(invitation.getId())).thenReturn(Optional.of(invitation));
            when(organizationMemberRepository.findDeletedByOrgIdAndUserId(org.getId(), user.getId()))
                    .thenReturn(Optional.empty());
            when(invitationRepository.save(invitation)).thenReturn(invitation);
            when(invitationMapper.toResponse(invitation)).thenReturn(expectedResponse);

            // Act
            InvitationResponse result = invitationServiceImpl.processDecision(user, request);

            // Assert
            assertNotNull(result);
            assertEquals(InvitationStatus.ACCEPTED, invitation.getStatus());
            assertNotNull(invitation.getAcceptedAt());
            verify(organizationMemberService).saveMember(any());
            verify(userService).setDefaultOrganization(user.getId(), org.getId());
        }

        @Test
        void acceptWithRemovedMembership_restoresItWithTheInvitedRoleAndWithoutItsGithubLogin() {
            // Arrange
            User user = stubUser("invitee@example.com");
            Organization org = stubOrganization();
            Invitation invitation = stubPendingInvitation(org, stubUser("admin@example.com"), "invitee@example.com");
            invitation.setRole(OrganizationMemberRole.ADMIN);
            InvitationDecisionRequest request = new InvitationDecisionRequest(invitation.getId(), InvitationDecision.ACCEPT);

            // The removed membership still holds the login it had, which another member may hold by now.
            OrganizationMember removed = OrganizationMember.builder()
                    .organization(org)
                    .user(user)
                    .role(OrganizationMemberRole.MEMBER)
                    .status(OrganizationMemberStatus.DISABLED)
                    .githubLogin("octocat")
                    .build();
            removed.setId(UUID.randomUUID());

            when(invitationRepository.findByIdInLiveOrganization(invitation.getId())).thenReturn(Optional.of(invitation));
            when(organizationMemberRepository.findDeletedByOrgIdAndUserId(org.getId(), user.getId()))
                    .thenReturn(Optional.of(removed));
            when(organizationMemberRepository.findById(removed.getId())).thenReturn(Optional.of(removed));
            when(invitationRepository.save(invitation)).thenReturn(invitation);
            when(invitationMapper.toResponse(invitation)).thenReturn(stubResponse(invitation.getId()));

            // Act
            invitationServiceImpl.processDecision(user, request);

            // Assert
            // Through the member service, which audits the cleared login with the person accepting as actor.
            verify(organizationMemberService).restoreMemberWithoutGithubLogin(user, org.getId(), removed);
            verify(organizationMemberRepository, never()).restoreByIdWithoutGithubLogin(any());
            verify(organizationMemberRepository).save(removed);
            assertEquals(OrganizationMemberRole.ADMIN, removed.getRole());
            assertEquals(OrganizationMemberStatus.ACTIVE, removed.getStatus());
            assertNull(removed.getGithubLogin());
            verify(organizationMemberService, never()).saveMember(any());
        }

        @Test
        void acceptPendingInvitationWithExistingDefaultOrg_doesNotOverrideDefaultOrg() {
            // Arrange
            User user = stubUser("invitee@example.com");
            Organization existingDefaultOrg = stubOrganization();
            user.setDefaultOrganization(existingDefaultOrg);

            Organization invitedOrg = stubOrganization();
            Invitation invitation = stubPendingInvitation(invitedOrg, stubUser("admin@example.com"), "invitee@example.com");
            invitation.setExpiresAt(Instant.now().plusSeconds(3600));

            InvitationDecisionRequest request = new InvitationDecisionRequest(invitation.getId(), InvitationDecision.ACCEPT);

            when(invitationRepository.findByIdInLiveOrganization(invitation.getId())).thenReturn(Optional.of(invitation));
            when(organizationMemberRepository.findDeletedByOrgIdAndUserId(invitedOrg.getId(), user.getId()))
                    .thenReturn(Optional.empty());
            when(invitationRepository.save(invitation)).thenReturn(invitation);
            when(invitationMapper.toResponse(invitation)).thenReturn(stubResponse(invitation.getId()));

            // Act
            invitationServiceImpl.processDecision(user, request);

            // Assert
            verify(userService, never()).setDefaultOrganization(any(), any());
        }

        @Test
        void declinePendingInvitation_setsStatusDeclinedAndDeclinedAt() {
            // Arrange
            User user = stubUser("invitee@example.com");
            Organization org = stubOrganization();
            Invitation invitation = stubPendingInvitation(org, stubUser("admin@example.com"), "invitee@example.com");
            invitation.setExpiresAt(Instant.now().plusSeconds(3600));

            InvitationDecisionRequest request = new InvitationDecisionRequest(invitation.getId(), InvitationDecision.DECLINE);
            InvitationResponse expectedResponse = stubResponse(invitation.getId());

            when(invitationRepository.findByIdInLiveOrganization(invitation.getId())).thenReturn(Optional.of(invitation));
            when(invitationRepository.save(invitation)).thenReturn(invitation);
            when(invitationMapper.toResponse(invitation)).thenReturn(expectedResponse);

            // Act
            InvitationResponse result = invitationServiceImpl.processDecision(user, request);

            // Assert
            assertNotNull(result);
            assertEquals(InvitationStatus.DECLINED, invitation.getStatus());
            assertNotNull(invitation.getDeclinedAt());
            verify(organizationMemberService, never()).saveMember(any());
        }

        @Test
        void expiredInvitationOnAccess_marksExpiredAndThrowsValidationException() {
            // Arrange
            User user = stubUser("invitee@example.com");
            Organization org = stubOrganization();
            Invitation invitation = stubPendingInvitation(org, stubUser("admin@example.com"), "invitee@example.com");
            invitation.setExpiresAt(Instant.now().minusSeconds(1));

            InvitationDecisionRequest request = new InvitationDecisionRequest(invitation.getId(), InvitationDecision.ACCEPT);

            when(invitationRepository.findByIdInLiveOrganization(invitation.getId())).thenReturn(Optional.of(invitation));
            when(invitationRepository.save(invitation)).thenReturn(invitation);

            // Act & Assert
            ValidationException exception = assertThrows(ValidationException.class, () ->
                    invitationServiceImpl.processDecision(user, request));

            assertEquals(ExceptionDomainInvitationError.VAL_INVITATION_EXPIRED.getCode(), exception.getErrorCode());
            assertEquals(InvitationStatus.EXPIRED, invitation.getStatus());
            verify(invitationRepository).save(invitation);
            verify(organizationMemberService, never()).saveMember(any());
        }

        @Test
        void alreadyAcceptedInvitation_throwsValidationException() {
            // Arrange
            User user = stubUser("invitee@example.com");
            UUID invitationId = UUID.randomUUID();
            InvitationDecisionRequest request = new InvitationDecisionRequest(invitationId, InvitationDecision.ACCEPT);

            Invitation invitation = Invitation.builder()
                    .status(InvitationStatus.ACCEPTED)
                    .email("invitee@example.com")
                    .build();
            invitation.setId(invitationId);

            when(invitationRepository.findByIdInLiveOrganization(invitationId)).thenReturn(Optional.of(invitation));
            doThrow(new ValidationException(ExceptionDomainInvitationError.VAL_INVITATION_ALREADY_ACCEPTED))
                    .when(invitationValidator).ensureInvitationIsActionable(invitation);

            // Act & Assert
            ValidationException exception = assertThrows(ValidationException.class, () ->
                    invitationServiceImpl.processDecision(user, request));

            assertEquals(ExceptionDomainInvitationError.VAL_INVITATION_ALREADY_ACCEPTED.getCode(), exception.getErrorCode());
        }

        @Test
        void revokedInvitation_throwsValidationException() {
            // Arrange
            User user = stubUser("invitee@example.com");
            UUID invitationId = UUID.randomUUID();
            InvitationDecisionRequest request = new InvitationDecisionRequest(invitationId, InvitationDecision.ACCEPT);

            Invitation invitation = Invitation.builder()
                    .status(InvitationStatus.REVOKED)
                    .email("invitee@example.com")
                    .build();
            invitation.setId(invitationId);

            when(invitationRepository.findByIdInLiveOrganization(invitationId)).thenReturn(Optional.of(invitation));
            doThrow(new ValidationException(ExceptionDomainInvitationError.VAL_INVITATION_REVOKED))
                    .when(invitationValidator).ensureInvitationIsActionable(invitation);

            // Act & Assert
            ValidationException exception = assertThrows(ValidationException.class, () ->
                    invitationServiceImpl.processDecision(user, request));

            assertEquals(ExceptionDomainInvitationError.VAL_INVITATION_REVOKED.getCode(), exception.getErrorCode());
        }

        @Test
        void invitationEmailDoesNotMatchUser_throwsValidationException() {
            // Arrange
            User user = stubUser("other@example.com");
            UUID invitationId = UUID.randomUUID();
            InvitationDecisionRequest request = new InvitationDecisionRequest(invitationId, InvitationDecision.ACCEPT);

            Invitation invitation = Invitation.builder()
                    .status(InvitationStatus.PENDING)
                    .email("invitee@example.com")
                    .build();
            invitation.setId(invitationId);

            when(invitationRepository.findByIdInLiveOrganization(invitationId)).thenReturn(Optional.of(invitation));
            doThrow(new ValidationException(ExceptionDomainInvitationError.VAL_EMAIL_MISMATCH))
                    .when(invitationValidator).ensureInvitationBelongsToUser(invitation, user.getEmail());

            // Act & Assert
            ValidationException exception = assertThrows(ValidationException.class, () ->
                    invitationServiceImpl.processDecision(user, request));

            assertEquals(ExceptionDomainInvitationError.VAL_EMAIL_MISMATCH.getCode(), exception.getErrorCode());
        }

        @Test
        void invitationNotFound_throwsNotFoundException() {
            // Arrange
            User user = stubUser("invitee@example.com");
            UUID invitationId = UUID.randomUUID();
            InvitationDecisionRequest request = new InvitationDecisionRequest(invitationId, InvitationDecision.ACCEPT);

            when(invitationRepository.findByIdInLiveOrganization(invitationId)).thenReturn(Optional.empty());

            // Act & Assert
            NotFoundException exception = assertThrows(NotFoundException.class, () ->
                    invitationServiceImpl.processDecision(user, request));

            assertEquals(ExceptionDomainInvitationError.NOT_INVITATION_FOUND.getCode(), exception.getErrorCode());
        }

        @ParameterizedTest
        @EnumSource(value = ExceptionDomainOrganizationError.class,
                names = {"VAL_MEMBER_EMAIL_DOMAIN_NOT_ALLOWED", "VAL_GUEST_EMAIL_DOMAIN_NOT_ALLOWED", "VAL_GUESTS_NOT_ACCEPTED"})
        @DisplayName("Accepting an invitation the e-mail policy now refuses throws the policy's code and leaves the invitation pending")
        void acceptRefusedByPolicy_throwsItsCodeAndLeavesTheInvitationPending(ExceptionDomainOrganizationError refusal) {
            // Arrange
            User user = stubUser("invitee@gmail.com");
            Organization org = stubOrganization();
            Invitation invitation = stubPendingInvitation(org, stubUser("admin@korur.com"), "invitee@gmail.com");
            invitation.setRole(OrganizationMemberRole.GUEST);
            InvitationDecisionRequest request = new InvitationDecisionRequest(invitation.getId(), InvitationDecision.ACCEPT);
            when(invitationRepository.findByIdInLiveOrganization(invitation.getId())).thenReturn(Optional.of(invitation));
            doThrow(new ValidationException(refusal)).when(organizationEmailPolicyValidator)
                    .ensureEmailAllowedForRole(org.getId(), "invitee@gmail.com", OrganizationMemberRole.GUEST);

            // Act
            ValidationException exception = assertThrows(ValidationException.class,
                    () -> invitationServiceImpl.processDecision(user, request));

            // Assert
            assertEquals(refusal.getCode(), exception.getErrorCode());
            assertEquals(InvitationStatus.PENDING, invitation.getStatus());
            assertNull(invitation.getAcceptedAt());
            verify(invitationRepository, never()).save(any(Invitation.class));
            verify(organizationMemberService, never()).saveMember(any());
        }

        @Test
        @DisplayName("Declining an invitation is not checked against the e-mail policy, so a tightened policy never blocks it")
        void declineWithTightenedPolicy_isNotCheckedAndDeclines() {
            // Arrange
            User user = stubUser("invitee@gmail.com");
            Organization org = stubOrganization();
            Invitation invitation = stubPendingInvitation(org, stubUser("admin@korur.com"), "invitee@gmail.com");
            InvitationDecisionRequest request = new InvitationDecisionRequest(invitation.getId(), InvitationDecision.DECLINE);
            when(invitationRepository.findByIdInLiveOrganization(invitation.getId())).thenReturn(Optional.of(invitation));
            when(invitationRepository.save(invitation)).thenReturn(invitation);
            when(invitationMapper.toResponse(invitation)).thenReturn(stubResponse(invitation.getId()));

            // Act
            invitationServiceImpl.processDecision(user, request);

            // Assert
            assertEquals(InvitationStatus.DECLINED, invitation.getStatus());
            verifyNoInteractions(organizationEmailPolicyValidator);
        }
    }

    // ── RevokeInvitation ──────────────────────────────────────────────────────

    @Nested
    class RevokeInvitation {

        @Test
        void adminRevokesOwnOrgPendingInvitation_setsStatusRevoked() {
            // Arrange
            User admin = stubUser("admin@example.com");
            UUID organizationId = UUID.randomUUID();

            Organization org = stubOrganization();
            org.setId(organizationId);

            Invitation invitation = stubPendingInvitation(org, admin, "invitee@example.com");

            when(invitationRepository.findByIdInLiveOrganization(invitation.getId())).thenReturn(Optional.of(invitation));
            when(invitationRepository.save(invitation)).thenReturn(invitation);

            // Act
            invitationServiceImpl.revokeInvitation(organizationId, invitation.getId());

            // Assert
            assertEquals(InvitationStatus.REVOKED, invitation.getStatus());
            verify(invitationRepository).save(invitation);
        }

        @Test
        void invitationNotFound_throwsNotFoundException() {
            // Arrange
            User admin = stubUser("admin@example.com");
            UUID organizationId = UUID.randomUUID();
            UUID invitationId = UUID.randomUUID();

            when(invitationRepository.findByIdInLiveOrganization(invitationId)).thenReturn(Optional.empty());

            // Act & Assert
            NotFoundException exception = assertThrows(NotFoundException.class, () ->
                    invitationServiceImpl.revokeInvitation(organizationId, invitationId));

            assertEquals(ExceptionDomainInvitationError.NOT_INVITATION_FOUND.getCode(), exception.getErrorCode());
        }

        @Test
        void invitationBelongsToDifferentOrg_throwsForbiddenException() {
            // Arrange
            User admin = stubUser("admin@example.com");
            UUID organizationId = UUID.randomUUID();

            Organization differentOrg = stubOrganization();
            // differentOrg has a different ID from organizationId

            Invitation invitation = stubPendingInvitation(differentOrg, admin, "invitee@example.com");

            when(invitationRepository.findByIdInLiveOrganization(invitation.getId())).thenReturn(Optional.of(invitation));

            // Act & Assert
            assertThrows(com.korur.oba.dojo.exception.internal.auth.ForbiddenException.class, () ->
                    invitationServiceImpl.revokeInvitation(organizationId, invitation.getId()));

            verify(invitationRepository, never()).save(any());
        }

        @Test
        void invitationNotPending_throwsValidationException() {
            // Arrange
            User admin = stubUser("admin@example.com");
            UUID organizationId = UUID.randomUUID();

            Organization org = stubOrganization();
            org.setId(organizationId);

            Invitation invitation = Invitation.builder()
                    .organization(org)
                    .email("invitee@example.com")
                    .role(OrganizationMemberRole.MEMBER)
                    .status(InvitationStatus.ACCEPTED)
                    .invitedBy(admin)
                    .build();
            invitation.setId(UUID.randomUUID());

            when(invitationRepository.findByIdInLiveOrganization(invitation.getId())).thenReturn(Optional.of(invitation));
            doThrow(new ValidationException(ExceptionDomainInvitationError.VAL_INVITATION_NOT_PENDING))
                    .when(invitationValidator).ensureInvitationIsPending(invitation);

            // Act & Assert
            ValidationException exception = assertThrows(ValidationException.class, () ->
                    invitationServiceImpl.revokeInvitation(organizationId, invitation.getId()));

            assertEquals(ExceptionDomainInvitationError.VAL_INVITATION_NOT_PENDING.getCode(), exception.getErrorCode());
        }
    }

    // ── RevokePendingInvitationsOfOrganization ────────────────────────────────

    @Nested
    class RevokePendingInvitationsOfOrganization {

        @Test
        void organizationBeingDeleted_revokesItsPendingInvitationsAsOfNow() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            Instant before = Instant.now();

            // Act
            invitationServiceImpl.revokePendingInvitationsOfOrganization(organizationId);

            // Assert
            ArgumentCaptor<Instant> revokedAt = ArgumentCaptor.forClass(Instant.class);
            verify(invitationRepository).revokePendingByOrganizationId(eq(organizationId), revokedAt.capture());
            assertFalse(revokedAt.getValue().isBefore(before));
            verify(invitationRepository, never()).save(any());
        }
    }
}
