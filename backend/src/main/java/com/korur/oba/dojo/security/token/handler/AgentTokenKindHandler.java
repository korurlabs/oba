package com.korur.oba.dojo.security.token.handler;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.dojo.security.token.constant.AgentTokenKindHandlerLogConstant;
import com.korur.oba.dojo.security.token.dto.ApiTokenBodyLimit;
import com.korur.oba.dojo.security.token.dto.ApiTokenEndpoint;
import com.korur.oba.dojo.security.token.dto.ApiTokenPrincipal;
import com.korur.oba.dojo.security.token.dto.ApiTokenRateLimit;
import com.korur.oba.dojo.security.token.dto.ApiTokenRefusedPaths;
import com.korur.oba.dojo.security.token.dto.UserApiTokenPrincipal;
import com.korur.oba.dojo.security.token.entity.ApiToken;
import com.korur.oba.dojo.security.token.enums.ApiTokenKind;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * The agent token: the bearer credential of a ROUTINE agent's hosted session, acting as the agent user in
 * the agent's organization.
 *
 * It reserves no path: the agent may call what its MEMBER role and app grants allow, which the request
 * access check applies to every annotated handler. Skills is the exception
 * ({@link SecurityConstant#AGENT_TOKEN_REFUSED_SKILLS_PATH}), refused with 403 AGT_SEC_002 whatever the grants:
 * its web API holds every member's transcripts and the lessons and plan feedback that reach people's
 * sessions, so a run steered by text it read must not change or read them. An agent reaches Skills only
 * through a machine token an admin registered for it. Kazan's GitHub pull request reads are refused the same
 * way ({@link SecurityConstant#AGENT_TOKEN_REFUSED_KAZAN_GITHUB_PATH}): they list the pull requests of every
 * repository of the organization, and no agent flow needs them. So are Kazan's pull request shares
 * ({@link SecurityConstant#AGENT_TOKEN_REFUSED_KAZAN_PULL_REQUEST_SHARES_PATH}): a preview or a new share runs
 * the same GitHub read, and the list and get show every pull request shared in the organization, so an agent
 * token can neither read, create, edit nor delete a share. The server itself shares the pull request of an
 * agent's BUILD run, in {@link com.korur.oba.apps.kazan.pullrequest.listener.AgentPullRequestShareListener}.
 * Chat ({@link SecurityConstant#AGENT_TOKEN_REFUSED_KAZAN_CHAT_PATH} and
 * {@link SecurityConstant#AGENT_TOKEN_REFUSED_CHAT_PATH}) and daily updates
 * ({@link SecurityConstant#AGENT_TOKEN_REFUSED_KAZAN_UPDATES_PATH}) are refused too: a run steered by text it
 * read could post the ticket, plan feedback or repository code where every member reads it. The server posts
 * the agent's notices, replies and daily update card through
 * {@link com.korur.oba.apps.chat.service.ChatMessageService} and
 * {@link com.korur.oba.apps.chat.service.ChatThreadService}, not through these paths.
 * Each of the five refusals names its own action, so the caller and the log tell which area was refused.
 * The only unannotated handler it may call is reading
 * its own user ({@link SecurityConstant#AGENT_TOKEN_EXEMPT_ENDPOINTS}), which skips that check, so the
 * principal is built only after this handler has found the user to be an ACTIVE agent of the token's
 * organization, with an ACTIVE membership in an ACTIVE organization. A disabled or deleted agent's token
 * is therefore refused at once, with the one 401 of the kind.
 *
 * Each token has a request budget ({@link SecurityConstant#AGENT_TOKEN_REQUESTS_PER_MINUTE}), refused with
 * 429 AGT_SEC_003 once spent, because the hosted session reads text other people write and a steered or
 * looping run must not load the API for everyone else.
 */
@Component
@RequiredArgsConstructor
public class AgentTokenKindHandler implements ApiTokenKindHandler {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentTokenKindHandler.class);

    private static final List<ApiTokenRefusedPaths> REFUSED_PATHS = List.of(
            new ApiTokenRefusedPaths(List.of(SecurityConstant.AGENT_TOKEN_REFUSED_SKILLS_PATH),
                    ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED,
                    Map.of(AgentConstant.FIELD_ACTION, AgentConstant.ACTION_SKILLS_ACCESS)),
            new ApiTokenRefusedPaths(List.of(SecurityConstant.AGENT_TOKEN_REFUSED_KAZAN_GITHUB_PATH),
                    ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED,
                    Map.of(AgentConstant.FIELD_ACTION, AgentConstant.ACTION_KAZAN_GITHUB_ACCESS)),
            new ApiTokenRefusedPaths(List.of(SecurityConstant.AGENT_TOKEN_REFUSED_KAZAN_PULL_REQUEST_SHARES_PATH),
                    ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED,
                    Map.of(AgentConstant.FIELD_ACTION, AgentConstant.ACTION_KAZAN_PULL_REQUEST_SHARE_ACCESS)),
            new ApiTokenRefusedPaths(List.of(SecurityConstant.AGENT_TOKEN_REFUSED_KAZAN_CHAT_PATH,
                    SecurityConstant.AGENT_TOKEN_REFUSED_CHAT_PATH),
                    ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED,
                    Map.of(AgentConstant.FIELD_ACTION, AgentConstant.ACTION_KAZAN_CHAT_ACCESS)),
            new ApiTokenRefusedPaths(List.of(SecurityConstant.AGENT_TOKEN_REFUSED_KAZAN_UPDATES_PATH),
                    ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED,
                    Map.of(AgentConstant.FIELD_ACTION, AgentConstant.ACTION_KAZAN_UPDATES_ACCESS)));

    private static final ApiTokenRateLimit RATE_LIMIT = new ApiTokenRateLimit(
            SecurityConstant.AGENT_TOKEN_REQUESTS_PER_MINUTE, ExceptionDomainAgentError.SEC_RATE_LIMITED);

    private final UserQueryService userQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final LoggingService loggingService;

    @Override
    public ApiTokenKind kind() {
        return ApiTokenKind.AGENT;
    }

    @Override
    public List<String> reservedPaths() {
        return List.of();
    }

    @Override
    public List<ApiTokenRefusedPaths> refusedPaths() {
        return REFUSED_PATHS;
    }

    @Override
    public List<ApiTokenEndpoint> exemptEndpoints() {
        return SecurityConstant.AGENT_TOKEN_EXEMPT_ENDPOINTS;
    }

    @Override
    public Optional<ApiTokenBodyLimit> bodyLimit() {
        return Optional.empty();
    }

    @Override
    public Optional<ApiTokenRateLimit> rateLimit() {
        return Optional.of(RATE_LIMIT);
    }

    /**
     * @throws UnauthorizedException AGT_SEC_001 when the token's user is gone, is not an agent of the
     *                               token's organization, or the agent, its membership or the organization
     *                               is not ACTIVE
     */
    @Override
    public ApiTokenPrincipal resolvePrincipal(ApiToken token) {
        UUID organizationId = token.getOrganizationId();
        UUID agentId = token.getSubjectId();

        List<User> found = List.of();
        if (token.getUserId().equals(agentId)) {
            found = userQueryService.getUserEntitiesByIds(List.of(agentId));
        }
        if (found.isEmpty()) {
            throw refuse(token, AgentTokenKindHandlerLogConstant.REASON_USER_MISSING);
        }
        User agent = found.get(0);
        if (agent.getKind() != UserKind.AGENT || agent.getAgentDetail() == null
                || !organizationId.equals(agent.getAgentDetail().getOrganizationId())) {
            throw refuse(token, AgentTokenKindHandlerLogConstant.REASON_NOT_AGENT);
        }
        if (agent.getStatus() != UserStatus.ACTIVE) {
            throw refuse(token, AgentTokenKindHandlerLogConstant.REASON_USER_NOT_ACTIVE);
        }
        Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId, agentId);
        if (member.isEmpty() || member.get().getStatus() != OrganizationMemberStatus.ACTIVE) {
            throw refuse(token, AgentTokenKindHandlerLogConstant.REASON_MEMBERSHIP_NOT_ACTIVE);
        }
        if (member.get().getOrganization().getStatus() != OrganizationStatus.ACTIVE) {
            throw refuse(token, AgentTokenKindHandlerLogConstant.REASON_ORGANIZATION_NOT_ACTIVE);
        }
        return new UserApiTokenPrincipal(token.getId(), agentId, organizationId);
    }

    @Override
    public ExceptionDomainError invalidTokenError() {
        return ExceptionDomainAgentError.SEC_TOKEN_INVALID;
    }

    private UnauthorizedException refuse(ApiToken token, String reason) {
        loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AgentTokenKindHandlerLogConstant.AGENT_TOKEN_REFUSED,
                token.getId(), token.getSubjectId(), token.getOrganizationId(), reason);
        return new UnauthorizedException(ExceptionDomainAgentError.SEC_TOKEN_INVALID);
    }
}
