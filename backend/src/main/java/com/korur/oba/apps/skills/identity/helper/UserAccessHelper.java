package com.korur.oba.apps.skills.identity.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.skills.identity.constant.IdentityConstant;
import com.korur.oba.apps.skills.identity.constant.service.UserServiceLogConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;

/**
 * The "ADMIN or self" rule of actions on a user's data: the caller is an ADMIN or OWNER of the
 * organization, or the user acted on. An agent's work follows the same rule with the agent's owner in
 * place of the user, since the owner answers for what the agent does.
 */
@Component
@RequiredArgsConstructor
public class UserAccessHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(UserAccessHelper.class);

    private final OrganizationAccessQueryService organizationAccessQueryService;
    private final UserQueryService userQueryService;
    private final LoggingService loggingService;

    /**
     * Passes when the actor is the target user or holds at least ADMIN in its organization. The
     * caller resolves the target within the organization first, so an id outside it answers 404
     * before this check can answer 403.
     *
     * @param actor          the signed-in user
     * @param organizationId the organization of the request
     * @param targetUserId   the user whose data is acted on
     * @throws ForbiddenException with GEN_SEC_003 and {requiredRole, actualRole, userId} otherwise
     */
    public void requireAdminOrSelf(User actor, UUID organizationId, UUID targetUserId) {
        if (actor.getId().equals(targetUserId)) {
            return;
        }
        OrganizationMemberRole role = organizationAccessQueryService.verifyTenantAccess(actor, organizationId).getRole();
        if (role.isAtLeast(OrganizationMemberRole.ADMIN)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, UserServiceLogConstant.ADMIN_OR_SELF_REQUIRED,
                actor.getId(), role, targetUserId);
        throw new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE,
                Map.of(IdentityConstant.FIELD_REQUIRED_ROLE, OrganizationMemberRole.ADMIN.name(),
                        IdentityConstant.FIELD_ACTUAL_ROLE, role.name(),
                        IdentityConstant.FIELD_USER_ID, targetUserId.toString()));
    }

    /**
     * Passes when the actor holds at least ADMIN in the organization.
     *
     * @param actor          the signed-in user
     * @param organizationId the organization of the request
     * @throws ForbiddenException with GEN_SEC_003 and {requiredRole, actualRole} otherwise
     */
    public void requireAdmin(User actor, UUID organizationId) {
        OrganizationMemberRole role = organizationAccessQueryService.verifyTenantAccess(actor, organizationId).getRole();
        if (role.isAtLeast(OrganizationMemberRole.ADMIN)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, UserServiceLogConstant.ADMIN_REQUIRED,
                actor.getId(), role, organizationId);
        throw new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE,
                Map.of(IdentityConstant.FIELD_REQUIRED_ROLE, OrganizationMemberRole.ADMIN.name(),
                        IdentityConstant.FIELD_ACTUAL_ROLE, role.name()));
    }

    /**
     * Passes when the actor owns one of the agents now or holds at least ADMIN in the organization. The
     * owner is read from the agent at the time of the call, so a person who handed an agent over no longer
     * acts on its work, and an agent of another organization or one that is gone has no owner here.
     *
     * @param actor          the signed-in user
     * @param organizationId the organization of the request
     * @param agentUserIds   the agents whose work is acted on; empty leaves the ADMIN check alone
     * @throws ForbiddenException with GEN_SEC_003 and {requiredRole, actualRole} otherwise
     */
    public void requireAdminOrAgentOwner(User actor, UUID organizationId, Collection<UUID> agentUserIds) {
        for (UUID agentUserId : agentUserIds) {
            Optional<User> agent = agentUserId == null
                    ? Optional.empty()
                    : userQueryService.findAgent(organizationId, agentUserId);
            if (agent.isPresent() && ownsAgent(actor, agent.get())) {
                return;
            }
        }
        requireAdmin(actor, organizationId);
    }

    /**
     * Tells whether the actor owns the agent now, the owner part of the rule above. Callers that list what
     * an actor may act on use it with an agent they found in the organization.
     *
     * @param actor the signed-in user
     * @param agent the agent user
     * @return true when the agent's current owner is the actor
     */
    public static boolean ownsAgent(User actor, User agent) {
        return agent.getAgentDetail() != null
                && Objects.equals(actor.getId(), agent.getAgentDetail().getOwnerUserId());
    }

    /**
     * The agents of the organization the actor owns now, by {@link #ownsAgent}. A list that shows an agent's
     * work only to its owner filters by these ids, so it shows what {@link #requireAdminOrAgentOwner} lets
     * the actor open one at a time.
     *
     * @param actor          the signed-in user
     * @param organizationId the organization of the request
     * @return the ids of the organization's agents whose current owner is the actor; empty when none
     */
    public Set<UUID> findOwnedAgentIds(User actor, UUID organizationId) {
        return userQueryService.getAgentsOfOrganization(organizationId).stream()
                .filter((User agent) -> ownsAgent(actor, agent))
                .map(User::getId)
                .collect(Collectors.toSet());
    }
}
