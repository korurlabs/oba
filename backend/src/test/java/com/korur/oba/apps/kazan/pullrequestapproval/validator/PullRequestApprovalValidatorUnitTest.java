package com.korur.oba.apps.kazan.pullrequestapproval.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestApprovalReview;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.projection.PullRequestApprovalCheckProjection;
import com.korur.oba.apps.kazan.pullrequestapproval.enums.PullRequestApprovalRefusal;
import com.korur.oba.apps.kazan.pullrequestapproval.mock_data.PullRequestApprovalMocks;
import com.korur.oba.apps.kazan.pullrequestapproval.properties.PullRequestApprovalProperties;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestApprovalRepository;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubCommitListPayload;
import com.korur.oba.connect.github.dto.GithubCommitPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.dojo.exception.enums.ExceptionError;
import com.korur.oba.dojo.exception.enums.ExceptionStateError;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class PullRequestApprovalValidatorUnitTest {

    @Mock
    private GithubClient githubClient;
    @Mock
    private GithubApprovalsClient githubApprovalsClient;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private PullRequestApprovalRepository pullRequestApprovalRepository;

    private final PullRequestApprovalProperties properties = new PullRequestApprovalProperties();
    private final UUID organizationId = UUID.randomUUID();
    private final UUID approverId = UUID.randomUUID();

    private PullRequestApprovalValidator validator;

    @BeforeEach
    void setUp() {
        properties.setRepositories(List.of(PullRequestApprovalMocks.REPOSITORY_FULL_NAME));
        validator = new PullRequestApprovalValidator(githubClient, githubApprovalsClient,
                organizationMemberQueryService, pullRequestApprovalRepository, properties, new LoggingService());
    }

    private static void assertRefusal(Throwable thrown, Class<? extends ApplicationException> type,
                                      ExceptionError error) {
        assertThat(thrown).isInstanceOf(type).extracting("errorCode").isEqualTo(error.getCode());
    }

    private static Map<String, Object> errorValues(Throwable thrown) {
        return ((ApplicationException) thrown).getErrorValues();
    }

    private static OrganizationMember member(String githubLogin) {
        return OrganizationMember.builder().githubLogin(githubLogin).build();
    }

    @Nested
    class EnsureGithubEnabled {

        @Test
        void organizationOfTheIntegration_passes() {
            // Arrange
            when(githubClient.isEnabledFor(organizationId)).thenReturn(true);

            // Act and Assert
            assertThatCode(() -> validator.ensureGithubEnabled(organizationId)).doesNotThrowAnyException();
        }

        @Test
        void otherOrganization_throwsNotFoundGithubNotConfigured() {
            // Arrange
            when(githubClient.isEnabledFor(organizationId)).thenReturn(false);

            // Act
            Throwable thrown = catchThrowable(() -> validator.ensureGithubEnabled(organizationId));

            // Assert
            assertRefusal(thrown, NotFoundException.class, ExceptionDomainKazanError.NOT_GITHUB_NOT_CONFIGURED);
        }
    }

    @Nested
    class ApproverLogin {

        @Test
        void findApproverLogin_loginOnTheMembership_returnsIt() {
            // Arrange
            when(organizationMemberQueryService.findMember(organizationId, approverId))
                    .thenReturn(Optional.of(member(PullRequestApprovalMocks.APPROVER_LOGIN)));

            // Act and Assert
            assertThat(validator.findApproverLogin(organizationId, approverId))
                    .isEqualTo(PullRequestApprovalMocks.APPROVER_LOGIN);
        }

        @Test
        void findApproverLogin_membershipWithoutLogin_readsNoOtherOrganizationAndReturnsNull() {
            // Arrange
            when(organizationMemberQueryService.findMember(organizationId, approverId))
                    .thenReturn(Optional.of(member(null)));

            // Act
            String result = validator.findApproverLogin(organizationId, approverId);

            // Assert
            assertThat(result).isNull();
            verify(organizationMemberQueryService).findMember(organizationId, approverId);
            verifyNoMoreInteractions(organizationMemberQueryService);
        }

        @Test
        void findApproverLogin_blankLogin_returnsNull() {
            // Arrange
            when(organizationMemberQueryService.findMember(organizationId, approverId))
                    .thenReturn(Optional.of(member(" ")));

            // Act and Assert
            assertThat(validator.findApproverLogin(organizationId, approverId)).isNull();
        }

        @Test
        void ensureApproverLogin_noMembership_throwsForbiddenNoGithubLogin() {
            // Arrange
            when(organizationMemberQueryService.findMember(organizationId, approverId)).thenReturn(Optional.empty());

            // Act
            Throwable thrown = catchThrowable(() -> validator.ensureApproverLogin(organizationId, approverId));

            // Assert
            assertRefusal(thrown, ForbiddenException.class, ExceptionDomainKazanError.SEC_PULL_REQUEST_APPROVAL_REFUSED);
            assertThat(errorValues(thrown)).containsEntry(PullRequestApprovalConstant.FIELD_REASON,
                    PullRequestApprovalRefusal.NO_GITHUB_LOGIN.name());
        }

        @Test
        void ensureApproverLogin_loginOnTheMembership_returnsIt() {
            // Arrange
            when(organizationMemberQueryService.findMember(organizationId, approverId))
                    .thenReturn(Optional.of(member(PullRequestApprovalMocks.APPROVER_LOGIN)));

            // Act and Assert
            assertThat(validator.ensureApproverLogin(organizationId, approverId))
                    .isEqualTo(PullRequestApprovalMocks.APPROVER_LOGIN);
        }
    }

    @Nested
    class EnsureRepositoryListed {

        @Test
        void listedIgnoringCase_returnsTheListSpelling() {
            // Act and Assert
            assertThat(validator.ensureRepositoryListed("KorurLabs/Sandbox"))
                    .isEqualTo(PullRequestApprovalMocks.REPOSITORY_FULL_NAME);
        }

        @Test
        void listEntryWithSpaces_matchesTrimmed() {
            // Arrange
            properties.setRepositories(List.of(" korurlabs/sandbox "));

            // Act and Assert
            assertThat(validator.ensureRepositoryListed("korurlabs/sandbox")).isEqualTo("korurlabs/sandbox");
        }

        @Test
        void notListed_throwsValidationNamingTheRepository() {
            // Act
            Throwable thrown = catchThrowable(() -> validator.ensureRepositoryListed("korurlabs/village"));

            // Assert
            assertRefusal(thrown, ValidationException.class, ExceptionValidationError.VALIDATION);
            assertThat(errorValues(thrown)).containsEntry(PullRequestApprovalConstant.FIELD_REPOSITORY,
                    "korurlabs/village");
        }

        @Test
        void emptyList_throwsValidation() {
            // Arrange
            properties.setRepositories(List.of());

            // Act
            Throwable thrown = catchThrowable(
                    () -> validator.ensureRepositoryListed(PullRequestApprovalMocks.REPOSITORY_FULL_NAME));

            // Assert
            assertRefusal(thrown, ValidationException.class, ExceptionValidationError.VALIDATION);
        }
    }

    @Nested
    class EnsurePullRequestExists {

        @Test
        void githubHasIt_returnsIt() {
            // Arrange
            GithubPullRequestPayload pullRequest = PullRequestApprovalMocks.pullRequest(
                    PullRequestApprovalMocks.AUTHOR_LOGIN, PullRequestApprovalMocks.HEAD_SHA);
            when(githubClient.getPullRequest(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.NUMBER)).thenReturn(Optional.of(pullRequest));

            // Act and Assert
            assertThat(validator.ensurePullRequestExists(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.NUMBER)).isEqualTo(pullRequest);
        }

        @Test
        void githubHasNone_throwsNotFoundPullRequest() {
            // Arrange
            when(githubClient.getPullRequest(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.NUMBER)).thenReturn(Optional.empty());

            // Act
            Throwable thrown = catchThrowable(() -> validator.ensurePullRequestExists(
                    PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER));

            // Assert
            assertRefusal(thrown, NotFoundException.class, ExceptionDomainKazanError.NOT_GITHUB_PULL_REQUEST_FOUND);
        }
    }

    @Nested
    class EnsureHeadCurrent {

        @Test
        void requestedHeadIsTheHead_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureHeadCurrent(PullRequestApprovalMocks.review(),
                    PullRequestApprovalMocks.HEAD_SHA)).doesNotThrowAnyException();
        }

        @Test
        void headMovedSinceTheApproverLooked_throwsConflictNamingBothCommits() {
            // Act
            Throwable thrown = catchThrowable(() -> validator.ensureHeadCurrent(PullRequestApprovalMocks.review(),
                    PullRequestApprovalMocks.OTHER_HEAD_SHA));

            // Assert
            assertRefusal(thrown, ConflictException.class, ExceptionStateError.CONFLICT);
            assertThat(errorValues(thrown))
                    .containsEntry(PullRequestApprovalConstant.FIELD_HEAD_SHA, PullRequestApprovalMocks.OTHER_HEAD_SHA)
                    .containsEntry(PullRequestApprovalConstant.FIELD_CURRENT_HEAD_SHA,
                            PullRequestApprovalMocks.HEAD_SHA);
        }
    }

    @Nested
    class FindRefusal {

        private Optional<PullRequestApprovalRefusal> refusalFor(PullRequestApprovalReview review) {
            return validator.findRefusal(review, PullRequestApprovalMocks.APPROVER_LOGIN, approverId);
        }

        private PullRequestApprovalReview reviewOf(String authorLogin, GithubCommitListPayload commits,
                                                   List<String> pushers, PullRequestRunLink runLink) {
            return PullRequestApprovalMocks.review(
                    PullRequestApprovalMocks.pullRequest(authorLogin, PullRequestApprovalMocks.HEAD_SHA), commits,
                    pushers, runLink, null);
        }

        @Test
        void otherPeopleOnly_returnsEmpty() {
            // Act and Assert
            assertThat(refusalFor(PullRequestApprovalMocks.review())).isEmpty();
        }

        @Test
        void noLogin_returnsNoGithubLogin() {
            // Act and Assert
            assertThat(validator.findRefusal(PullRequestApprovalMocks.review(), null, approverId))
                    .contains(PullRequestApprovalRefusal.NO_GITHUB_LOGIN);
        }

        @Test
        void moreCommitsThanGithubLists_returnsCommitsIncomplete() {
            // Arrange
            GithubCommitListPayload commits = new GithubCommitListPayload(
                    List.of(new GithubCommitPayload(PullRequestApprovalMocks.COMMIT_SHA,
                            PullRequestApprovalMocks.COMMIT_LOGIN, "Change")), false);

            // Act and Assert
            assertThat(refusalFor(reviewOf(PullRequestApprovalMocks.AUTHOR_LOGIN, commits, List.of(), null)))
                    .contains(PullRequestApprovalRefusal.COMMITS_INCOMPLETE);
        }

        @Test
        void commitWithoutLogin_returnsCommitWithoutLogin() {
            // Arrange
            GithubCommitListPayload commits = PullRequestApprovalMocks.commits(PullRequestApprovalMocks.COMMIT_LOGIN,
                    null);

            // Act and Assert
            assertThat(refusalFor(reviewOf(PullRequestApprovalMocks.AUTHOR_LOGIN, commits, List.of(), null)))
                    .contains(PullRequestApprovalRefusal.COMMIT_WITHOUT_LOGIN);
        }

        @Test
        void approverOpenedIt_returnsPullRequestAuthorIgnoringCase() {
            // Act and Assert
            assertThat(refusalFor(reviewOf("reviewer-one", PullRequestApprovalMocks.commits(
                    PullRequestApprovalMocks.COMMIT_LOGIN), List.of(), null)))
                    .contains(PullRequestApprovalRefusal.PULL_REQUEST_AUTHOR);
        }

        @Test
        void approverPushedToAnUnlinkedPullRequest_returnsPusherIgnoringCase() {
            // Act and Assert
            assertThat(refusalFor(reviewOf(PullRequestApprovalMocks.AUTHOR_LOGIN,
                    PullRequestApprovalMocks.commits(PullRequestApprovalMocks.COMMIT_LOGIN),
                    List.of(PullRequestApprovalMocks.PUSHER_LOGIN, "REVIEWER-ONE"), null)))
                    .contains(PullRequestApprovalRefusal.PUSHER);
        }

        @Test
        void approverAuthoredACommit_returnsCommitAuthor() {
            // Act and Assert
            assertThat(refusalFor(reviewOf(PullRequestApprovalMocks.AUTHOR_LOGIN,
                    PullRequestApprovalMocks.commits(PullRequestApprovalMocks.COMMIT_LOGIN,
                            PullRequestApprovalMocks.APPROVER_LOGIN), List.of(), null)))
                    .contains(PullRequestApprovalRefusal.COMMIT_AUTHOR);
        }

        @Test
        void approverAuthoredACommitUnderALoginInAnotherCase_returnsCommitAuthor() {
            // Act and Assert
            assertThat(refusalFor(reviewOf(PullRequestApprovalMocks.AUTHOR_LOGIN,
                    PullRequestApprovalMocks.commits(PullRequestApprovalMocks.COMMIT_LOGIN,
                            "reviewer-one"), List.of(), null)))
                    .contains(PullRequestApprovalRefusal.COMMIT_AUTHOR);
        }

        private Optional<PullRequestApprovalRefusal> refusalForRunOwnedBy(UUID ownerAtRun, UUID currentOwner) {
            PullRequestRunLink runLink = new PullRequestRunLink(UUID.randomUUID(), "ACME-241", ownerAtRun,
                    currentOwner);
            return refusalFor(reviewOf(PullRequestApprovalMocks.AUTHOR_LOGIN,
                    PullRequestApprovalMocks.commits(PullRequestApprovalMocks.COMMIT_LOGIN), List.of(), runLink));
        }

        @Test
        void approverOwnsTheAgentOfTheLinkedRunNowAndAtTheRun_returnsAgentOwner() {
            // Act and Assert
            assertThat(refusalForRunOwnedBy(approverId, approverId)).contains(PullRequestApprovalRefusal.AGENT_OWNER);
        }

        @Test
        void approverOwnedTheAgentWhenTheRunWasCreatedAndGaveItAway_returnsAgentOwner() {
            // Act and Assert
            assertThat(refusalForRunOwnedBy(approverId, UUID.randomUUID()))
                    .contains(PullRequestApprovalRefusal.AGENT_OWNER);
        }

        @Test
        void approverWasGivenTheAgentAfterTheRunWasCreated_returnsAgentOwner() {
            // Act and Assert
            assertThat(refusalForRunOwnedBy(UUID.randomUUID(), approverId))
                    .contains(PullRequestApprovalRefusal.AGENT_OWNER);
        }

        @Test
        void thirdPersonOwnedAndOwnsTheAgentOfTheLinkedRun_returnsEmpty() {
            // Act and Assert
            assertThat(refusalForRunOwnedBy(UUID.randomUUID(), UUID.randomUUID())).isEmpty();
        }

        @Test
        void agentWithoutCurrentOwnerAndAnotherOwnerAtTheRun_returnsEmpty() {
            // Act and Assert
            assertThat(refusalForRunOwnedBy(UUID.randomUUID(), null)).isEmpty();
        }

        @Test
        void agentWithoutCurrentOwnerAndTheApproverAsOwnerAtTheRun_returnsAgentOwner() {
            // Act and Assert
            assertThat(refusalForRunOwnedBy(approverId, null)).contains(PullRequestApprovalRefusal.AGENT_OWNER);
        }

        @Test
        void headApprovedAlready_returnsAlreadyApproved() {
            // Arrange
            PullRequestApprovalReview review = PullRequestApprovalMocks.review(
                    PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN,
                            PullRequestApprovalMocks.HEAD_SHA),
                    PullRequestApprovalMocks.commits(PullRequestApprovalMocks.COMMIT_LOGIN), List.of(), null,
                    PullRequestApprovalMocks.approval(organizationId, PullRequestApprovalMocks.user("Alan", "Turing")));

            // Act and Assert
            assertThat(refusalFor(review)).contains(PullRequestApprovalRefusal.ALREADY_APPROVED);
        }

        @Test
        void headApprovedWithoutACheckOnGithub_isPendingAndNoRefusal() {
            // Arrange
            PullRequestApprovalReview review = PullRequestApprovalMocks.reviewWithApproval(
                    PullRequestApprovalMocks.pendingApproval(organizationId,
                            PullRequestApprovalMocks.user("Alan", "Turing")));

            // Act and Assert
            assertThat(refusalFor(review)).isEmpty();
        }

        @Test
        void headApprovedWithoutACheckAndTheApproverWroteACommit_returnsCommitAuthor() {
            // Arrange
            PullRequestApprovalReview review = PullRequestApprovalMocks.review(
                    PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN,
                            PullRequestApprovalMocks.HEAD_SHA),
                    PullRequestApprovalMocks.commits(PullRequestApprovalMocks.APPROVER_LOGIN), List.of(), null,
                    PullRequestApprovalMocks.pendingApproval(organizationId,
                            PullRequestApprovalMocks.user("Alan", "Turing")));

            // Act and Assert
            assertThat(refusalFor(review)).contains(PullRequestApprovalRefusal.COMMIT_AUTHOR);
        }

        @Test
        void authorAndPusherAndCommitAuthor_returnsTheFirstInOrder() {
            // Act and Assert
            assertThat(refusalFor(reviewOf(PullRequestApprovalMocks.APPROVER_LOGIN,
                    PullRequestApprovalMocks.commits(PullRequestApprovalMocks.APPROVER_LOGIN),
                    List.of(PullRequestApprovalMocks.APPROVER_LOGIN), null)))
                    .contains(PullRequestApprovalRefusal.PULL_REQUEST_AUTHOR);
        }
    }

    @Nested
    class EnsureApprovable {

        @Test
        void mayApprove_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureApprovable(PullRequestApprovalMocks.review(),
                    PullRequestApprovalMocks.APPROVER_LOGIN, approverId)).doesNotThrowAnyException();
        }

        @Test
        void commitWithoutLogin_throwsValidationNamingTheCommit() {
            // Arrange
            GithubCommitListPayload commits = new GithubCommitListPayload(List.of(
                    new GithubCommitPayload("1111111111111111111111111111111111111111",
                            PullRequestApprovalMocks.COMMIT_LOGIN, "First"),
                    new GithubCommitPayload("2222222222222222222222222222222222222222", null, "Second")), true);
            PullRequestApprovalReview review = PullRequestApprovalMocks.review(
                    PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN,
                            PullRequestApprovalMocks.HEAD_SHA), commits, List.of(), null, null);

            // Act
            Throwable thrown = catchThrowable(() -> validator.ensureApprovable(review,
                    PullRequestApprovalMocks.APPROVER_LOGIN, approverId));

            // Assert
            assertRefusal(thrown, ValidationException.class, ExceptionValidationError.VALIDATION);
            assertThat(errorValues(thrown)).containsEntry(PullRequestApprovalConstant.FIELD_COMMIT_SHA,
                    "2222222222222222222222222222222222222222");
        }

        @Test
        void commitsIncomplete_throwsValidationNamingTheLimit() {
            // Arrange
            PullRequestApprovalReview review = PullRequestApprovalMocks.review(
                    PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN,
                            PullRequestApprovalMocks.HEAD_SHA), new GithubCommitListPayload(List.of(), false),
                    List.of(), null, null);

            // Act
            Throwable thrown = catchThrowable(() -> validator.ensureApprovable(review,
                    PullRequestApprovalMocks.APPROVER_LOGIN, approverId));

            // Assert
            assertRefusal(thrown, ValidationException.class, ExceptionValidationError.VALIDATION);
            assertThat(errorValues(thrown)).containsEntry(PullRequestApprovalConstant.FIELD_COMMIT_LIMIT,
                    GithubConstant.PULL_REQUEST_COMMITS_MAX);
        }

        @ParameterizedTest
        @EnumSource(value = PullRequestApprovalRefusal.class,
                names = {"PULL_REQUEST_AUTHOR", "PUSHER", "COMMIT_AUTHOR", "AGENT_OWNER"})
        void fourEyesRefusal_throwsForbiddenNamingTheReason(PullRequestApprovalRefusal reason) {
            // Arrange
            String author = reason == PullRequestApprovalRefusal.PULL_REQUEST_AUTHOR
                    ? PullRequestApprovalMocks.APPROVER_LOGIN : PullRequestApprovalMocks.AUTHOR_LOGIN;
            List<String> pushers = reason == PullRequestApprovalRefusal.PUSHER
                    ? List.of(PullRequestApprovalMocks.APPROVER_LOGIN) : List.of();
            GithubCommitListPayload commits = reason == PullRequestApprovalRefusal.COMMIT_AUTHOR
                    ? PullRequestApprovalMocks.commits(PullRequestApprovalMocks.APPROVER_LOGIN)
                    : PullRequestApprovalMocks.commits(PullRequestApprovalMocks.COMMIT_LOGIN);
            PullRequestRunLink runLink = reason == PullRequestApprovalRefusal.AGENT_OWNER
                    ? new PullRequestRunLink(UUID.randomUUID(), "ACME-241", approverId, approverId) : null;
            PullRequestApprovalReview review = PullRequestApprovalMocks.review(
                    PullRequestApprovalMocks.pullRequest(author, PullRequestApprovalMocks.HEAD_SHA), commits, pushers,
                    runLink, null);

            // Act
            Throwable thrown = catchThrowable(() -> validator.ensureApprovable(review,
                    PullRequestApprovalMocks.APPROVER_LOGIN, approverId));

            // Assert
            assertRefusal(thrown, ForbiddenException.class, ExceptionDomainKazanError.SEC_PULL_REQUEST_APPROVAL_REFUSED);
            assertThat(errorValues(thrown)).containsEntry(PullRequestApprovalConstant.FIELD_REASON, reason.name());
        }

        @Test
        void headApprovedAlready_throwsConflictDuplicate() {
            // Arrange
            PullRequestApprovalReview review = PullRequestApprovalMocks.review(
                    PullRequestApprovalMocks.pullRequest(PullRequestApprovalMocks.AUTHOR_LOGIN,
                            PullRequestApprovalMocks.HEAD_SHA),
                    PullRequestApprovalMocks.commits(PullRequestApprovalMocks.COMMIT_LOGIN), List.of(), null,
                    PullRequestApprovalMocks.approval(organizationId, PullRequestApprovalMocks.user("Alan", "Turing")));

            // Act
            Throwable thrown = catchThrowable(() -> validator.ensureApprovable(review,
                    PullRequestApprovalMocks.APPROVER_LOGIN, approverId));

            // Assert
            assertRefusal(thrown, ConflictException.class, ExceptionStateError.DUPLICATE_ENTITY);
            assertThat(errorValues(thrown)).containsEntry(PullRequestApprovalConstant.FIELD_HEAD_SHA,
                    PullRequestApprovalMocks.HEAD_SHA);
        }

        @Test
        void headApprovedWithoutACheckOnGithub_passes() {
            // Arrange
            PullRequestApprovalReview review = PullRequestApprovalMocks.reviewWithApproval(
                    PullRequestApprovalMocks.pendingApproval(organizationId,
                            PullRequestApprovalMocks.user("Alan", "Turing")));

            // Act and Assert
            assertThatCode(() -> validator.ensureApprovable(review, PullRequestApprovalMocks.APPROVER_LOGIN,
                    approverId)).doesNotThrowAnyException();
        }
    }

    @Nested
    class EnsureApprovalsAppConfigured {

        @Test
        void configured_passes() {
            // Arrange
            when(githubApprovalsClient.isConfigured()).thenReturn(true);

            // Act and Assert
            assertThatCode(() -> validator.ensureApprovalsAppConfigured(PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.NUMBER)).doesNotThrowAnyException();
        }

        @Test
        void notConfigured_throwsInternalGithubNotConfigured() {
            // Arrange
            when(githubApprovalsClient.isConfigured()).thenReturn(false);

            // Act
            Throwable thrown = catchThrowable(() -> validator.ensureApprovalsAppConfigured(
                    PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER));

            // Assert
            assertRefusal(thrown, InternalServerErrorException.class,
                    ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED);
        }
    }

    @Nested
    class EnsureNoParallelApproval {

        private DataIntegrityViolationException violationOf(String constraintName) {
            return new DataIntegrityViolationException("insert failed",
                    new ConstraintViolationException("duplicate key", new SQLException("duplicate key"),
                            constraintName));
        }

        private DataIntegrityViolationException approvalViolation() {
            return violationOf(PullRequestApprovalConstant.APPROVAL_UNIQUE_CONSTRAINT);
        }

        private Throwable ensureNoParallelApproval(DataIntegrityViolationException violation) {
            return catchThrowable(() -> validator.ensureNoParallelApproval(violation, organizationId,
                    PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER,
                    PullRequestApprovalMocks.HEAD_SHA));
        }

        /** Stubs the read of the parallel approval in the request's organization only. */
        private void parallelApprovalIs(Optional<PullRequestApprovalCheckProjection> check) {
            when(pullRequestApprovalRepository.findCheck(organizationId, PullRequestApprovalMocks.REPOSITORY_FULL_NAME,
                    PullRequestApprovalMocks.NUMBER, PullRequestApprovalMocks.HEAD_SHA)).thenReturn(check);
        }

        private static PullRequestApprovalCheckProjection check(Long checkRunId) {
            UUID approvalId = UUID.randomUUID();
            return new PullRequestApprovalCheckProjection() {
                @Override
                public UUID getId() {
                    return approvalId;
                }

                @Override
                public Long getCheckRunId() {
                    return checkRunId;
                }
            };
        }

        @Test
        void parallelApprovalHoldsACheck_throwsConflictDuplicateNamingTheHead() {
            // Arrange
            parallelApprovalIs(Optional.of(check(4012345678L)));

            // Act
            Throwable thrown = ensureNoParallelApproval(approvalViolation());

            // Assert
            assertRefusal(thrown, ConflictException.class, ExceptionStateError.DUPLICATE_ENTITY);
            assertThat(errorValues(thrown))
                    .containsOnly(Map.entry(PullRequestApprovalConstant.FIELD_HEAD_SHA,
                            PullRequestApprovalMocks.HEAD_SHA));
        }

        @Test
        void parallelApprovalPending_throwsConflictToRetryNamingOnlyTheHead() {
            // Arrange
            parallelApprovalIs(Optional.of(check(null)));

            // Act
            Throwable thrown = ensureNoParallelApproval(approvalViolation());

            // Assert
            assertRefusal(thrown, ConflictException.class, ExceptionStateError.CONFLICT);
            assertThat(errorValues(thrown))
                    .containsOnly(Map.entry(PullRequestApprovalConstant.FIELD_HEAD_SHA,
                            PullRequestApprovalMocks.HEAD_SHA))
                    .doesNotContainKey(PullRequestApprovalConstant.FIELD_CURRENT_HEAD_SHA);
        }

        @Test
        void parallelApprovalRemovedBeforeItIsRead_throwsConflictToRetryNamingOnlyTheHead() {
            // Arrange
            parallelApprovalIs(Optional.empty());

            // Act
            Throwable thrown = ensureNoParallelApproval(approvalViolation());

            // Assert
            assertRefusal(thrown, ConflictException.class, ExceptionStateError.CONFLICT);
            assertThat(errorValues(thrown))
                    .containsOnly(Map.entry(PullRequestApprovalConstant.FIELD_HEAD_SHA,
                            PullRequestApprovalMocks.HEAD_SHA))
                    .doesNotContainKey(PullRequestApprovalConstant.FIELD_CURRENT_HEAD_SHA);
        }

        @Test
        void otherConstraint_returnsSoTheCallerPassesTheFailureOnAndReadsNothing() {
            // Act and Assert
            assertThatCode(() -> validator.ensureNoParallelApproval(violationOf("some_other_fk"), organizationId,
                    PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER,
                    PullRequestApprovalMocks.HEAD_SHA)).doesNotThrowAnyException();
            verifyNoInteractions(pullRequestApprovalRepository);
        }

        @Test
        void noConstraintViolationInTheCauses_returnsAndReadsNothing() {
            // Act and Assert
            assertThatCode(() -> validator.ensureNoParallelApproval(new DataIntegrityViolationException("x"),
                    organizationId, PullRequestApprovalMocks.REPOSITORY_FULL_NAME, PullRequestApprovalMocks.NUMBER,
                    PullRequestApprovalMocks.HEAD_SHA)).doesNotThrowAnyException();
            verifyNoInteractions(pullRequestApprovalRepository);
        }
    }
}
