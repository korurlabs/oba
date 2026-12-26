package com.korur.oba.shrine.identity.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.constant.service.UserServiceLogConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.AgentRole;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.exception.ExceptionDomainIdentityError;
import com.korur.oba.shrine.identity.mapper.UserMapper;
import com.korur.oba.shrine.identity.repository.UserRepository;
import com.korur.oba.shrine.identity.service.UserService;
import com.korur.oba.shrine.identity.validator.UserValidator;
import com.korur.oba.shrine.onboarding.exception.ExceptionDomainOnboardingError;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationQueryService;

/**
 * Implements write operations on user accounts that the platform runs on a user's behalf:
 * onboarding activation, the default organization, and the effects of an organization deletion or of a
 * membership that came back.
 */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UserServiceImpl.class);

    private final UserRepository userRepository;
    private final OrganizationQueryService organizationQueryService;
    private final UserValidator userValidator;
    private final UserMapper userMapper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public User activateUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException(ExceptionDomainIdentityError.NOT_USER_FOUND));

        if (user.getStatus() != UserStatus.PENDING_ONBOARDING) {
            throw new ConflictException(
                    ExceptionDomainOnboardingError.STA_ALREADY_ONBOARDED,
                    Map.of("userId", userId.toString(), "currentStatus", user.getStatus().toString()));
        }

        user.setStatus(UserStatus.ACTIVE);
        User savedUser = userRepository.save(user);

        loggingService.info(
                LOG_PREFIX,
                LogLayer.SERVICE,
                UserServiceLogConstant.USER_ACTIVATED,
                savedUser.getId());

        return savedUser;
    }

    @Override
    @Transactional
    public void setDefaultOrganization(UUID userId, UUID organizationId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException(ExceptionDomainIdentityError.NOT_USER_FOUND));

        userValidator.ensureUserIsMemberOfOrganization(userId, organizationId);

        Organization organization = organizationQueryService.getOrganizationEntityById(organizationId);

        user.setDefaultOrganization(organization);
        userRepository.save(user);

        loggingService.info(
                LOG_PREFIX,
                LogLayer.SERVICE,
                UserServiceLogConstant.USER_DEFAULT_ORG_SET,
                user.getId(),
                organizationId);
    }

    @Override
    @Transactional
    public void applyOrganizationDeletion(UUID userId, UUID organizationId) {
        // Inside the caller's transaction this returns the user already in the persistence context.
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException(ExceptionDomainIdentityError.NOT_USER_FOUND));

        List<OrganizationMember> otherMemberships = user.getOrganizationMemberships().stream()
                .filter(membership -> !membership.getOrganization().getId().equals(organizationId))
                .toList();

        // Only an active membership may become the default; a disabled one would block every request.
        Organization defaultOrganization = user.getDefaultOrganization();
        if (Objects.nonNull(defaultOrganization) && defaultOrganization.getId().equals(organizationId)) {
            Organization nextDefault = otherMemberships.stream()
                    .filter(membership -> membership.getStatus() == OrganizationMemberStatus.ACTIVE)
                    .map(OrganizationMember::getOrganization)
                    .findFirst()
                    .orElse(null);
            user.setDefaultOrganization(nextDefault);
        }

        // Only an active account goes back to onboarding, so one that was disabled stays disabled.
        if (otherMemberships.isEmpty() && user.getStatus() == UserStatus.ACTIVE) {
            user.setStatus(UserStatus.PENDING_ONBOARDING);
        }

        userRepository.save(user);

        loggingService.info(
                LOG_PREFIX,
                LogLayer.SERVICE,
                UserServiceLogConstant.USER_ORG_DELETION_APPLIED,
                user.getId(),
                organizationId);
    }

    @Override
    @Transactional
    public void applyMembershipReturn(UUID userId, UUID organizationId, OrganizationMemberStatus membershipStatus) {
        // The person whose membership came back.
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException(ExceptionDomainIdentityError.NOT_USER_FOUND));
        // Somebody who never finished onboarding still has to do it.
        boolean hasOnboarded = hasFinishedOnboarding(user);
        // The loss of the last membership had sent them back to onboarding.
        reactivate(userId, hasOnboarded);
        // It had taken their default organization away too.
        giveDefaultOrganization(userId, organizationId, hasOnboarded, membershipStatus);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, UserServiceLogConstant.USER_MEMBERSHIP_RETURN_APPLIED,
                userId, organizationId, hasOnboarded);
    }

    @Override
    @Transactional
    public User createAgentUser(String email, String name, UserAgentDetail agentDetail) {
        Organization organization = organizationQueryService.getOrganizationEntityById(agentDetail.getOrganizationId());
        User agent = User.builder()
                .email(email)
                .status(UserStatus.ACTIVE)
                .kind(UserKind.AGENT)
                .defaultOrganization(organization)
                .profile(UserProfile.builder().firstName(name).build())
                .agentDetail(agentDetail)
                .build();
        return userRepository.saveAndFlush(agent);
    }

    @Override
    @Transactional
    public User updateAgentUser(User agent, String name, AgentRole role, UserStatus status) {
        userMapper.updateAgent(agent, name, role, status);
        return userRepository.saveAndFlush(agent);
    }

    @Override
    @Transactional
    public User updateAgentOwner(User agent, UUID ownerUserId) {
        agent.getAgentDetail().setOwnerUserId(ownerUserId);
        return userRepository.saveAndFlush(agent);
    }

    @Override
    @Transactional
    public void deleteAgentUser(User agent) {
        userRepository.delete(agent);
        userRepository.flush();
    }

    /**
     * Tells whether a person ever finished onboarding, by their names. The first sign-in creates an account without
     * names, onboarding requires both, and a person can change their profile only once they are active. The names
     * stay when the status goes back, so nobody has both without having finished onboarding.
     */
    private boolean hasFinishedOnboarding(User user) {
        UserProfile profile = user.getProfile();
        // A person without any profile value is loaded without a profile.
        return profile != null && StringUtils.hasText(profile.getFirstName())
                && StringUtils.hasText(profile.getLastName());
    }

    private void reactivate(UUID userId, boolean hasOnboarded) {
        // Only a pending account changes, so one that was disabled stays disabled.
        if (hasOnboarded) {
            userRepository.changeUserStatus(userId, UserStatus.PENDING_ONBOARDING, UserStatus.ACTIVE);
        }
    }

    private void giveDefaultOrganization(UUID userId, UUID organizationId, boolean hasOnboarded,
                                         OrganizationMemberStatus membershipStatus) {
        // Only an active membership may become the default; a disabled one would block every request.
        if (hasOnboarded && membershipStatus == OrganizationMemberStatus.ACTIVE) {
            userRepository.setDefaultOrganizationIfMissing(userId, organizationId);
        }
    }
}
