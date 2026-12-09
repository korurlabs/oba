package com.korur.oba.apps.kazan.pullrequest.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequest.constant.PullRequestShareConstant;
import com.korur.oba.apps.kazan.pullrequest.constant.PullRequestShareExceptionLogConstant;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShareReviewer;
import com.korur.oba.apps.kazan.pullrequest.repository.PullRequestShareRepository;
import com.korur.oba.apps.kazan.pullrequest.repository.PullRequestShareReviewerRepository;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Validator for pull request share lookups, authorship, reviewer rights,
 * request limits, reviewer eligibility, related tickets, the pull requests
 * channel, and the GitHub repository and pull request a request names.
 *
 * The request DTOs carry the size limits as Bean Validation annotations; the
 * limit checks here guard callers that build a request without passing it
 * through the controller, so a service never stores an oversized share or
 * sends GitHub an oversized search or a malformed author. Every refusal of a limit, a reviewer or a
 * repeated related ticket answers
 * {@link ExceptionDomainKazanError#VAL_PULL_REQUEST_SHARE_INVALID}, naming
 * the field.
 *
 * Every refusal here answers a request the client got wrong or may not make,
 * an expected 4xx and no server fault, so it is logged at warn, never at
 * error, and error alerts keep pointing at real failures. GitHub's own
 * failures are logged at error by the GitHub client.
 *
 * A share of another organization is reported as not found, so its existence
 * is not revealed, and so is a related ticket that is deleted or on a board
 * the author is not a member of. The GitHub repository is resolved against the
 * installation's own list, so no request reaches a repository the
 * installation was not given.
 */
@Component
@RequiredArgsConstructor
public class PullRequestShareValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PullRequestShareValidator.class);

    private final PullRequestShareRepository pullRequestShareRepository;
    private final PullRequestShareReviewerRepository pullRequestShareReviewerRepository;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AppAccessValidator appAccessValidator;
    private final AppAccessQueryService appAccessQueryService;
    private final UserQueryService userQueryService;
    private final ChatChannelQueryService chatChannelQueryService;
    private final GithubClient githubClient;
    private final LoggingService loggingService;

    /**
     * Ensures a live share of the organization exists and returns it.
     *
     * @param organizationId organization the caller works in
     * @param shareId        ID of the share
     * @return the share
     * @throws NotFoundException NOT_PULL_REQUEST_SHARE_FOUND when the share is absent, deleted or of another
     *                           organization
     */
    public PullRequestShare ensureShareExists(UUID organizationId, UUID shareId) {
        return pullRequestShareRepository.findByIdAndOrganizationId(shareId, organizationId)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            PullRequestShareExceptionLogConstant.PULL_REQUEST_SHARE_NOT_FOUND, shareId, organizationId);
                    return new NotFoundException(
                            ExceptionDomainKazanError.NOT_PULL_REQUEST_SHARE_FOUND,
                            Map.of(PullRequestShareConstant.FIELD_SHARE_ID, shareId));
                });
    }

    /**
     * Ensures the user may edit or delete the share: its author, or an OWNER or ADMIN of the organization when
     * an agent wrote it, because an agent does not tidy up its own share once its pull request is closed and a
     * person must be able to. The role is read only for a caller who is not the author.
     *
     * @param organizationId the share's organization
     * @param share          the share
     * @param user           the current user
     * @throws ForbiddenException SEC_CANNOT_EDIT_OTHERS_SHARE otherwise
     */
    public void ensureCanManage(UUID organizationId, PullRequestShare share, User user) {
        // The author manages the share; anyone else only as an OWNER or ADMIN on an agent's share.
        if (!share.getAuthor().getId().equals(user.getId())
                && !isOwnerOrAdminOnAgentShare(organizationId, share, user)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    PullRequestShareExceptionLogConstant.PULL_REQUEST_SHARE_NOT_AUTHOR, share.getId(), user.getId());
            throw new ForbiddenException(
                    ExceptionDomainKazanError.SEC_CANNOT_EDIT_OTHERS_SHARE,
                    Map.of(PullRequestShareConstant.FIELD_SHARE_ID, share.getId()));
        }
    }

    /**
     * Ensures only the share's author changes its note. The card shows the note in the author's name, so a note
     * an OWNER or ADMIN writes on an agent's share would read as the agent's own words. Such a user, let in by
     * {@link #ensureCanManage}, may still change the status and reviewers and delete the share, but must send the
     * stored note unchanged.
     *
     * @param share the share, which the user may manage
     * @param user  the current user
     * @param note  the note the edit would store, normalized as
     *              {@link com.korur.oba.apps.kazan.pullrequest.mapper.PullRequestShareMapper#blankToNull} does
     * @throws ForbiddenException SEC_CANNOT_EDIT_OTHERS_SHARE when someone other than the author changes the note
     */
    public void ensureOnlyAuthorChangesNote(PullRequestShare share, User user, String note) {
        // The author may write any note; anyone else must leave the stored note as it is.
        if (!share.getAuthor().getId().equals(user.getId()) && !Objects.equals(share.getNote(), note)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    PullRequestShareExceptionLogConstant.PULL_REQUEST_SHARE_NOTE_NOT_AUTHOR, share.getId(),
                    user.getId());
            throw new ForbiddenException(
                    ExceptionDomainKazanError.SEC_CANNOT_EDIT_OTHERS_SHARE,
                    Map.of(PullRequestShareConstant.FIELD_SHARE_ID, share.getId()));
        }
    }

    /**
     * Tells whether an agent wrote the share and the user is an OWNER or ADMIN of the organization, who looks
     * after the organization's agents.
     *
     * @return false for a person's share, without reading the user's role
     */
    private boolean isOwnerOrAdminOnAgentShare(UUID organizationId, PullRequestShare share, User user) {
        // A person's share stays theirs alone, so no role is read for it.
        if (share.getAuthor().getKind() != UserKind.AGENT) {
            return false;
        }
        OrganizationMember member = organizationMemberQueryService.findMember(organizationId, user.getId())
                .orElse(null);
        // A user who is no member of the organization holds no role in it.
        if (member == null) {
            return false;
        }
        return member.getRole() == OrganizationMemberRole.OWNER || member.getRole() == OrganizationMemberRole.ADMIN;
    }

    /**
     * Ensures the user is a reviewer of the share and returns their row; only a
     * reviewer may approve the share or withdraw the approval.
     *
     * @param share the share
     * @param user  the current user
     * @return the user's reviewer row
     * @throws ForbiddenException SEC_NOT_PULL_REQUEST_REVIEWER when the user is not a reviewer
     */
    public PullRequestShareReviewer ensureReviewer(PullRequestShare share, User user) {
        return pullRequestShareReviewerRepository.findByShareIdAndUserId(share.getId(), user.getId())
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            PullRequestShareExceptionLogConstant.PULL_REQUEST_SHARE_NOT_REVIEWER,
                            share.getId(), user.getId());
                    return new ForbiddenException(
                            ExceptionDomainKazanError.SEC_NOT_PULL_REQUEST_REVIEWER,
                            Map.of(PullRequestShareConstant.FIELD_SHARE_ID, share.getId()));
                });
    }

    /**
     * Ensures a create or edit request stays within the share's limits: a note
     * of at most MAX_NOTE_LENGTH characters and a reviewer list of at most
     * MAX_REVIEWERS IDs, none of them null.
     *
     * @param note        the note, nullable
     * @param reviewerIds the reviewer IDs
     * @throws ValidationException VAL_PULL_REQUEST_SHARE_INVALID naming the first field that breaks a limit
     */
    public void ensureWithinLimits(String note, List<UUID> reviewerIds) {
        if (note != null && note.length() > PullRequestShareConstant.MAX_NOTE_LENGTH) {
            throw invalid(PullRequestShareConstant.FIELD_NOTE, PullRequestShareConstant.MAX_NOTE_LENGTH);
        }
        if (reviewerIds == null
                || reviewerIds.size() > PullRequestShareConstant.MAX_REVIEWERS
                || reviewerIds.stream().anyMatch(Objects::isNull)) {
            throw invalid(PullRequestShareConstant.FIELD_REVIEWER_IDS, PullRequestShareConstant.MAX_REVIEWERS);
        }
    }

    /**
     * Ensures every reviewer may review the author's share: named once, not
     * the author, and an ACTIVE owner, admin or member of the organization
     * with an ACTIVE account who may open Kazan there. GUESTs take no part in
     * reviews.
     *
     * @param organizationId the share's organization
     * @param author         the share's author
     * @param reviewerIds    the reviewer IDs, within the limits
     * @throws ValidationException VAL_PULL_REQUEST_SHARE_INVALID naming the reviewer field, or
     *         APP_VAL_002 naming the first reviewer who may not open Kazan
     */
    public void ensureReviewersEligible(UUID organizationId, User author, List<UUID> reviewerIds) {
        Set<UUID> seen = new HashSet<>();
        for (UUID reviewerId : reviewerIds) {
            if (!seen.add(reviewerId)) {
                loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                        PullRequestShareExceptionLogConstant.PULL_REQUEST_SHARE_DUPLICATE_REVIEWER, reviewerId);
                throw reviewerRefused(reviewerId);
            }
            if (reviewerId.equals(author.getId())) {
                loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                        PullRequestShareExceptionLogConstant.PULL_REQUEST_SHARE_AUTHOR_AS_REVIEWER, reviewerId);
                throw reviewerRefused(reviewerId);
            }
        }
        if (reviewerIds.isEmpty()) {
            return;
        }
        Set<UUID> eligibleIds = organizationMemberQueryService.findActiveUserIdsByRoles(
                organizationId, PullRequestShareConstant.REVIEWER_ROLES);
        List<UUID> refusedIds = reviewerIds.stream()
                .filter(reviewerId -> !eligibleIds.contains(reviewerId))
                .toList();
        if (!refusedIds.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    PullRequestShareExceptionLogConstant.PULL_REQUEST_SHARE_REVIEWER_NOT_ELIGIBLE,
                    refusedIds, organizationId);
            throw reviewerRefused(refusedIds.getFirst());
        }
        appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.KAZAN, reviewerIds);
    }

    /**
     * Finds the possible reviewers who may review the author's share by the
     * rules of {@link #ensureReviewersEligible}, with the same two queries: not
     * the author, and an ACTIVE owner, admin or member of the organization with
     * an ACTIVE account who may open Kazan there. A share chosen by the server,
     * such as the one {@link com.korur.oba.apps.kazan.pullrequest.listener.AgentPullRequestShareListener}
     * makes for an agent's pull request, names only these, because one
     * ineligible reviewer refuses the whole share.
     *
     * @param organizationId    the share's organization
     * @param author            the share's author
     * @param possibleReviewers the users who might review, in any order
     * @return the eligible reviewers, each once, in the order of possibleReviewers
     */
    public Set<UUID> findEligibleReviewers(UUID organizationId, User author, Collection<UUID> possibleReviewers) {
        // The author never reviews their own share, and each possible reviewer counts once, in the order given.
        Set<UUID> reviewersOtherThanTheAuthor = selectReviewersOtherThanTheAuthor(author, possibleReviewers);
        // Only an ACTIVE owner, admin or member with an ACTIVE account may review; guests take no part.
        Set<UUID> reviewersWhoAreActiveMembers = findActiveMembersAmong(organizationId, reviewersOtherThanTheAuthor);
        // Of those, only a user who may open Kazan in the organization may review a share there.
        return findUsersWithKazanAccessAmong(organizationId, reviewersWhoAreActiveMembers);
    }

    /**
     * Ensures an agent may share a pull request in the organization in its own
     * name, and returns the agent. The server makes such a share, so no request
     * passes {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}
     * for it; this makes the checks that interceptor makes of a person's share,
     * in its order and with the role the share endpoint requires: the agent
     * still belongs to the organization, its account is ACTIVE, its membership
     * is ACTIVE, the organization is ACTIVE, its role is at least MEMBER, and it
     * may open Kazan there.
     *
     * @param organizationId the organization of the share
     * @param agentUserId    the agent's user ID
     * @return the agent
     * @throws ForbiddenException GEN_SEC_002 naming the agent when one of the checks fails
     */
    public User ensureAgentMayShare(UUID organizationId, UUID agentUserId) {
        // The share is made in the agent's name, so the agent must still belong to the organization.
        User agent = userQueryService.findAgent(organizationId, agentUserId)
                .orElseThrow(() -> buildAgentRefusal(organizationId, agentUserId,
                        PullRequestShareExceptionLogConstant.REASON_AGENT_GONE));
        // The agent passes every check a person's share passes before it reaches the share endpoint, in that order.
        ensureAgentPassesTheAccessChecks(organizationId, agent);
        return agent;
    }

    /**
     * Ensures a create or edit request names at most MAX_RELATED_TICKETS
     * related tickets, none of them null and each once. A ticket is related to
     * a share at most once, and an edit matches stored rows by ticket.
     *
     * @param relatedTicketIds the related ticket IDs in display order
     * @throws ValidationException {@link ExceptionDomainKazanError#VAL_PULL_REQUEST_SHARE_INVALID}
     *         naming the related ticket field
     */
    public void ensureRelatedTicketsValid(List<UUID> relatedTicketIds) {
        if (relatedTicketIds == null
                || relatedTicketIds.size() > PullRequestShareConstant.MAX_RELATED_TICKETS
                || relatedTicketIds.stream().anyMatch(Objects::isNull)) {
            throw invalid(PullRequestShareConstant.FIELD_RELATED_TICKET_IDS,
                    PullRequestShareConstant.MAX_RELATED_TICKETS);
        }
        Set<UUID> seen = new HashSet<>();
        for (UUID ticketId : relatedTicketIds) {
            if (!seen.add(ticketId)) {
                loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                        PullRequestShareExceptionLogConstant.PULL_REQUEST_SHARE_DUPLICATE_RELATED_TICKET, ticketId);
                throw new ValidationException(
                        ExceptionDomainKazanError.VAL_PULL_REQUEST_SHARE_INVALID,
                        Map.of(PullRequestShareConstant.FIELD_RELATED_TICKET_IDS, ticketId));
            }
        }
    }

    /**
     * Ensures every related ticket being added was found among the tickets the
     * author can open. The tickets come from
     * {@link com.korur.oba.apps.kazan.ticket.service.TicketQueryService#getAccessibleTickets},
     * which leaves out deleted tickets and tickets on boards the author is not
     * a member of; both are reported as not found, so a foreign ticket is not
     * revealed.
     *
     * @param requestedTicketIds IDs of the tickets being added
     * @param foundTickets       tickets returned for those IDs
     * @throws NotFoundException {@link ExceptionDomainKazanError#NOT_TICKET_FOUND} naming the first
     *         missing ticket
     */
    public void ensureRelatedTicketsAccessible(Collection<UUID> requestedTicketIds, Collection<Ticket> foundTickets) {
        Set<UUID> foundIds = new HashSet<>();
        for (Ticket ticket : foundTickets) {
            foundIds.add(ticket.getId());
        }
        List<UUID> missingIds = requestedTicketIds.stream()
                .filter(ticketId -> !foundIds.contains(ticketId))
                .toList();
        if (!missingIds.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    PullRequestShareExceptionLogConstant.PULL_REQUEST_SHARE_RELATED_TICKETS_NOT_ACCESSIBLE,
                    missingIds);
            throw new NotFoundException(
                    ExceptionDomainKazanError.NOT_TICKET_FOUND,
                    Map.of(PullRequestShareConstant.FIELD_TICKET_ID, missingIds.getFirst()));
        }
    }

    /**
     * Ensures the picker's search, authors and page are within their limits: a
     * search of at most MAX_SEARCH_LENGTH characters, at most MAX_AUTHOR_FILTERS
     * authors that are all GitHub logins, and a page of at least MIN_PAGE. A
     * login becomes part of a GitHub search query, where any other character
     * could add a qualifier.
     *
     * @param search  the search text, nullable
     * @param authors the author logins, nullable; a null entry narrows nothing
     * @param page    the page number
     * @throws ValidationException VAL_PULL_REQUEST_SHARE_INVALID naming the field
     */
    public void ensurePickerQueryValid(String search, List<String> authors, int page) {
        if (search != null && search.length() > PullRequestShareConstant.MAX_SEARCH_LENGTH) {
            throw invalid(PullRequestShareConstant.FIELD_SEARCH, PullRequestShareConstant.MAX_SEARCH_LENGTH);
        }
        if (authors != null && !areAuthorsValid(authors)) {
            throw invalid(PullRequestShareConstant.FIELD_AUTHORS, PullRequestShareConstant.MAX_AUTHOR_FILTERS);
        }
        if (page < PullRequestShareConstant.MIN_PAGE) {
            throw invalid(PullRequestShareConstant.FIELD_PAGE, PullRequestShareConstant.MIN_PAGE);
        }
    }

    /**
     * Ensures the organization may use the GitHub integration: every key is
     * set and the organization is the configured one.
     *
     * @param organizationId the request's organization
     * @throws NotFoundException NOT_GITHUB_NOT_CONFIGURED otherwise
     */
    public void ensureGithubEnabled(UUID organizationId) {
        if (!githubClient.isEnabledFor(organizationId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    PullRequestShareExceptionLogConstant.GITHUB_NOT_CONFIGURED, organizationId);
            throw new NotFoundException(
                    ExceptionDomainKazanError.NOT_GITHUB_NOT_CONFIGURED,
                    Map.of(PullRequestShareConstant.FIELD_ORGANIZATION_ID, organizationId));
        }
    }

    /**
     * Ensures the repository is one of the installation's and returns it.
     * Call ensureGithubEnabled first.
     *
     * @param githubRepositoryId GitHub's repository ID, from the request
     * @return the repository as the installation lists it
     * @throws NotFoundException NOT_GITHUB_REPOSITORY_FOUND when the installation cannot read it
     */
    public GithubRepositoryPayload ensureRepositoryExists(long githubRepositoryId) {
        return githubClient.findRepository(githubRepositoryId)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            PullRequestShareExceptionLogConstant.GITHUB_REPOSITORY_NOT_FOUND, githubRepositoryId);
                    return new NotFoundException(
                            ExceptionDomainKazanError.NOT_GITHUB_REPOSITORY_FOUND,
                            Map.of(PullRequestShareConstant.FIELD_GITHUB_REPOSITORY_ID, githubRepositoryId));
                });
    }

    /**
     * Ensures GitHub has the pull request in the repository and returns it.
     *
     * @param repository the installation's repository
     * @param number     the pull request number
     * @return the pull request as GitHub returned it
     * @throws NotFoundException NOT_GITHUB_PULL_REQUEST_FOUND when GitHub has no such pull request
     */
    public GithubPullRequestPayload ensurePullRequestExists(GithubRepositoryPayload repository, int number) {
        return githubClient.getPullRequest(repository.fullName(), number)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            PullRequestShareExceptionLogConstant.GITHUB_PULL_REQUEST_NOT_FOUND,
                            repository.fullName(), number);
                    return new NotFoundException(
                            ExceptionDomainKazanError.NOT_GITHUB_PULL_REQUEST_FOUND,
                            Map.of(PullRequestShareConstant.FIELD_NUMBER, number));
                });
    }

    /**
     * Ensures the organization has a live pull requests channel and returns
     * its ID, so a share is never saved without the card that shows it.
     *
     * @param organizationId the share's organization
     * @return the channel ID
     * @throws ValidationException VAL_PULL_REQUEST_CHANNEL_ABSENT when no channel has the PULL_REQUESTS purpose
     */
    public UUID ensurePullRequestChannelExists(UUID organizationId) {
        return chatChannelQueryService.findPullRequestChannelId(organizationId)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            PullRequestShareExceptionLogConstant.PULL_REQUEST_CHANNEL_ABSENT, organizationId);
                    return new ValidationException(
                            ExceptionDomainKazanError.VAL_PULL_REQUEST_CHANNEL_ABSENT,
                            Map.of(PullRequestShareConstant.FIELD_ORGANIZATION_ID, organizationId));
                });
    }

    /**
     * Tells whether the picker's authors are few enough and all GitHub logins.
     */
    private boolean areAuthorsValid(List<String> authors) {
        return authors.size() <= PullRequestShareConstant.MAX_AUTHOR_FILTERS
                && authors.stream()
                .filter(Objects::nonNull)
                .allMatch(login -> GithubConstant.LOGIN_PATTERN.matcher(login).matches());
    }

    /**
     * Logs and builds the error of a broken limit.
     */
    private ValidationException invalid(String field, int limit) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                PullRequestShareExceptionLogConstant.PULL_REQUEST_SHARE_LIMIT_EXCEEDED, field, limit);
        return new ValidationException(
                ExceptionDomainKazanError.VAL_PULL_REQUEST_SHARE_INVALID,
                Map.of(field, limit));
    }

    /**
     * Builds the error of a refused reviewer; the caller has logged the reason.
     */
    private static ValidationException reviewerRefused(UUID reviewerId) {
        return new ValidationException(
                ExceptionDomainKazanError.VAL_PULL_REQUEST_SHARE_INVALID,
                Map.of(PullRequestShareConstant.FIELD_USER_ID, reviewerId));
    }

    /**
     * The possible reviewers without the author, each once, in the order given.
     */
    private static Set<UUID> selectReviewersOtherThanTheAuthor(User author, Collection<UUID> possibleReviewers) {
        Set<UUID> reviewersOtherThanTheAuthor = new LinkedHashSet<>(possibleReviewers);
        reviewersOtherThanTheAuthor.remove(author.getId());
        return reviewersOtherThanTheAuthor;
    }

    /**
     * The users among those given who are ACTIVE owners, admins or members of
     * the organization with an ACTIVE account, in the order given.
     */
    private Set<UUID> findActiveMembersAmong(UUID organizationId, Set<UUID> users) {
        // Without anyone to look up, the organization's members are not read.
        if (users.isEmpty()) {
            return Set.of();
        }
        Set<UUID> activeMembers = new LinkedHashSet<>(users);
        activeMembers.retainAll(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                PullRequestShareConstant.REVIEWER_ROLES));
        return activeMembers;
    }

    /**
     * The users among those given who may open Kazan in the organization, in
     * the order given.
     */
    private Set<UUID> findUsersWithKazanAccessAmong(UUID organizationId, Set<UUID> users) {
        // Without anyone to look up, nobody's Kazan access is read.
        if (users.isEmpty()) {
            return Set.of();
        }
        Set<UUID> usersWithKazanAccess = new LinkedHashSet<>(users);
        usersWithKazanAccess.retainAll(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                users));
        return usersWithKazanAccess;
    }

    /**
     * Ensures the agent passes the access checks of a person's share, in the
     * order the interceptor makes them.
     */
    private void ensureAgentPassesTheAccessChecks(UUID organizationId, User agent) {
        // A disabled agent account acts in no organization.
        if (agent.getStatus() != UserStatus.ACTIVE) {
            throw buildAgentRefusal(organizationId, agent.getId(),
                    PullRequestShareExceptionLogConstant.REASON_USER_NOT_ACTIVE);
        }
        OrganizationMember membership = organizationMemberQueryService.findMember(organizationId, agent.getId())
                .orElse(null);
        // An agent removed from the organization, or whose membership is disabled, has lost its access there.
        if (membership == null || membership.getStatus() != OrganizationMemberStatus.ACTIVE) {
            throw buildAgentRefusal(organizationId, agent.getId(),
                    PullRequestShareExceptionLogConstant.REASON_MEMBERSHIP_NOT_ACTIVE);
        }
        // Nobody acts in a disabled organization.
        if (membership.getOrganization().getStatus() != OrganizationStatus.ACTIVE) {
            throw buildAgentRefusal(organizationId, agent.getId(),
                    PullRequestShareExceptionLogConstant.REASON_ORGANIZATION_NOT_ACTIVE);
        }
        // The share endpoint asks a person for at least the MEMBER role, so the agent is asked the same.
        if (!membership.getRole().isAtLeast(OrganizationMemberRole.MEMBER)) {
            throw buildAgentRefusal(organizationId, agent.getId(),
                    PullRequestShareExceptionLogConstant.REASON_ROLE_TOO_LOW);
        }
        // A share is a Kazan card, so the agent must be allowed to open Kazan in the organization.
        if (!appAccessQueryService.hasAppAccess(membership, App.KAZAN)) {
            throw buildAgentRefusal(organizationId, agent.getId(),
                    PullRequestShareExceptionLogConstant.REASON_NO_KAZAN_ACCESS);
        }
    }

    /**
     * Logs why the agent may not share and builds the refusal, which names the
     * agent.
     */
    private ForbiddenException buildAgentRefusal(UUID organizationId, UUID agentUserId, String reason) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PullRequestShareExceptionLogConstant.AGENT_MAY_NOT_SHARE,
                agentUserId, organizationId, reason);
        return new ForbiddenException(ExceptionSecurityError.FORBIDDEN,
                Map.of(PullRequestShareConstant.FIELD_USER_ID, agentUserId));
    }
}
