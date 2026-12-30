package com.korur.oba.apps.skills.agentwork.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentReviewExceptionLogConstant;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.enums.AgentMergeRetryStep;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestSizeCheckState;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.dto.GithubBranchRuleListPayload;
import com.korur.oba.connect.github.dto.GithubBranchRulePayload;
import com.korur.oba.connect.github.dto.GithubCheckRunListPayload;
import com.korur.oba.connect.github.dto.GithubCheckRunPayload;
import com.korur.oba.connect.github.dto.GithubLabelPayload;
import com.korur.oba.connect.github.dto.GithubMergeStatePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class AgentReviewValidatorUnitTest {

    private static final String REPOSITORY = "korurlabs/oba";
    private static final int NUMBER = 42;
    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String OLDER_HEAD_SHA = "89abcdef0123456789abcdef0123456789abcdef";
    private static final String AUTHOR_LOGIN = "octo-dev";
    private static final String SIZE_CHECK_NAME = "pr-size-limit";
    private static final long GITHUB_ACTIONS_APP_ID = 15368L;
    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final Instant LONG_BEFORE_THE_WAIT = NOW.minusSeconds(24 * 60 * 60);

    @Mock
    private GithubClient githubClient;
    @Mock
    private GithubReviewerClient githubReviewerClient;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private LoggingService loggingService;

    private final UUID reviewerAgentId = UUID.randomUUID();
    private final UUID openingAgentId = UUID.randomUUID();
    private final UUID organizationId = UUID.randomUUID();
    private AgentReviewProperties properties;
    private AgentReviewValidator validator;

    @BeforeEach
    void setUp() {
        properties = new AgentReviewProperties();
        properties.setAgentUserId(reviewerAgentId);
        properties.setRepositories(List.of(" KorurLabs/Oba "));
        validator = new AgentReviewValidator(githubClient, githubReviewerClient, organizationMemberQueryService,
                properties, loggingService);
    }

    /** An agent of the organization with the given id. */
    private User agent(UUID id) {
        return User.builder().id(id).kind(UserKind.AGENT)
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build())
                .build();
    }

    /** A pull request as GitHub reports it, opened by the given login of a member of the organization. */
    private static GithubPullRequestPayload pullRequest(GithubPullRequestState state, String authorLogin) {
        return new GithubPullRequestPayload(NUMBER, "Build", state, authorLogin, "MEMBER",
                Instant.parse("2026-12-10T08:00:00Z"), "https://github.com/korurlabs/oba/pull/42", "feat/x", "main",
                HEAD_SHA, REPOSITORY, null, "main", null, null, null, List.of());
    }

    /** An open pull request as GitHub reports it, opened by the given login with the given association. */
    private static GithubPullRequestPayload pullRequestOpenedBy(String authorLogin, String authorAssociation) {
        return new GithubPullRequestPayload(NUMBER, "Build", GithubPullRequestState.OPEN, authorLogin,
                authorAssociation, Instant.parse("2026-12-10T08:00:00Z"), "https://github.com/korurlabs/oba/pull/42",
                "feat/x", "main", HEAD_SHA, REPOSITORY, null, "main", null, null, null, List.of());
    }

    /**
     * A small open pull request at the head, merging into the base branch of a repository with that default branch.
     */
    private static GithubPullRequestPayload pullRequestInto(String baseRef, String defaultBranch) {
        return new GithubPullRequestPayload(NUMBER, "Build", GithubPullRequestState.OPEN, AUTHOR_LOGIN, "MEMBER",
                Instant.parse("2026-12-10T08:00:00Z"), "https://github.com/korurlabs/oba/pull/42", "feat/x", baseRef,
                HEAD_SHA, REPOSITORY, null, defaultBranch, null, 120, 30, List.of());
    }

    /** An open pull request at the head into main, the default branch, with the lines GitHub counted for it. */
    private static GithubPullRequestPayload pullRequestIntoMainChanging(Integer additions, Integer deletions) {
        return pullRequestIntoMainChanging(additions, deletions, List.of());
    }

    /**
     * An open pull request at the head into main, the default branch, with the lines GitHub counted for it and the
     * labels it carries, null when GitHub did not give them.
     */
    private static GithubPullRequestPayload pullRequestIntoMainChanging(Integer additions, Integer deletions,
                                                                        List<GithubLabelPayload> labels) {
        return new GithubPullRequestPayload(NUMBER, "Build", GithubPullRequestState.OPEN, AUTHOR_LOGIN, "MEMBER",
                Instant.parse("2026-12-10T08:00:00Z"), "https://github.com/korurlabs/oba/pull/42", "feat/x", "main",
                HEAD_SHA, REPOSITORY, null, "main", null, additions, deletions, labels);
    }

    /** The runs of the size check on the approved head, one per conclusion, null for a run queued or running. */
    private static GithubCheckRunListPayload sizeCheckRunsConcluding(List<String> conclusions, boolean complete) {
        List<GithubCheckRunPayload> checkRuns = new ArrayList<>();
        // One run for every conclusion, in the order given.
        for (String conclusion : conclusions) {
            checkRuns.add(new GithubCheckRunPayload(conclusion));
        }
        return new GithubCheckRunListPayload(checkRuns, complete);
    }

    /** Runs of the size check on one head that all judged it and passed, cancelled runs left aside. */
    static List<Arguments> sizeCheckRunsThatPassed() {
        return List.of(
                Arguments.of("one run concluded success", List.of("success")),
                Arguments.of("two runs concluded success", List.of("success", "success")),
                Arguments.of("a run cancelled by a newer one that concluded success",
                        List.of("success", "cancelled")));
    }

    /** Runs of the size check on one head among which one is still queued or running or concluded otherwise. */
    static List<Arguments> sizeCheckRunsThatHaveNotPassed() {
        return List.of(
                Arguments.of("one run still queued or running", Arrays.asList((String) null)),
                Arguments.of("a newer run still queued or running after a success", Arrays.asList(null, "success")),
                Arguments.of("one run concluded failure", List.of("failure")),
                Arguments.of("a failure next to a success", List.of("failure", "success")),
                Arguments.of("one run skipped", List.of("skipped")),
                Arguments.of("one run neutral", List.of("neutral")),
                Arguments.of("one run timed out", List.of("timed_out")));
    }

    /** A branch rule that requires checks, strict when a pull request must be up to date with the branch. */
    private static GithubBranchRulePayload aStatusCheckRule(boolean strict, int requiredChecks) {
        return new GithubBranchRulePayload("required_status_checks", strict, requiredChecks, 0, false, false);
    }

    /** A branch rule on pull requests with its three approval settings. */
    private static GithubBranchRulePayload aPullRequestRule(int approvals, boolean dismissStale, boolean lastPush) {
        return new GithubBranchRulePayload("pull_request", false, 0, approvals, dismissStale, lastPush);
    }

    /** A branch rule of the type without any setting. */
    private static GithubBranchRulePayload aRuleOfType(String type) {
        return new GithubBranchRulePayload(type, false, 0, 0, false, false);
    }

    /** Branch rules that together keep a head that is behind or not reviewed from merging. */
    static List<Arguments> sufficientBranchRules() {
        return List.of(
                Arguments.of("one strict rule with a check and one rule with every approval setting",
                        List.of(aStatusCheckRule(true, 1), aPullRequestRule(1, true, true))),
                Arguments.of("the approval settings spread over several rules",
                        List.of(aStatusCheckRule(true, 1), aPullRequestRule(1, false, false),
                                aPullRequestRule(0, true, false), aPullRequestRule(0, false, true))),
                Arguments.of("beside unrelated rules",
                        List.of(aRuleOfType("deletion"), aStatusCheckRule(true, 1), aPullRequestRule(1, true, true),
                                aRuleOfType("non_fast_forward"))),
                Arguments.of("beside a second rule that is not strict",
                        List.of(aStatusCheckRule(true, 1), aStatusCheckRule(false, 2),
                                aPullRequestRule(1, true, true))));
    }

    /** Branch rules that lack a condition: the rules, then whether all rules of the branch were read. */
    static List<Arguments> insufficientBranchRules() {
        GithubBranchRulePayload strictRule = aStatusCheckRule(true, 1);
        GithubBranchRulePayload approvalRule = aPullRequestRule(1, true, true);
        return List.of(
                Arguments.of("no required approval", List.of(strictRule, aPullRequestRule(0, true, true)), true),
                Arguments.of("stale approvals not dismissed", List.of(strictRule, aPullRequestRule(1, false, true)),
                        true),
                Arguments.of("approval of the most recent push not required",
                        List.of(strictRule, aPullRequestRule(1, true, false)), true),
                Arguments.of("no pull request rule", List.of(strictRule), true),
                Arguments.of("not strict", List.of(aStatusCheckRule(false, 1), approvalRule), true),
                Arguments.of("strict without checks", List.of(aStatusCheckRule(true, 0), approvalRule), true),
                Arguments.of("strict in one rule and the check in another",
                        List.of(aStatusCheckRule(true, 0), aStatusCheckRule(false, 1), approvalRule), true),
                Arguments.of("no status check rule", List.of(approvalRule), true),
                Arguments.of("a merge queue beside sufficient rules",
                        List.of(strictRule, approvalRule, aRuleOfType("merge_queue")), true),
                Arguments.of("a rule without a type beside sufficient rules",
                        List.of(strictRule, approvalRule, aRuleOfType(null)), true),
                Arguments.of("a rule with a blank type beside sufficient rules",
                        List.of(strictRule, approvalRule, aRuleOfType(" ")), true),
                Arguments.of("an incomplete list of sufficient rules", List.of(strictRule, approvalRule), false),
                Arguments.of("no rules", List.of(), true));
    }

    /** The row Skills keeps for an agent run's pull request, with the head it last read and no guard finding. */
    private static AgentPullRequest anAgentPullRequestAt(String recordedHeadSha) {
        return AgentPullRequest.builder().repositoryFullName(REPOSITORY).number(NUMBER).headSha(recordedHeadSha)
                .build();
    }

    /** The row of an agent run's open pull request at the head, created long ago and never asked for a review. */
    private AgentPullRequest anAgentPullRequestNeverAsked() {
        return anAgentPullRequestNeverAskedCreatedAt(LONG_BEFORE_THE_WAIT);
    }

    /** The row of an agent run's open pull request at the head, created at the moment, never asked for a review. */
    private AgentPullRequest anAgentPullRequestNeverAskedCreatedAt(Instant createdAt) {
        return AgentPullRequest.builder().organizationId(organizationId).repositoryFullName(REPOSITORY).number(NUMBER)
                .headSha(HEAD_SHA).createdAt(createdAt).build();
    }

    /**
     * The row of an agent run's open pull request at the head, created long ago, whose last review ask was for the
     * asked head, the given number of times, the given minutes ago.
     */
    private AgentPullRequest anAgentPullRequestAsked(String askedHeadSha, int asks, long minutesAgo) {
        return AgentPullRequest.builder().organizationId(organizationId).repositoryFullName(REPOSITORY).number(NUMBER)
                .headSha(HEAD_SHA).reviewFiredHeadSha(askedHeadSha).reviewFiredAt(NOW.minusSeconds(minutesAgo * 60))
                .reviewFireCount(asks).createdAt(LONG_BEFORE_THE_WAIT).build();
    }

    /** A pull request delivery of the action in the repository, opened by the author's login as a MEMBER. */
    private GithubPullRequestEvent aDelivery(String action, String repository, String baseRef, Boolean draft,
                                             String headRepository) {
        return new GithubPullRequestEvent(new GithubDeliveryContext(organizationId, "delivery-1", action, repository,
                AUTHOR_LOGIN, "User"), NUMBER, HEAD_SHA, "feat/x", baseRef, AUTHOR_LOGIN, false, null, "main", draft,
                "MEMBER", headRepository);
    }

    /** A delivery of the action for a ready pull request into main, the default branch, from the same repository. */
    private GithubPullRequestEvent aReadyDelivery(String action) {
        return aDelivery(action, REPOSITORY, "main", false, REPOSITORY);
    }

    /** A membership holding the author's GitHub login. */
    private static OrganizationMember member(OrganizationMemberRole role, OrganizationMemberStatus status) {
        return OrganizationMember.builder().githubLogin(AUTHOR_LOGIN).role(role).status(status).build();
    }

    @Nested
    @DisplayName("Allowing only the reviewer agent")
    class EnsureReviewerAgent {

        /** The configured agent may post. */
        @Test
        @DisplayName("The configured reviewer agent passes")
        void configuredAgent_passes() {
            // Act and Assert: the configured agent is accepted.
            assertThatCode(() -> validator.ensureReviewerAgent(agent(reviewerAgentId))).doesNotThrowAnyException();
        }

        /** No other agent may speak for the reviewer account. */
        @Test
        @DisplayName("Another agent is refused with SKL_AGW_045 and no details")
        void anotherAgent_isRefused() {
            // Act: another agent of the organization asks.
            ForbiddenException refusal = assertThrows(ForbiddenException.class,
                    () -> validator.ensureReviewerAgent(agent(UUID.randomUUID())));

            // Assert: the refusal names the reviewer rule and nothing else.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainSkillsError.AGW_REVIEW_NOT_REVIEWER_AGENT.getCode());
            assertThat(refusal.getErrorValues()).isNull();
        }

        /** A person is refused even when the configured id is theirs. */
        @Test
        @DisplayName("A person with the configured id is refused")
        void personWithTheConfiguredId_isRefused() {
            // Arrange: a person whose id was configured by mistake.
            User person = User.builder().id(reviewerAgentId).kind(UserKind.HUMAN).build();

            // Act and Assert: only an agent may post.
            ForbiddenException refusal = assertThrows(ForbiddenException.class,
                    () -> validator.ensureReviewerAgent(person));
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainSkillsError.AGW_REVIEW_NOT_REVIEWER_AGENT.getCode());
        }

        /** With no reviewer agent configured, every agent is refused. */
        @Test
        @DisplayName("Without a configured reviewer agent every agent is refused")
        void noAgentConfigured_isRefused() {
            // Arrange: the environment set no reviewer agent.
            properties.setAgentUserId(null);

            // Act and Assert: the agent is refused.
            assertThrows(ForbiddenException.class, () -> validator.ensureReviewerAgent(agent(reviewerAgentId)));
        }
    }

    @Nested
    @DisplayName("Requiring the reviewer account's token")
    class EnsureReviewerTokenConfigured {

        /** A set token lets the review go on. */
        @Test
        @DisplayName("A configured token passes")
        void tokenConfigured_passes() {
            // Arrange: the token is set.
            when(githubReviewerClient.isTokenSet()).thenReturn(true);

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureReviewerTokenConfigured(REPOSITORY, NUMBER)).doesNotThrowAnyException();
        }

        /** A blank token is a server fault, refused as GitHub not configured. */
        @Test
        @DisplayName("A blank token is refused as GitHub not configured")
        void blankToken_isRefusedAsNotConfigured() {
            // Arrange: the token is blank.
            when(githubReviewerClient.isTokenSet()).thenReturn(false);

            // Act: the token is checked.
            InternalServerErrorException refusal = assertThrows(InternalServerErrorException.class,
                    () -> validator.ensureReviewerTokenConfigured(REPOSITORY, NUMBER));

            // Assert: the refusal names the missing configuration.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED.getCode());
        }
    }

    @Nested
    @DisplayName("Allowing the pull requests and plans of repositories listed as a whole or with a folder")
    class EnsureRepositoryOrFolderListed {

        /** GitHub names are compared ignoring case, and the list's spelling is used from then on. */
        @Test
        @DisplayName("A repository listed as a whole in another case passes and comes back as the list spells it")
        void listedInAnotherCase_returnsTheListSpelling() {
            // Act: the repository is checked in lower case.
            String repository = validator.ensureRepositoryOrFolderListed(REPOSITORY);

            // Assert: the list's spelling, trimmed, comes back.
            assertThat(repository).isEqualTo("KorurLabs/Oba");
        }

        /** The caller checks the folder itself, so its entry passes here. */
        @Test
        @DisplayName("A repository listed with a folder passes and comes back without the folder")
        void listedWithFolder_returnsTheListSpelling() {
            // Arrange: the repository is listed with a folder, in another case.
            properties.setRepositories(List.of("KorurLabs/Oba:apps/web"));

            // Act and Assert: the list's spelling comes back without the folder.
            assertThat(validator.ensureRepositoryOrFolderListed(REPOSITORY)).isEqualTo("KorurLabs/Oba");
        }

        /** A repository off the list is refused with its name. */
        @Test
        @DisplayName("A repository off the list is refused with SKL_AGW_046 naming it")
        void notListed_isRefusedNamingTheRepository() {
            // Act: another repository is checked.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensureRepositoryOrFolderListed("korurlabs/other"));

            // Assert: the refusal names the repository.
            assertThat(refusal.getErrorCode())
                    .isEqualTo(ExceptionDomainSkillsError.AGW_REVIEW_REPOSITORY_NOT_ALLOWED.getCode());
            assertThat(refusal.getErrorValues()).isEqualTo(Map.of("repository", "korurlabs/other"));
        }

        /** An empty list refuses every repository. */
        @Test
        @DisplayName("An empty list refuses every repository")
        void emptyList_refusesAll() {
            // Arrange: the environment set no repositories.
            properties.setRepositories(List.of());

            // Act and Assert: the repository is refused.
            assertThrows(ValidationException.class, () -> validator.ensureRepositoryOrFolderListed(REPOSITORY));
        }
    }

    @Nested
    @DisplayName("Telling whether a repository is on the review list as a whole")
    class IsRepositoryListed {

        /** A pull request's row can name the repository in another case than the list. */
        @Test
        @DisplayName("A listed repository in another case is listed")
        void listedInAnotherCase_isTrue() {
            // Act and Assert: the repository in lower case is found on the list.
            assertThat(validator.isRepositoryListed(REPOSITORY)).isTrue();
        }

        /** A repository off the list is not listed, and nothing is refused, since the sweep has nobody to answer. */
        @Test
        @DisplayName("A repository off the list is not listed")
        void notListed_isFalse() {
            // Act and Assert: another repository is not on the list.
            assertThat(validator.isRepositoryListed("korurlabs/other")).isFalse();
        }

        /** A missing name is on no list, and it is answered without an error. */
        @Test
        @DisplayName("No repository is not listed")
        void noRepository_isFalse() {
            // Act and Assert: a missing repository is not on the list.
            assertThat(validator.isRepositoryListed(null)).isFalse();
        }

        /** The caller does not check the folder, so no merge is followed in a repository listed with one. */
        @Test
        @DisplayName("A repository listed with a folder is not listed as a whole, and a whole one beside it is")
        void listedWithFolder_isFalseAndTheWholeOneBesideItIsTrue() {
            // Arrange: one repository is listed with a folder, another as a whole.
            properties.setRepositories(List.of("korurlabs/example:apps/web", "KorurLabs/Oba"));

            // Act and Assert: only the repository without a folder is listed as a whole.
            assertThat(validator.isRepositoryListed("korurlabs/example")).isFalse();
            assertThat(validator.isRepositoryListed(REPOSITORY)).isTrue();
        }
    }

    @Nested
    @DisplayName("Requiring the GitHub integration of the agent's organization")
    class EnsureGithubEnabled {

        /** The organization that owns the integration passes. */
        @Test
        @DisplayName("An organization with GitHub passes")
        void enabled_passes() {
            // Arrange: GitHub is connected for the organization.
            when(githubClient.isEnabledFor(organizationId)).thenReturn(true);

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureGithubEnabled(organizationId)).doesNotThrowAnyException();
        }

        /** Any other organization is refused, so GitHub is never read for it. */
        @Test
        @DisplayName("An organization without GitHub is refused with SKL_AGW_040")
        void notEnabled_isRefused() {
            // Arrange: GitHub is not connected for the organization.
            when(githubClient.isEnabledFor(organizationId)).thenReturn(false);

            // Act: the organization is checked.
            NotFoundException refusal = assertThrows(NotFoundException.class,
                    () -> validator.ensureGithubEnabled(organizationId));

            // Assert: the refusal names the missing connection.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainSkillsError.AGW_GITHUB_NOT_CONFIGURED.getCode());
        }
    }

    @Nested
    @DisplayName("Reading the pull request from GitHub")
    class EnsurePullRequestExists {

        /** The pull request GitHub knows comes back as GitHub reported it. */
        @Test
        @DisplayName("A pull request GitHub knows is returned")
        void found_returnsIt() {
            // Arrange: GitHub knows the pull request.
            GithubPullRequestPayload known = pullRequest(GithubPullRequestState.OPEN, AUTHOR_LOGIN);
            when(githubClient.getPullRequest(REPOSITORY, NUMBER)).thenReturn(Optional.of(known));

            // Act: the pull request is read.
            GithubPullRequestPayload found = validator.ensurePullRequestExists(REPOSITORY, NUMBER);

            // Assert: it is GitHub's.
            assertThat(found).isEqualTo(known);
        }

        /** A pull request GitHub does not know is refused with the repository. */
        @Test
        @DisplayName("A pull request GitHub does not know is refused with SKL_AGW_042")
        void missing_isRefused() {
            // Arrange: GitHub has no such pull request.
            when(githubClient.getPullRequest(REPOSITORY, NUMBER)).thenReturn(Optional.empty());

            // Act: the pull request is read.
            NotFoundException refusal = assertThrows(NotFoundException.class,
                    () -> validator.ensurePullRequestExists(REPOSITORY, NUMBER));

            // Assert: the refusal names the repository.
            assertThat(refusal.getErrorCode())
                    .isEqualTo(ExceptionDomainSkillsError.AGW_GITHUB_PULL_REQUEST_NOT_FOUND.getCode());
            assertThat(refusal.getErrorValues()).isEqualTo(Map.of("repository", REPOSITORY));
        }
    }

    @Nested
    @DisplayName("Requiring an open pull request")
    class EnsurePullRequestOpen {

        /** An open pull request, a draft included, may be reviewed. */
        @ParameterizedTest(name = "{0}")
        @EnumSource(value = GithubPullRequestState.class, names = {"OPEN", "DRAFT"})
        @DisplayName("An open or draft pull request passes")
        void openOrDraft_passes(GithubPullRequestState state) {
            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensurePullRequestOpen(pullRequest(state, AUTHOR_LOGIN), REPOSITORY))
                    .doesNotThrowAnyException();
        }

        /** A closed or merged pull request takes no review, and the refusal names its state. */
        @ParameterizedTest(name = "{0}")
        @EnumSource(value = GithubPullRequestState.class, names = {"CLOSED", "MERGED"})
        @DisplayName("A closed or merged pull request is refused with SKL_AGW_047 naming its state")
        void closedOrMerged_isRefusedNamingTheState(GithubPullRequestState state) {
            // Act: the pull request is checked.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensurePullRequestOpen(pullRequest(state, AUTHOR_LOGIN), REPOSITORY));

            // Assert: the refusal names the state.
            assertThat(refusal.getErrorCode())
                    .isEqualTo(ExceptionDomainSkillsError.AGW_REVIEW_PULL_REQUEST_NOT_OPEN.getCode());
            assertThat(refusal.getErrorValues()).isEqualTo(Map.of("state", state.name()));
        }
    }

    @Nested
    @DisplayName("Reviewing only pull requests of active members")
    class EnsureAuthorIsMember {

        /** An active MEMBER whom GitHub knows in the repository may get a review of any kind. */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"OWNER", "MEMBER", "COLLABORATOR", "CONTRIBUTOR"})
        @DisplayName("A pull request of an active member with a history in the repository passes")
        void activeMemberWithHistory_passes(String authorAssociation) {
            // Arrange: the author's login is on an active membership.
            when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, AUTHOR_LOGIN))
                    .thenReturn(Optional.of(member(OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE)));

            // Act and Assert: the review passes.
            assertThatCode(() -> validator.ensureAuthorIsMember(pullRequestOpenedBy(AUTHOR_LOGIN, authorAssociation),
                    organizationId, REPOSITORY))
                    .doesNotThrowAnyException();
        }

        /** An outsider's pull request gets no review. */
        @Test
        @DisplayName("A pull request whose author is no member is refused with SKL_AGW_048")
        void outsider_isRefused() {
            // Arrange: no membership holds the login.
            when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, AUTHOR_LOGIN))
                    .thenReturn(Optional.empty());

            // Act: the author is checked.
            ForbiddenException refusal = assertThrows(ForbiddenException.class,
                    () -> validator.ensureAuthorIsMember(pullRequestOpenedBy(AUTHOR_LOGIN, "MEMBER"), organizationId,
                            REPOSITORY));

            // Assert: the refusal names the author rule and nothing else.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainSkillsError.AGW_REVIEW_AUTHOR_NOT_MEMBER.getCode());
            assertThat(refusal.getErrorValues()).isNull();
        }

        /** A disabled membership no longer counts. */
        @Test
        @DisplayName("A pull request of a disabled member is refused")
        void disabledMember_isRefused() {
            // Arrange: the login is on a disabled membership.
            when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, AUTHOR_LOGIN))
                    .thenReturn(Optional.of(member(OrganizationMemberRole.ADMIN, OrganizationMemberStatus.DISABLED)));

            // Act and Assert: the review is refused.
            assertThrows(ForbiddenException.class, () -> validator.ensureAuthorIsMember(
                    pullRequestOpenedBy(AUTHOR_LOGIN, "MEMBER"), organizationId, REPOSITORY));
        }

        /** A guest is read-only in the organization, so a guest's pull request gets no review. */
        @Test
        @DisplayName("A pull request of a guest is refused")
        void guest_isRefused() {
            // Arrange: the login is on an active guest membership.
            when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, AUTHOR_LOGIN))
                    .thenReturn(Optional.of(member(OrganizationMemberRole.GUEST, OrganizationMemberStatus.ACTIVE)));

            // Act and Assert: the review is refused.
            assertThrows(ForbiddenException.class, () -> validator.ensureAuthorIsMember(
                    pullRequestOpenedBy(AUTHOR_LOGIN, "MEMBER"), organizationId, REPOSITORY));
        }

        /** An author whose GitHub account is gone has no login and is no member. */
        @Test
        @DisplayName("A pull request without an author login is refused without a lookup")
        void withoutAuthorLogin_isRefusedWithoutLookup() {
            // Act: the author is checked for a pull request of a deleted account.
            assertThrows(ForbiddenException.class, () -> validator.ensureAuthorIsMember(
                    pullRequestOpenedBy(null, "MEMBER"), organizationId, REPOSITORY));

            // Assert: no member was looked up for a missing login.
            verifyNoInteractions(organizationMemberQueryService);
        }

        /** A new account on a member's freed login has no history in the repository: the login alone proves nothing. */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"NONE", "FIRST_TIME_CONTRIBUTOR", "FIRST_TIMER", "MANNEQUIN"})
        @DisplayName("A member's login without a history in the repository is refused without a lookup")
        void loginWithoutHistory_isRefusedWithoutLookup(String authorAssociation) {
            // Act: the author is checked for a member's login that GitHub knows no history of.
            assertThrows(ForbiddenException.class, () -> validator.ensureAuthorIsMember(
                    pullRequestOpenedBy(AUTHOR_LOGIN, authorAssociation), organizationId, REPOSITORY));

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }

        /** An answer without the association shows no history with the repository either. */
        @Test
        @DisplayName("A pull request without an author association is refused without a lookup")
        void withoutAuthorAssociation_isRefusedWithoutLookup() {
            // Act: the author is checked for a pull request whose association GitHub left out.
            assertThrows(ForbiddenException.class, () -> validator.ensureAuthorIsMember(
                    pullRequestOpenedBy(AUTHOR_LOGIN, null), organizationId, REPOSITORY));

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }
    }

    @Nested
    @DisplayName("Telling whether a pull request's author is an active member")
    class IsAuthorAnActiveMember {

        /** The same rule as before a review is posted, answered as a yes or no for a webhook delivery. */
        @Test
        @DisplayName("An active member with a history in the repository is an active member")
        void activeMemberWithHistory_isTrue() {
            // Arrange: the author's login is on an active membership.
            when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, AUTHOR_LOGIN))
                    .thenReturn(Optional.of(member(OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE)));

            // Act and Assert: the author counts.
            assertThat(validator.isAuthorAnActiveMember(AUTHOR_LOGIN, "MEMBER", organizationId)).isTrue();
        }

        /** An outsider is no member. */
        @Test
        @DisplayName("An author on no membership is not an active member")
        void outsider_isFalse() {
            // Arrange: no membership holds the login.
            when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, AUTHOR_LOGIN))
                    .thenReturn(Optional.empty());

            // Act and Assert: the author does not count.
            assertThat(validator.isAuthorAnActiveMember(AUTHOR_LOGIN, "MEMBER", organizationId)).isFalse();
        }

        /** A delivery that names no association shows no history with the repository. */
        @Test
        @DisplayName("An author without an association is not an active member, without a lookup")
        void withoutAssociation_isFalseWithoutLookup() {
            // Act and Assert: the author does not count.
            assertThat(validator.isAuthorAnActiveMember(AUTHOR_LOGIN, null, organizationId)).isFalse();

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }
    }

    @Nested
    @DisplayName("Telling whether a pull request delivery wants the reviewer agent's review")
    class IsPullRequestReviewWanted {

        /** Each of these actions brings a head the reviewer agent has not reviewed yet. */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"opened", "synchronize", "ready_for_review", "reopened"})
        @DisplayName("A ready pull request into the default branch of a listed repository by an active member wants a "
                + "review")
        void readyPullRequestOfAnActiveMember_wantsAReview(String action) {
            // Arrange: the author's login is on an active membership.
            when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, AUTHOR_LOGIN))
                    .thenReturn(Optional.of(member(OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE)));

            // Act and Assert: the delivery wants a review.
            assertThat(validator.isPullRequestReviewWanted(aReadyDelivery(action), reviewerAgentId)).isTrue();
        }

        /** The listener checks the folder itself, so an entry with one wants a review like a whole repository. */
        @Test
        @DisplayName("A ready pull request of a repository listed with a folder wants a review")
        void listedWithFolder_wantsAReview() {
            // Arrange: the repository is listed with a folder, and the author is an active member.
            properties.setRepositories(List.of("korurlabs/oba:apps/web"));
            when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, AUTHOR_LOGIN))
                    .thenReturn(Optional.of(member(OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE)));

            // Act and Assert: the delivery wants a review.
            assertThat(validator.isPullRequestReviewWanted(aReadyDelivery("opened"), reviewerAgentId)).isTrue();
        }

        /** A closed pull request brings no head to review. */
        @Test
        @DisplayName("A closed pull request wants no review, without a member lookup")
        void closedAction_wantsNoReview() {
            // Act and Assert: the closing delivery wants no review.
            assertThat(validator.isPullRequestReviewWanted(aReadyDelivery("closed"), reviewerAgentId)).isFalse();

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }

        /** A draft is not ready; ready_for_review asks for a review when it is. */
        @Test
        @DisplayName("A draft pull request wants no review, without a member lookup")
        void draft_wantsNoReview() {
            // Act and Assert: an opened draft wants no review.
            assertThat(validator.isPullRequestReviewWanted(aDelivery("opened", REPOSITORY, "main", true, REPOSITORY),
                    reviewerAgentId)).isFalse();

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }

        /** Nothing says a pull request without the draft flag is ready, so it counts as a draft. */
        @Test
        @DisplayName("A pull request without a draft flag wants no review, without a member lookup")
        void unknownDraftState_wantsNoReview() {
            // Act and Assert: a pull request opened without the flag wants no review.
            assertThat(validator.isPullRequestReviewWanted(aDelivery("opened", REPOSITORY, "main", null, REPOSITORY),
                    reviewerAgentId)).isFalse();

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }

        /** Only the default branch's rules make the approval count. */
        @Test
        @DisplayName("A pull request into another branch wants no review, without a member lookup")
        void anotherBase_wantsNoReview() {
            // Act and Assert: a pull request into a release branch wants no review.
            assertThat(validator.isPullRequestReviewWanted(
                    aDelivery("opened", REPOSITORY, "release/1.0", false, REPOSITORY), reviewerAgentId)).isFalse();

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }

        /** A fork owner's pushes must not use up the reviewer's hourly fires; a deleted fork names no repository. */
        @ParameterizedTest(name = "head in {0}")
        @NullSource
        @ValueSource(strings = {"outsider/oba"})
        @DisplayName("A pull request whose head lives in a fork, or in a deleted fork, wants no review, without a "
                + "member lookup")
        void headInAnotherRepository_wantsNoReview(String headRepository) {
            // Act and Assert: a pull request from a fork wants no review.
            assertThat(validator.isPullRequestReviewWanted(
                    aDelivery("opened", REPOSITORY, "main", false, headRepository), reviewerAgentId)).isFalse();

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }

        /** Without a configured reviewer agent there is nobody to ask. */
        @Test
        @DisplayName("Without a configured reviewer agent no review is wanted, without a member lookup")
        void noReviewerConfigured_wantsNoReview() {
            // Act and Assert: with no reviewer agent, the delivery wants no review.
            assertThat(validator.isPullRequestReviewWanted(aReadyDelivery("opened"), null)).isFalse();

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }

        /** The reviewer agent reviews only the repositories on its list. */
        @Test
        @DisplayName("A pull request in a repository off the review list wants no review, without a member lookup")
        void unlistedRepository_wantsNoReview() {
            // Act and Assert: a pull request in another repository wants no review.
            assertThat(validator.isPullRequestReviewWanted(
                    aDelivery("opened", "korurlabs/other", "main", false, "korurlabs/other"), reviewerAgentId))
                    .isFalse();

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }

        /** A review is public text in the reviewer account's name, so an outsider's pull request gets none. */
        @Test
        @DisplayName("A pull request whose author is no active member wants no review")
        void nonMemberAuthor_wantsNoReview() {
            // Arrange: no membership holds the author's login.
            when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, AUTHOR_LOGIN))
                    .thenReturn(Optional.empty());

            // Act and Assert: the delivery wants no review.
            assertThat(validator.isPullRequestReviewWanted(aReadyDelivery("opened"), reviewerAgentId)).isFalse();
        }
    }

    @Nested
    @DisplayName("Reading what the size check says about an approved head")
    class FindSizeCheckState {

        /** The size check's runs that GitHub Actions posted on the head answer the given conclusions. */
        private void sizeCheckRunsConclude(List<String> conclusions, boolean complete) {
            when(githubReviewerClient.listCheckRuns(REPOSITORY, NUMBER, HEAD_SHA, SIZE_CHECK_NAME,
                    GITHUB_ACTIONS_APP_ID)).thenReturn(sizeCheckRunsConcluding(conclusions, complete));
        }

        /**
         * Runs that all judged the head and passed, cancelled runs left aside, say the size check passed; only runs
         * GitHub Actions posted are asked for.
         */
        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidatorUnitTest"
                + "#sizeCheckRunsThatPassed")
        @DisplayName("Size check runs of GitHub Actions that all passed say the size check passed")
        void sizeCheckRunsAllPassed_answersPassed(String situation, List<String> conclusions) {
            // Arrange: the size check runs GitHub Actions posted on the approved head concluded as given.
            sizeCheckRunsConclude(conclusions, true);

            // Act: the size check of the approved head is read.
            AgentPullRequestSizeCheckState sizeCheck = validator.findSizeCheckState(REPOSITORY, NUMBER, HEAD_SHA);

            // Assert: the size check passed.
            assertThat(sizeCheck).isEqualTo(AgentPullRequestSizeCheckState.PASSED);
        }

        /** A run still at work or one that did not succeed shows nothing about the size, so it has not passed. */
        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidatorUnitTest"
                + "#sizeCheckRunsThatHaveNotPassed")
        @DisplayName("A size check run still queued or running, or concluded other than success, has not passed")
        void sizeCheckRunNotSucceeded_answersNotPassed(String situation, List<String> conclusions) {
            // Arrange: the size check runs on the approved head concluded as given.
            sizeCheckRunsConclude(conclusions, true);

            // Act: the size check of the approved head is read.
            AgentPullRequestSizeCheckState sizeCheck = validator.findSizeCheckState(REPOSITORY, NUMBER, HEAD_SHA);

            // Assert: the size check has not passed.
            assertThat(sizeCheck).isEqualTo(AgentPullRequestSizeCheckState.NOT_PASSED);
        }

        /** Runs that were all cancelled stopped before any judged the head. */
        @Test
        @DisplayName("A head whose size check runs were all cancelled has a size check that has not passed")
        void sizeCheckRunsAllCancelled_answersNotPassed() {
            // Arrange: both size check runs on the approved head were cancelled.
            sizeCheckRunsConclude(List.of("cancelled", "cancelled"), true);

            // Act: the size check of the approved head is read.
            AgentPullRequestSizeCheckState sizeCheck = validator.findSizeCheckState(REPOSITORY, NUMBER, HEAD_SHA);

            // Assert: the size check has not passed.
            assertThat(sizeCheck).isEqualTo(AgentPullRequestSizeCheckState.NOT_PASSED);
        }

        /** A list GitHub cut off may hide a run that did not pass. */
        @Test
        @DisplayName("A head with more size check runs than one read holds has a size check that has not passed")
        void sizeCheckRunsCutOff_answersNotPassed() {
            // Arrange: the runs read all passed, but GitHub holds more than one read returned.
            sizeCheckRunsConclude(List.of("success"), false);

            // Act: the size check of the approved head is read.
            AgentPullRequestSizeCheckState sizeCheck = validator.findSizeCheckState(REPOSITORY, NUMBER, HEAD_SHA);

            // Assert: the size check has not passed.
            assertThat(sizeCheck).isEqualTo(AgentPullRequestSizeCheckState.NOT_PASSED);
        }

        /**
         * A head without any run of the size check belongs to a repository without it, where GitHub's count decides.
         */
        @Test
        @DisplayName("A head without any size check run has no size check")
        void noSizeCheckRun_answersAbsent() {
            // Arrange: the approved head carries no run of the size check.
            sizeCheckRunsConclude(List.of(), true);

            // Act: the size check of the approved head is read.
            AgentPullRequestSizeCheckState sizeCheck = validator.findSizeCheckState(REPOSITORY, NUMBER, HEAD_SHA);

            // Assert: there is no size check.
            assertThat(sizeCheck).isEqualTo(AgentPullRequestSizeCheckState.ABSENT);
        }

        /**
         * A size check Skills could not read is no proof of a missing check, so an outage never lets a larger pull
         * request merge without a person; the failure is logged at error.
         */
        @Test
        @DisplayName("A size check that cannot be read counts as not passed and is logged at error")
        void sizeCheckReadFails_answersNotPassedAndLogsTheFailure() {
            // Arrange: the size check cannot be read.
            BadGatewayException failure = new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
            when(githubReviewerClient.listCheckRuns(REPOSITORY, NUMBER, HEAD_SHA, SIZE_CHECK_NAME,
                    GITHUB_ACTIONS_APP_ID)).thenThrow(failure);

            // Act: the size check of the approved head is read.
            AgentPullRequestSizeCheckState sizeCheck = validator.findSizeCheckState(REPOSITORY, NUMBER, HEAD_SHA);

            // Assert: the size check has not passed, and the failed read was logged at error.
            assertThat(sizeCheck).isEqualTo(AgentPullRequestSizeCheckState.NOT_PASSED);
            verify(loggingService).error(any(), eq(LogLayer.VALIDATOR),
                    eq(AgentReviewExceptionLogConstant.SIZE_CHECK_READ_FAILED), eq(failure), eq(REPOSITORY),
                    eq(NUMBER), eq(HEAD_SHA), eq(SIZE_CHECK_NAME));
        }
    }

    @Nested
    @DisplayName("Telling whether an approved agent pull request may go to auto-merge")
    class IsClearedForAutoMerge {

        /**
         * A small pull request whose head Skills read and none of its guards flagged, into the default branch, may merge
         * without a person.
         */
        @Test
        @DisplayName("A small pull request into the default branch whose approved head Skills read and did not flag is "
                + "cleared")
        void readAndUnflaggedHeadIntoTheDefaultBranch_isCleared() {
            // Arrange: Skills recorded the approved head, in upper case, and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA.toUpperCase());

            // Act and Assert: the pull request into main, the default branch, is cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestInto("main", "main"), HEAD_SHA,
                    REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).isTrue();
        }

        /** A head Skills has not read yet is one its guards have not checked. */
        @Test
        @DisplayName("A pull request whose approved head Skills has not read yet is not cleared")
        void headSkillsHasNotRead_isNotCleared() {
            // Arrange: Skills last recorded an older head.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(OLDER_HEAD_SHA);

            // Act and Assert: the approved head is not cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestInto("main", "main"), HEAD_SHA,
                    REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).isFalse();
        }

        /** A change of agent configuration fails a check run the branch rules do not require. */
        @Test
        @DisplayName("A pull request Skills found changing agent configuration is not cleared")
        void agentConfigurationChanged_isNotCleared() {
            // Arrange: Skills read the approved head, but an earlier head changed agent configuration.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);
            agentPullRequest.setAgentConfigHeadSha(OLDER_HEAD_SHA);

            // Act and Assert: the pull request is not cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestInto("main", "main"), HEAD_SHA,
                    REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).isFalse();
        }

        /** A push Skills did not allow fails a check run the branch rules do not require. */
        @Test
        @DisplayName("A pull request that got a push Skills did not allow is not cleared")
        void pushNotAllowed_isNotCleared() {
            // Arrange: Skills read the approved head, but a head came without an allowance.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);
            agentPullRequest.setUncheckedPushHeadSha(HEAD_SHA);

            // Act and Assert: the pull request is not cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestInto("main", "main"), HEAD_SHA,
                    REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).isFalse();
        }

        /** A head Skills could not check may hide what its guards look for. */
        @Test
        @DisplayName("A pull request with a head Skills could not check is not cleared")
        void headNotChecked_isNotCleared() {
            // Arrange: Skills read the approved head, but could not read its changed files.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);
            agentPullRequest.setNotCheckedHeadSha(HEAD_SHA);

            // Act and Assert: the pull request is not cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestInto("main", "main"), HEAD_SHA,
                    REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).isFalse();
        }

        /** Only a merge into the default branch ships; a branch GitHub did not name counts as another branch. */
        @ParameterizedTest(name = "default branch {0}")
        @NullSource
        @ValueSource(strings = {"develop"})
        @DisplayName("A pull request that does not merge into the default branch is not cleared")
        void baseNotTheDefaultBranch_isNotCleared(String defaultBranch) {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: a pull request into main, which is not the default branch, is not cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestInto("main", defaultBranch),
                    HEAD_SHA, REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).isFalse();
        }

        /** An agent's pull request as large as the team keeps a pull request reviewable may still merge alone. */
        @Test
        @DisplayName("A pull request with exactly 600 added plus deleted lines is cleared")
        void exactlyTheLineLimit_isCleared() {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: 450 added and 150 deleted lines are cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestIntoMainChanging(450, 150),
                    HEAD_SHA, REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).isTrue();
        }

        /** An agent's pull request larger than the team keeps a pull request reviewable waits for a person. */
        @Test
        @DisplayName("A pull request with 601 added plus deleted lines is not cleared")
        void oneLineOverTheLimit_isNotCleared() {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: 451 added and 150 deleted lines are not cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestIntoMainChanging(451, 150),
                    HEAD_SHA, REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).isFalse();
        }

        /** A size GitHub did not give is unknown, and an unknown size is not small. */
        @Test
        @DisplayName("A pull request whose added lines GitHub did not count is not cleared")
        void addedLinesNotCounted_isNotCleared() {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: a pull request without its added lines is not cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestIntoMainChanging(null, 150),
                    HEAD_SHA, REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).isFalse();
        }

        /** The reviewer agent's approval stands in for a second person, so its own run's work waits for one. */
        @Test
        @DisplayName("A pull request the reviewer agent's own run opened is not cleared")
        void reviewerAgentsOwnRun_isNotCleared() {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: the pull request the reviewer agent's own run opened is not cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestInto("main", "main"), HEAD_SHA,
                    REPOSITORY, reviewerAgentId, AgentPullRequestSizeCheckState.ABSENT)).isFalse();
        }

        /** A run Skills cannot find names no agent, and work of an unknown agent is not cleared. */
        @Test
        @DisplayName("A pull request whose run Skills cannot find is not cleared")
        void runNotFound_isNotCleared() {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: without the agent of the run that opened it, the pull request is not cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestInto("main", "main"), HEAD_SHA,
                    REPOSITORY, null, AgentPullRequestSizeCheckState.ABSENT)).isFalse();
        }

        /** Only the reviewer agent's own work is held back; another agent's run still merges on its approval. */
        @Test
        @DisplayName("A pull request another agent's run opened is cleared")
        void anotherAgentsRun_isCleared() {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: the pull request another agent's run opened is cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestInto("main", "main"), HEAD_SHA,
                    REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).isTrue();
        }

        /**
         * The repository's size check leaves tests and generated files out, so a pull request it passed is small
         * enough to review even when GitHub's total of every file is larger.
         */
        @Test
        @DisplayName("A pull request the repository's size check passed is cleared, with 811 lines in GitHub's count")
        void sizeCheckPassedAboveGithubsLineLimit_isCleared() {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: 811 added lines in GitHub's count, with the size check passed, are cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestIntoMainChanging(811, 0),
                    HEAD_SHA, REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.PASSED)).isTrue();
        }

        /**
         * A size check still running, failed, or not read shows nothing about the size, so the pull request waits for
         * a person even when GitHub's count is small.
         */
        @Test
        @DisplayName("A pull request whose size check has not passed is not cleared, even when GitHub's count is "
                + "small")
        void sizeCheckNotPassed_isNotCleared() {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: 400 lines in GitHub's count, with the size check not passed, are not cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestIntoMainChanging(400, 0),
                    HEAD_SHA, REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.NOT_PASSED)).isFalse();
        }

        /** In a repository without its own size check, GitHub's count still decides and holds the limit. */
        @Test
        @DisplayName("Without a size check, a pull request with 811 lines in GitHub's count is not cleared")
        void noSizeCheckAboveTheLineLimit_isNotCleared() {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: 811 added lines in GitHub's count, without a size check, are not cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestIntoMainChanging(811, 0),
                    HEAD_SHA, REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).isFalse();
        }

        /**
         * The size check also passes a larger pull request that carries the override label, which is a person's call,
         * so its pass says nothing about the size and GitHub's count holds the limit.
         */
        @Test
        @DisplayName("A passed size check on a pull request with the override label and 811 lines in GitHub's count "
                + "is not cleared")
        void sizeCheckPassedWithOverrideLabelAboveTheLineLimit_isNotCleared() {
            // Arrange: Skills read the approved head and flagged nothing; the pull request carries the override label.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);
            GithubPullRequestPayload pullRequest = pullRequestIntoMainChanging(811, 0,
                    List.of(new GithubLabelPayload("size/override")));

            // Act and Assert: 811 added lines in GitHub's count are not cleared, though the size check passed.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA, REPOSITORY,
                    openingAgentId, AgentPullRequestSizeCheckState.PASSED)).isFalse();
        }

        /** With the override label, a pull request GitHub counts as small enough to review still merges alone. */
        @Test
        @DisplayName("A passed size check on a pull request with the override label and 400 lines in GitHub's count "
                + "is cleared")
        void sizeCheckPassedWithOverrideLabelWithinTheLineLimit_isCleared() {
            // Arrange: Skills read the approved head and flagged nothing; the pull request carries the override label.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);
            GithubPullRequestPayload pullRequest = pullRequestIntoMainChanging(400, 0,
                    List.of(new GithubLabelPayload("size/override")));

            // Act and Assert: 400 added lines in GitHub's count are cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA, REPOSITORY,
                    openingAgentId, AgentPullRequestSizeCheckState.PASSED)).isTrue();
        }

        /** Labels GitHub did not give may hold the override, so GitHub's count holds the limit. */
        @Test
        @DisplayName("A passed size check on a pull request whose labels GitHub did not give, with 811 lines in "
                + "GitHub's count, is not cleared")
        void sizeCheckPassedWithLabelsUnknownAboveTheLineLimit_isNotCleared() {
            // Arrange: Skills read the approved head and flagged nothing; GitHub gave no labels for the pull request.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);
            GithubPullRequestPayload pullRequest = pullRequestIntoMainChanging(811, 0, null);

            // Act and Assert: 811 added lines in GitHub's count are not cleared, though the size check passed.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA, REPOSITORY,
                    openingAgentId, AgentPullRequestSizeCheckState.PASSED)).isFalse();
        }

        /** Only the override label makes a pass say nothing about the size; other labels leave the pass deciding. */
        @Test
        @DisplayName("A passed size check on a pull request with other labels clears 811 lines in GitHub's count")
        void sizeCheckPassedWithOtherLabelsAboveTheLineLimit_isCleared() {
            // Arrange: Skills read the approved head and flagged nothing; the pull request carries other labels only.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);
            GithubPullRequestPayload pullRequest = pullRequestIntoMainChanging(811, 0,
                    List.of(new GithubLabelPayload("skills"), new GithubLabelPayload("size/large")));

            // Act and Assert: 811 added lines in GitHub's count are cleared by the size check.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA, REPOSITORY,
                    openingAgentId, AgentPullRequestSizeCheckState.PASSED)).isTrue();
        }

        /** A passed size check clears the size while GitHub's total stays within the ceiling. */
        @Test
        @DisplayName("A passed size check clears a pull request with 1400 lines in GitHub's count")
        void sizeCheckPassedWithinTheCeiling_isCleared() {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: 1400 added lines in GitHub's count, with the size check passed, are cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestIntoMainChanging(1400, 0),
                    HEAD_SHA, REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.PASSED)).isTrue();
        }

        /**
         * The size check's excluded paths match by folder name, so code in a folder named like fixtures counts
         * nothing there; GitHub's total above the ceiling keeps the change with a person.
         */
        @Test
        @DisplayName("A passed size check does not clear a pull request with 1600 lines in GitHub's count")
        void sizeCheckPassedAboveTheCeiling_isNotCleared() {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: 1600 lines in GitHub's count are not cleared, though the size check passed.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestIntoMainChanging(1200, 400),
                    HEAD_SHA, REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.PASSED)).isFalse();
        }

        /** In a repository without its own size check, a pull request GitHub counts as small still merges alone. */
        @Test
        @DisplayName("Without a size check, a pull request with 400 lines in GitHub's count is cleared")
        void noSizeCheckWithinTheLineLimit_isCleared() {
            // Arrange: Skills read the approved head and flagged nothing.
            AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA);

            // Act and Assert: 400 added lines in GitHub's count, without a size check, are cleared.
            assertThat(validator.isClearedForAutoMerge(agentPullRequest, pullRequestIntoMainChanging(400, 0),
                    HEAD_SHA, REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).isTrue();
        }
    }

    @Nested
    @DisplayName("Judging whether the branch rules are sufficient for auto-merge")
    class AreBranchRulesSufficientForAutoMerge {

        /** Rules that stop a head that is behind or not reviewed make auto-merge safe, however they are spread. */
        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidatorUnitTest"
                + "#sufficientBranchRules")
        @DisplayName("Rules that require an up-to-date branch and an approval of the latest push are sufficient")
        void everyConditionMet_isSufficient(String situation, List<GithubBranchRulePayload> rules) {
            // Arrange: GitHub answers all rules of the branch.
            when(githubReviewerClient.listBranchRules(REPOSITORY, NUMBER, "main"))
                    .thenReturn(new GithubBranchRuleListPayload(rules, true));

            // Act: the rules of the branch are judged.
            boolean sufficient = validator.areBranchRulesSufficientForAutoMerge(REPOSITORY, NUMBER, "main");

            // Assert: they are sufficient.
            assertThat(sufficient).isTrue();
        }

        /** One missing condition is enough to leave the merge to a person. */
        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidatorUnitTest"
                + "#insufficientBranchRules")
        @DisplayName("Rules that lack one condition are not sufficient")
        void conditionMissing_isNotSufficient(String situation, List<GithubBranchRulePayload> rules,
                                              boolean allRulesRead) {
            // Arrange: GitHub answers the rules, cut off or not.
            when(githubReviewerClient.listBranchRules(REPOSITORY, NUMBER, "main"))
                    .thenReturn(new GithubBranchRuleListPayload(rules, allRulesRead));

            // Act: the rules of the branch are judged.
            boolean sufficient = validator.areBranchRulesSufficientForAutoMerge(REPOSITORY, NUMBER, "main");

            // Assert: they are not sufficient.
            assertThat(sufficient).isFalse();
        }

        /** The caller handles a failed read, so it gets the client's own error. */
        @Test
        @DisplayName("Rules that cannot be read pass the client's own error on")
        void branchRulesReadFails_throwsTheClientsError() {
            // Arrange: the rules cannot be read.
            BadGatewayException failure = new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
            when(githubReviewerClient.listBranchRules(REPOSITORY, NUMBER, "main")).thenThrow(failure);

            // Act: the rules of the branch are judged.
            BadGatewayException thrown = assertThrows(BadGatewayException.class,
                    () -> validator.areBranchRulesSufficientForAutoMerge(REPOSITORY, NUMBER, "main"));

            // Assert: the same error comes out.
            assertThat(thrown).isSameAs(failure);
        }
    }

    @Nested
    @DisplayName("Requiring the head the review was written on")
    class EnsureHeadCurrent {

        /** The head the agent read is still the head. */
        @Test
        @DisplayName("The current head passes")
        void currentHead_passes() {
            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureHeadCurrent(pullRequest(GithubPullRequestState.OPEN, AUTHOR_LOGIN),
                    HEAD_SHA, REPOSITORY)).doesNotThrowAnyException();
        }

        /** A newer head was not reviewed, and the refusal names both commits. */
        @Test
        @DisplayName("A moved head is refused with SKL_AGW_049 naming both commits")
        void movedHead_isRefusedNamingBothCommits() {
            // Act: the review names an older head than GitHub reports.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensureHeadCurrent(pullRequest(GithubPullRequestState.OPEN, AUTHOR_LOGIN),
                            OLDER_HEAD_SHA, REPOSITORY));

            // Assert: the refusal names the review's head and the current head.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainSkillsError.AGW_REVIEW_HEAD_MOVED.getCode());
            assertThat(refusal.getErrorValues())
                    .isEqualTo(Map.of("headSha", OLDER_HEAD_SHA, "currentHeadSha", HEAD_SHA));
        }
    }

    @Nested
    @DisplayName("Holding an approval back during an open run")
    class EnsureNoOpenRunForApproval {

        @Test
        @DisplayName("An approval during an open run is refused with SKL_AGW_016")
        void openRun_isRefused() {
            // Act: the ticket of the approved pull request has an open run.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensureNoOpenRunForApproval(true, anAgentPullRequestAt(HEAD_SHA)));

            // Assert: the refusal names the open run.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainSkillsError.AGW_RUN_OPEN.getCode());
        }

        @Test
        @DisplayName("An approval without an open run passes, also for a pull request no agent run opened")
        void noOpenRun_passes() {
            // Act and Assert: the check passes without reading the pull request.
            assertThatCode(() -> validator.ensureNoOpenRunForApproval(false, null)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Requiring that the recorded head did not move past the reviewed one")
    class EnsureRecordedHeadNotMoved {

        @Test
        @DisplayName("A recorded head that moved to another one is refused with SKL_AGW_049 and no further values")
        void movedToAnotherHead_isRefusedWithoutFurtherValues() {
            // Act: the record moves from the reviewed head to another one.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensureRecordedHeadNotMoved(HEAD_SHA, OLDER_HEAD_SHA, HEAD_SHA, REPOSITORY));

            // Assert: the refusal carries its code alone; the commits stay in the log.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainSkillsError.AGW_REVIEW_HEAD_MOVED.getCode());
            assertThat(refusal.getErrorValues()).isNullOrEmpty();
        }

        @ParameterizedTest(name = "from {0} to {1}")
        @CsvSource({OLDER_HEAD_SHA + "," + OLDER_HEAD_SHA, OLDER_HEAD_SHA + "," + HEAD_SHA, ","})
        @DisplayName("A recorded head that did not move, moved to the reviewed one or is unknown passes")
        void notMovedPastTheReviewedHead_passes(String firstHeadSha, String freshHeadSha) {
            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureRecordedHeadNotMoved(firstHeadSha, freshHeadSha, HEAD_SHA,
                    REPOSITORY)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Whether the sweep asks for a review of an open pull request as GitHub shows it")
    class IsOpenPullRequestReviewWanted {

        /** An open pull request at the recorded head passes the same rules as a delivery. */
        @Test
        @DisplayName("An open pull request at the recorded head, into the default branch, by an active member wants a "
                + "review")
        void openAtTheRecordedHeadByAnActiveMember_wantsAReview() {
            // Arrange: the author's login is on an active membership.
            when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, AUTHOR_LOGIN))
                    .thenReturn(Optional.of(member(OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE)));

            // Act and Assert: the pull request wants a review.
            assertThat(validator.isOpenPullRequestReviewWanted(anAgentPullRequestNeverAsked(),
                    pullRequest(GithubPullRequestState.OPEN, AUTHOR_LOGIN), reviewerAgentId)).isTrue();
        }

        /** A draft is not ready, as for a delivery. */
        @Test
        @DisplayName("A draft wants no review, without a member lookup")
        void draft_wantsNoReview() {
            // Act and Assert: the draft wants no review.
            assertThat(validator.isOpenPullRequestReviewWanted(anAgentPullRequestNeverAsked(),
                    pullRequest(GithubPullRequestState.DRAFT, AUTHOR_LOGIN), reviewerAgentId)).isFalse();

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }

        /** The ask is about the head Skills recorded; the next sweep records a moved head first. */
        @Test
        @DisplayName("A head that moved since Skills recorded it wants no review yet, without a member lookup")
        void headMoved_wantsNoReviewYet() {
            // Arrange: Skills recorded an older head than GitHub shows.
            AgentPullRequest olderHead = AgentPullRequest.builder().organizationId(organizationId)
                    .repositoryFullName(REPOSITORY).number(NUMBER).headSha(OLDER_HEAD_SHA).build();

            // Act and Assert: the pull request wants no review yet.
            assertThat(validator.isOpenPullRequestReviewWanted(olderHead,
                    pullRequest(GithubPullRequestState.OPEN, AUTHOR_LOGIN), reviewerAgentId)).isFalse();

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }

        /** The rules a delivery and the sweep share apply here too, the review list among them. */
        @Test
        @DisplayName("A repository off the review list wants no review, without a member lookup")
        void repositoryNotListed_wantsNoReview() {
            // Arrange: the review list names another repository.
            properties.setRepositories(List.of("korurlabs/other"));

            // Act and Assert: the pull request wants no review.
            assertThat(validator.isOpenPullRequestReviewWanted(anAgentPullRequestNeverAsked(),
                    pullRequest(GithubPullRequestState.OPEN, AUTHOR_LOGIN), reviewerAgentId)).isFalse();

            // Assert: no member was looked up.
            verifyNoInteractions(organizationMemberQueryService);
        }
    }

    @Nested
    @DisplayName("Whether the sweep is due to ask for a review of a head")
    class IsReviewAskDue {

        /** A head nobody asked for yet, after a lost delivery, is asked for once its wait has passed. */
        @Test
        @DisplayName("A head never asked for is due long after the wait")
        void neverAsked_isDue() {
            // Act and Assert: the head is due.
            assertThat(validator.isReviewAskDue(anAgentPullRequestNeverAsked(), reviewerAgentId, NOW)).isTrue();
        }

        /** The delivery's ask is not recorded before Skills has the row, so it may still bring its verdict. */
        @Test
        @DisplayName("A head never asked for, of a pull request recorded 29 minutes ago, is not due")
        void neverAskedAndRecordedInsideTheWait_isNotDue() {
            // Arrange: Skills recorded the pull request 29 minutes ago.
            AgentPullRequest recorded = anAgentPullRequestNeverAskedCreatedAt(NOW.minusSeconds(29 * 60));

            // Act and Assert: the head is not due.
            assertThat(validator.isReviewAskDue(recorded, reviewerAgentId, NOW)).isFalse();
        }

        /** The wait is over once it has passed in full, so a sweep at that very moment asks. */
        @Test
        @DisplayName("A head never asked for, of a pull request recorded exactly 30 minutes ago, is due")
        void neverAskedAndRecordedExactlyTheWaitAgo_isDue() {
            // Arrange: Skills recorded the pull request exactly 30 minutes ago.
            AgentPullRequest recorded = anAgentPullRequestNeverAskedCreatedAt(NOW.minusSeconds(30 * 60));

            // Act and Assert: the head is due.
            assertThat(validator.isReviewAskDue(recorded, reviewerAgentId, NOW)).isTrue();
        }

        /** A new commit on an older pull request gets its own wait, counted from when Skills recorded it. */
        @Test
        @DisplayName("A head never asked for, pushed 29 minutes ago to an older pull request, is not due")
        void neverAskedAndPushedInsideTheWait_isNotDue() {
            // Arrange: the head of a pull request recorded long ago was pushed 29 minutes ago.
            AgentPullRequest pushed = anAgentPullRequestNeverAsked();
            pushed.setHeadPushedAt(NOW.minusSeconds(29 * 60));

            // Act and Assert: the head is not due.
            assertThat(validator.isReviewAskDue(pushed, reviewerAgentId, NOW)).isFalse();
        }

        /** A new commit whose delivery was lost is asked for once its own wait has passed. */
        @Test
        @DisplayName("A head never asked for, pushed 31 minutes ago to an older pull request, is due")
        void neverAskedAndPushedAfterTheWait_isDue() {
            // Arrange: the head of a pull request recorded long ago was pushed 31 minutes ago.
            AgentPullRequest pushed = anAgentPullRequestNeverAsked();
            pushed.setHeadPushedAt(NOW.minusSeconds(31 * 60));

            // Act and Assert: the head is due.
            assertThat(validator.isReviewAskDue(pushed, reviewerAgentId, NOW)).isTrue();
        }

        /** The sweep checks the folder itself, so an entry with one is due like a whole repository. */
        @Test
        @DisplayName("A head never asked for in a repository listed with a folder is due long after the wait")
        void listedWithFolder_isDue() {
            // Arrange: the repository is listed with a folder.
            properties.setRepositories(List.of("korurlabs/oba:apps/web"));

            // Act and Assert: the head is due.
            assertThat(validator.isReviewAskDue(anAgentPullRequestNeverAsked(), reviewerAgentId, NOW)).isTrue();
        }

        /** A pushed head is a new head: the asks for the head before it do not count. */
        @Test
        @DisplayName("A head pushed 31 minutes ago is due, though the head before it was asked for as often as "
                + "allowed, a minute ago")
        void anotherHeadAsked_isDue() {
            // Arrange: the older head used up its asks, and the new head was pushed 31 minutes ago.
            AgentPullRequest pushed = anAgentPullRequestAsked(OLDER_HEAD_SHA, 3, 1);
            pushed.setHeadPushedAt(NOW.minusSeconds(31 * 60));

            // Act and Assert: the new head is due.
            assertThat(validator.isReviewAskDue(pushed, reviewerAgentId, NOW)).isTrue();
        }

        /** An ask for the head before it does not shorten the wait of a new head, whose own delivery asks for it. */
        @Test
        @DisplayName("A head pushed just now, after an ask for the head before it, is not due")
        void anotherHeadAskedAndNewHeadJustPushed_isNotDue() {
            // Arrange: the older head was asked for 31 minutes ago, and the new head was pushed just now.
            AgentPullRequest pushed = anAgentPullRequestAsked(OLDER_HEAD_SHA, 1, 31);
            pushed.setHeadPushedAt(NOW);

            // Act and Assert: the new head is not due.
            assertThat(validator.isReviewAskDue(pushed, reviewerAgentId, NOW)).isFalse();
        }

        /** The last ask may still bring its verdict while it is inside its wait. */
        @Test
        @DisplayName("A head asked for 29 minutes ago is not due")
        void askedInsideTheWait_isNotDue() {
            // Act and Assert: the head is not due.
            assertThat(validator.isReviewAskDue(anAgentPullRequestAsked(HEAD_SHA, 1, 29), reviewerAgentId, NOW))
                    .isFalse();
        }

        /** An ask that brought no verdict within its wait is made again. */
        @Test
        @DisplayName("A head asked for once, 31 minutes ago, is due")
        void askedOnceAfterTheWait_isDue() {
            // Act and Assert: the head is due.
            assertThat(validator.isReviewAskDue(anAgentPullRequestAsked(HEAD_SHA, 1, 31), reviewerAgentId, NOW))
                    .isTrue();
        }

        /** After the allowed asks a head without a verdict is left to a person. */
        @Test
        @DisplayName("A head asked for three times is not due, even long after the wait")
        void askedAsOftenAsAllowed_isNotDue() {
            // Act and Assert: the head is not due.
            assertThat(validator.isReviewAskDue(anAgentPullRequestAsked(HEAD_SHA, 3, 600), reviewerAgentId, NOW))
                    .isFalse();
        }

        /** A head the reviewer agent gave its verdict on is never asked for again. */
        @Test
        @DisplayName("A head with a verdict is not due")
        void headWithAVerdict_isNotDue() {
            // Arrange: the reviewer agent posted its verdict on the head after one ask.
            AgentPullRequest reviewed = anAgentPullRequestAsked(HEAD_SHA, 1, 31);
            reviewed.setReviewedHeadSha(HEAD_SHA);

            // Act and Assert: the head is not due.
            assertThat(validator.isReviewAskDue(reviewed, reviewerAgentId, NOW)).isFalse();
        }

        /** Without a reviewer agent nobody can be asked. */
        @Test
        @DisplayName("Without a reviewer agent a head is not due")
        void noReviewerAgent_isNotDue() {
            // Act and Assert: without a reviewer agent the head is not due.
            assertThat(validator.isReviewAskDue(anAgentPullRequestNeverAsked(), null, NOW)).isFalse();
        }

        /** The reviewer agent reviews only the repositories on the review list. */
        @Test
        @DisplayName("A head of a repository off the review list is not due")
        void repositoryNotListed_isNotDue() {
            // Arrange: the review list names another repository.
            properties.setRepositories(List.of("korurlabs/other"));

            // Act and Assert: off the review list the head is not due.
            assertThat(validator.isReviewAskDue(anAgentPullRequestNeverAsked(), reviewerAgentId, NOW)).isFalse();
        }
    }

    @Nested
    @DisplayName("Whether the sweep follows a pull request until its merge")
    class IsMergeFollowed {

        // Makes the author's login a membership of the given status.
        private void authorIsAMember(OrganizationMemberStatus status) {
            when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, AUTHOR_LOGIN))
                    .thenReturn(Optional.of(member(OrganizationMemberRole.MEMBER, status)));
        }

        // The recorded head is the same commit in whatever case it is written.
        @ParameterizedTest(name = "recorded head {0}")
        @ValueSource(strings = {HEAD_SHA, "0123456789ABCDEF0123456789ABCDEF01234567"})
        @DisplayName("An open pull request at the recorded head by an active member is followed")
        void openAtTheRecordedHeadByAnActiveMember_isFollowed(String recordedHeadSha) {
            // Arrange: the row holds the head, and the author is an active member.
            AgentPullRequest recorded = anAgentPullRequestNeverAsked();
            recorded.setHeadSha(recordedHeadSha);
            authorIsAMember(OrganizationMemberStatus.ACTIVE);

            // Act and Assert: the pull request is followed.
            assertThat(validator.isMergeFollowed(recorded, pullRequest(GithubPullRequestState.OPEN, AUTHOR_LOGIN)))
                    .isTrue();
        }

        // Only an open pull request that is ready can still be merged.
        @ParameterizedTest(name = "{0}")
        @EnumSource(value = GithubPullRequestState.class, names = "OPEN", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("A pull request that is a draft, closed or merged is not followed")
        void notOpen_isNotFollowed(GithubPullRequestState state) {
            // Act and Assert: the pull request is not followed.
            assertThat(validator.isMergeFollowed(anAgentPullRequestNeverAsked(), pullRequest(state, AUTHOR_LOGIN)))
                    .isFalse();
        }

        // What Skills knows about another commit says nothing about the head GitHub shows.
        @ParameterizedTest(name = "recorded head {0}")
        @NullSource
        @ValueSource(strings = OLDER_HEAD_SHA)
        @DisplayName("A pull request at another head than the recorded one, or with none recorded, is not followed")
        void notAtTheRecordedHead_isNotFollowed(String recordedHeadSha) {
            // Arrange: the row holds another head, or none.
            AgentPullRequest recorded = anAgentPullRequestNeverAsked();
            recorded.setHeadSha(recordedHeadSha);

            // Act and Assert: the pull request is not followed.
            assertThat(validator.isMergeFollowed(recorded, pullRequest(GithubPullRequestState.OPEN, AUTHOR_LOGIN)))
                    .isFalse();
        }

        // A login alone is not enough: the membership behind it must be active.
        @ParameterizedTest(name = "{0}")
        @EnumSource(value = OrganizationMemberStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("A pull request whose author is no active member is not followed")
        void authorNoActiveMember_isNotFollowed(OrganizationMemberStatus status) {
            // Arrange: the author's membership is not active.
            authorIsAMember(status);

            // Act and Assert: the pull request is not followed.
            assertThat(validator.isMergeFollowed(anAgentPullRequestNeverAsked(),
                    pullRequest(GithubPullRequestState.OPEN, AUTHOR_LOGIN))).isFalse();
        }
    }

    @Nested
    @DisplayName("Whether an open code quality warning is due to be reported")
    class IsCodeQualityWarningDue {

        // The row of an old pull request whose head was pushed the given seconds ago.
        private AgentPullRequest aHeadPushedSecondsAgo(long seconds) {
            AgentPullRequest pushed = anAgentPullRequestNeverAsked();
            pushed.setHeadPushedAt(NOW.minusSeconds(seconds));
            return pushed;
        }

        // Whether the warning is due now, when GitHub shows the row's head with or without an open warning.
        private boolean isDueNow(AgentPullRequest agentPullRequest, boolean warningOpen) {
            return validator.isCodeQualityWarningDue(agentPullRequest,
                    new GithubMergeStatePayload(HEAD_SHA, warningOpen, false, "BLOCKED", false, false), NOW);
        }

        @Test
        @DisplayName("A warning read on another head than the recorded one is not due")
        void readOnAnotherHead_isNotDue() {
            // Act and Assert: the warning is not due.
            assertThat(validator.isCodeQualityWarningDue(aHeadPushedSecondsAgo(60 * 60),
                    new GithubMergeStatePayload(OLDER_HEAD_SHA, true, false, "BLOCKED", false, false), NOW)).isFalse();
        }

        // The wait is over once it has passed in full, so a sweep at that very moment reports.
        @Test
        @DisplayName("A warning on a head pushed exactly 15 minutes ago is due")
        void pushedExactlyTheWaitAgo_isDue() {
            // Act and Assert: the warning is due.
            assertThat(isDueNow(aHeadPushedSecondsAgo(15 * 60), true)).isTrue();
        }

        // The open thread may still belong to the previous commit until the new one is analysed.
        @Test
        @DisplayName("A warning on a head pushed a second less than 15 minutes ago is not due")
        void pushedInsideTheWait_isNotDue() {
            // Act and Assert: the warning is not due, although the pull request itself is old.
            assertThat(isDueNow(aHeadPushedSecondsAgo(15 * 60 - 1), true)).isFalse();
        }

        // A head that never moved has no push time, so the wait counts from when Skills recorded the pull request.
        @Test
        @DisplayName("Without a push time the 15 minutes count from the creation of the pull request")
        void noPushTime_countsFromTheCreation() {
            // Arrange: one pull request was recorded exactly the wait ago, another a second later.
            AgentPullRequest pastTheWait = anAgentPullRequestNeverAskedCreatedAt(NOW.minusSeconds(15 * 60));
            AgentPullRequest insideTheWait = anAgentPullRequestNeverAskedCreatedAt(NOW.minusSeconds(15 * 60 - 1));

            // Act and Assert: only the first one is due.
            assertThat(isDueNow(pastTheWait, true)).isTrue();
            assertThat(isDueNow(insideTheWait, true)).isFalse();
        }

        // One report per head is enough, in whatever case the commit is written.
        @Test
        @DisplayName("A head that was already reported is not due again")
        void headAlreadyReported_isNotDue() {
            // Arrange: this very head was reported before.
            AgentPullRequest reported = aHeadPushedSecondsAgo(60 * 60);
            reported.setCodeQualityHeadSha(HEAD_SHA.toUpperCase());

            // Act and Assert: the warning is not due.
            assertThat(isDueNow(reported, true)).isFalse();
        }

        // A push that did not fix the warning is told to the agent again.
        @Test
        @DisplayName("A new head is due although an earlier head was reported")
        void earlierHeadReported_isDue() {
            // Arrange: the report was about the head before this one.
            AgentPullRequest pushedAgain = aHeadPushedSecondsAgo(60 * 60);
            pushedAgain.setCodeQualityHeadSha(OLDER_HEAD_SHA);

            // Act and Assert: the warning is due.
            assertThat(isDueNow(pushedAgain, true)).isTrue();
        }

        @Test
        @DisplayName("A head without an open warning is not due")
        void noOpenWarning_isNotDue() {
            // Act and Assert: nothing is due.
            assertThat(isDueNow(aHeadPushedSecondsAgo(60 * 60), false)).isFalse();
        }
    }

    @Nested
    @DisplayName("The next step about a pull request stuck outside the merge queue")
    class SelectMergeRetryStep {

        private static final Duration WAIT = Duration.ofMinutes(5);
        private static final Duration ALMOST_THE_WAIT = WAIT.minusSeconds(1);
        private static final GithubMergeStatePayload STUCK = shows("CLEAN", true, true, false, false);

        private static GithubMergeStatePayload shows(String status, boolean approved, boolean autoMergeOn,
                                                     boolean inMergeQueue, boolean warningOpen) {
            return new GithubMergeStatePayload(HEAD_SHA, warningOpen, approved, status, autoMergeOn, inMergeQueue);
        }

        private static Consumer<AgentPullRequest> seenStuck(Duration ago) {
            return (AgentPullRequest row) -> row.setMergeStuckSince(NOW.minus(ago));
        }

        private static Consumer<AgentPullRequest> attemptBegan(Duration ago) {
            return seenStuck(ago).andThen((AgentPullRequest row) -> row.setMergeRetryOpen(true));
        }

        // The row of an approved head first seen stuck twice the wait ago, with the given change.
        private AgentPullRequest aStuckRow(Consumer<AgentPullRequest> change) {
            AgentPullRequest row = anAgentPullRequestAt(HEAD_SHA);
            row.setReviewedHeadSha(HEAD_SHA.toUpperCase());
            row.setMergeStuckHeadSha(HEAD_SHA.toUpperCase());
            row.setMergeStuckSince(NOW.minus(WAIT.multipliedBy(2)));
            change.accept(row);
            return row;
        }

        static List<Arguments> steps() {
            Consumer<AgentPullRequest> asItIs = (AgentPullRequest row) -> {};
            Consumer<AgentPullRequest> notSeen = (AgentPullRequest row) -> row.setMergeStuckSince(null);
            GithubMergeStatePayload autoMergeOff = shows("CLEAN", true, false, false, false);
            GithubMergeStatePayload blocked = shows("BLOCKED", true, true, false, false);
            return List.of(
                    Arguments.of("GitHub shows another head", asItIs,
                            new GithubMergeStatePayload(OLDER_HEAD_SHA, false, true, "CLEAN", true, false),
                            AgentMergeRetryStep.NONE),
                    Arguments.of("no head recorded",
                            (Consumer<AgentPullRequest>) (AgentPullRequest row) -> row.setHeadSha(null), STUCK,
                            AgentMergeRetryStep.NONE),
                    Arguments.of("left to a person",
                            (Consumer<AgentPullRequest>) (AgentPullRequest row) ->
                                    row.setMergeLeftToPerson(true), STUCK,
                            AgentMergeRetryStep.NONE),
                    Arguments.of("attempt still running", attemptBegan(ALMOST_THE_WAIT), autoMergeOff,
                            AgentMergeRetryStep.NONE),
                    Arguments.of("old attempt, auto-merge on", attemptBegan(WAIT), STUCK,
                            AgentMergeRetryStep.CLOSE_ATTEMPT),
                    Arguments.of("old attempt, queued", attemptBegan(WAIT),
                            shows("CLEAN", true, false, true, false), AgentMergeRetryStep.CLOSE_ATTEMPT),
                    Arguments.of("old attempt, neither", attemptBegan(WAIT), autoMergeOff,
                            AgentMergeRetryStep.REPORT_LOST_ATTEMPT),
                    Arguments.of("old attempt while GitHub still computes", attemptBegan(WAIT),
                            shows("UNKNOWN", true, false, false, false), AgentMergeRetryStep.REPORT_LOST_ATTEMPT),
                    Arguments.of("GitHub still computes", asItIs, shows("UNKNOWN", true, true, false, false),
                            AgentMergeRetryStep.NONE),
                    Arguments.of("checks still run", asItIs, blocked, AgentMergeRetryStep.FORGET_SIGHTING),
                    Arguments.of("changes requested on the reviewed head",
                            (Consumer<AgentPullRequest>) (AgentPullRequest row) ->
                                    row.setChangesRequestedUrl("https://github.com/r"),
                            shows("CLEAN", false, true, false, false), AgentMergeRetryStep.FORGET_SIGHTING),
                    Arguments.of("no verdict on any head",
                            (Consumer<AgentPullRequest>) (AgentPullRequest row) -> row.setReviewedHeadSha(null), STUCK,
                            AgentMergeRetryStep.FORGET_SIGHTING),
                    Arguments.of("verdict on an older head",
                            (Consumer<AgentPullRequest>) (AgentPullRequest row) ->
                                    row.setReviewedHeadSha(OLDER_HEAD_SHA), STUCK,
                            AgentMergeRetryStep.FORGET_SIGHTING),
                    Arguments.of("auto-merge off", asItIs, autoMergeOff, AgentMergeRetryStep.FORGET_SIGHTING),
                    Arguments.of("in the merge queue", asItIs, shows("CLEAN", true, true, true, false),
                            AgentMergeRetryStep.FORGET_SIGHTING),
                    Arguments.of("open code quality warning", asItIs, shows("CLEAN", true, true, false, true),
                            AgentMergeRetryStep.FORGET_SIGHTING),
                    Arguments.of("not stuck and never seen", notSeen, blocked, AgentMergeRetryStep.NONE),
                    Arguments.of("first sighting", notSeen, STUCK, AgentMergeRetryStep.RECORD_SIGHTING),
                    Arguments.of("new head after the last attempt",
                            (Consumer<AgentPullRequest>) (AgentPullRequest row) -> {
                        row.setMergeStuckHeadSha(OLDER_HEAD_SHA);
                        row.setMergeRetryCount(3);
                        row.setMergeRetryOpen(true);
                        row.setMergeLeftToPerson(true);
                    }, STUCK, AgentMergeRetryStep.RECORD_SIGHTING),
                    Arguments.of("a second less than the wait", seenStuck(ALMOST_THE_WAIT), STUCK,
                            AgentMergeRetryStep.NONE),
                    Arguments.of("exactly the wait", seenStuck(WAIT), STUCK, AgentMergeRetryStep.ATTEMPT),
                    Arguments.of("two attempts made",
                            (Consumer<AgentPullRequest>) (AgentPullRequest row) -> row.setMergeRetryCount(2), STUCK,
                            AgentMergeRetryStep.ATTEMPT),
                    Arguments.of("three attempts made",
                            (Consumer<AgentPullRequest>) (AgentPullRequest row) -> row.setMergeRetryCount(3), STUCK,
                            AgentMergeRetryStep.REPORT_LIMIT),
                    Arguments.of("a failing check that is not required", asItIs,
                            shows("UNSTABLE", true, true, false, false), AgentMergeRetryStep.ATTEMPT),
                    Arguments.of("a pre-receive hook", asItIs, shows("HAS_HOOKS", true, true, false, false),
                            AgentMergeRetryStep.ATTEMPT));
        }

        @ParameterizedTest(name = "{0}: {3}")
        @MethodSource("steps")
        @DisplayName("The stored state and what GitHub shows decide the next step")
        void storedStateAndGithubsAnswer_selectTheStep(String when, Consumer<AgentPullRequest> change,
                                                       GithubMergeStatePayload mergeState,
                                                       AgentMergeRetryStep expected) {
            // Act and Assert
            assertThat(validator.selectMergeRetryStep(aStuckRow(change), mergeState, NOW)).isEqualTo(expected);
        }
    }

    @Nested
    @DisplayName("Whether a cleared head may still merge by itself")
    class IsMergeStillAllowed {

        private static final String EARLIER_REQUEST_URL = "https://github.com/korurlabs/oba/pull/42#earlier";
        private static final String NEW_REQUEST_URL = "https://github.com/korurlabs/oba/pull/42#new";

        // The row as read when the attempt began, or again later, with the given request for changes.
        private AgentPullRequest aRowWithRequest(String changesRequestedUrl) {
            AgentPullRequest row = anAgentPullRequestAt(HEAD_SHA);
            row.setChangesRequestedUrl(changesRequestedUrl);
            return row;
        }

        static List<Arguments> allowedRows() {
            return List.of(
                    Arguments.of("as it is", null, HEAD_SHA),
                    Arguments.of("head in other letter case", null, HEAD_SHA.toUpperCase()),
                    Arguments.of("an unchanged earlier request for changes", EARLIER_REQUEST_URL, HEAD_SHA));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("allowedRows")
        @DisplayName("An open row at the judged head with nothing new since the snapshot may still merge")
        void nothingNewSinceTheSnapshot_isAllowed(String when, String changesRequestedUrl, String head) {
            // Arrange: the row is unchanged since the snapshot.
            AgentPullRequest snapshot = aRowWithRequest(changesRequestedUrl);
            AgentPullRequest row = aRowWithRequest(changesRequestedUrl);

            // Act and Assert: the head may still merge.
            assertThat(validator.isMergeStillAllowed(row, snapshot, head, false)).isTrue();
        }

        private static UnaryOperator<AgentPullRequest> changed(Consumer<AgentPullRequest> change) {
            return (AgentPullRequest row) -> {
                change.accept(row);
                return row;
            };
        }

        static List<Arguments> refusedRows() {
            UnaryOperator<AgentPullRequest> asItIs = (AgentPullRequest row) -> row;
            UnaryOperator<AgentPullRequest> gone = (AgentPullRequest row) -> null;
            UnaryOperator<AgentPullRequest> newRequest =
                    changed((AgentPullRequest row) -> row.setChangesRequestedUrl(NEW_REQUEST_URL));
            return List.of(
                    Arguments.of("row gone", null, gone, false),
                    Arguments.of("not open", null,
                            changed((AgentPullRequest row) -> row.setState(AgentPullRequestState.CLOSED)), false),
                    Arguments.of("other head", null,
                            changed((AgentPullRequest row) -> row.setHeadSha(OLDER_HEAD_SHA)), false),
                    Arguments.of("left to a person", null,
                            changed((AgentPullRequest row) -> row.setMergeLeftToPerson(true)), false),
                    Arguments.of("a request for changes with none before", null, newRequest, false),
                    Arguments.of("a request for changes other than the earlier one", EARLIER_REQUEST_URL, newRequest,
                            false),
                    Arguments.of("agent configuration changed", null,
                            changed((AgentPullRequest row) -> row.setAgentConfigHeadSha(HEAD_SHA)), false),
                    Arguments.of("unchecked push", null,
                            changed((AgentPullRequest row) -> row.setUncheckedPushHeadSha(HEAD_SHA)), false),
                    Arguments.of("head not checked", null,
                            changed((AgentPullRequest row) -> row.setNotCheckedHeadSha(HEAD_SHA)), false),
                    Arguments.of("open run", null, asItIs, true));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("refusedRows")
        @DisplayName("Each reason on its own keeps the head from merging by itself")
        void oneReasonAgainstTheMerge_isRefused(String when, String earlierRequestUrl,
                                                UnaryOperator<AgentPullRequest> change, boolean openRun) {
            // Arrange: the row read now differs from the snapshot by the one reason.
            AgentPullRequest snapshot = aRowWithRequest(earlierRequestUrl);
            AgentPullRequest row = change.apply(aRowWithRequest(earlierRequestUrl));

            // Act and Assert: the head may no longer merge.
            assertThat(validator.isMergeStillAllowed(row, snapshot, HEAD_SHA, openRun)).isFalse();
        }
    }

    @Nested
    @DisplayName("Whether an ask is the last one a head may get")
    class IsLastReviewAsk {

        /** With three asks allowed, the third ask for a head is its last. */
        @Test
        @DisplayName("The third ask for a head is the last")
        void thirdAsk_isTheLast() {
            // Act and Assert: after two asks for the head, the next is the last.
            assertThat(validator.isLastReviewAsk(anAgentPullRequestAsked(HEAD_SHA, 2, 31))).isTrue();
        }

        /** With three asks allowed, a head asked for once still has one ask after the next. */
        @Test
        @DisplayName("The second ask for a head is not the last")
        void secondAsk_isNotTheLast() {
            // Act and Assert: after one ask for the head, the next is not the last.
            assertThat(validator.isLastReviewAsk(anAgentPullRequestAsked(HEAD_SHA, 1, 31))).isFalse();
        }

        /** The asks for an older head do not count toward a new head's asks. */
        @Test
        @DisplayName("The first ask for a new head is not the last")
        void firstAskForANewHead_isNotTheLast() {
            // Act and Assert: the first ask for the new head is not the last.
            assertThat(validator.isLastReviewAsk(anAgentPullRequestAsked(OLDER_HEAD_SHA, 2, 31))).isFalse();
        }
    }
}
