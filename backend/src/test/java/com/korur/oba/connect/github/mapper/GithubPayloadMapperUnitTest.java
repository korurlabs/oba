package com.korur.oba.connect.github.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.github.dto.GithubContributorPayload;
import com.korur.oba.connect.github.dto.GithubLabelPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPagePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestSummaryPayload;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;
import com.korur.oba.connect.github.dto.api.GithubApiBranchRef;
import com.korur.oba.connect.github.dto.api.GithubApiIssue;
import com.korur.oba.connect.github.dto.api.GithubApiIssuePullRequest;
import com.korur.oba.connect.github.dto.api.GithubApiLabel;
import com.korur.oba.connect.github.dto.api.GithubApiPullRequest;
import com.korur.oba.connect.github.dto.api.GithubApiRepository;
import com.korur.oba.connect.github.dto.api.GithubApiUser;
import com.korur.oba.connect.github.enums.GithubPullRequestState;

class GithubPayloadMapperUnitTest {

    private static final String FULL_NAME = "senseylabs/fabrikam";
    private static final Instant UPDATED_AT = Instant.parse("2026-10-27T08:00:00Z");
    private static final Instant MERGED_AT = Instant.parse("2026-10-27T09:30:00Z");
    private static final String NODE_ID = "PR_kwDOAbc379";

    private final GithubPayloadMapper mapper = new GithubPayloadMapperImpl();

    private GithubApiPullRequest apiPullRequest(String state, Boolean draft, Instant mergedAt) {
        GithubApiRepository repository = new GithubApiRepository(1L, FULL_NAME, false, false, null, null, "main");
        return new GithubApiPullRequest(379, "Mobile menu", state, draft, mergedAt, UPDATED_AT,
                new GithubApiUser("ada-dev", "User"), "MEMBER",
                new GithubApiBranchRef("feature/ACME-241-mobile-menu", "head-sha", repository),
                new GithubApiBranchRef("main", "base-sha", repository), false, NODE_ID, 412, 188,
                List.of(new GithubApiLabel("size/override")));
    }

    private GithubApiIssue apiIssue(String state, Boolean draft, GithubApiIssuePullRequest pullRequest) {
        return new GithubApiIssue(379, "Mobile menu", state, draft, UPDATED_AT, new GithubApiUser("ada-dev", "User"),
                pullRequest);
    }

    @Nested
    class ToRepositoryPayload {

        @Test
        void repository_mapsIdNameAndPrivacy() {
            // Arrange
            GithubApiRepository repository = new GithubApiRepository(812345678L, FULL_NAME, true, false, null, null, "main");

            // Act
            GithubRepositoryPayload result = mapper.toRepositoryPayload(repository);

            // Assert
            assertThat(result).isEqualTo(new GithubRepositoryPayload(812345678L, FULL_NAME, true));
        }

        @Test
        void repositories_mapEveryEntryInOrder() {
            // Arrange
            List<GithubApiRepository> repositories = List.of(
                    new GithubApiRepository(2L, "example-org/b", false, false, null, null, "main"),
                    new GithubApiRepository(1L, "example-org/a", true, false, null, null, "develop"));

            // Act
            List<GithubRepositoryPayload> result = mapper.toRepositoryPayloads(repositories);

            // Assert
            assertThat(result).extracting(GithubRepositoryPayload::githubRepositoryId).containsExactly(2L, 1L);
        }
    }

    @Nested
    class ToSummaryPayload {

        @Test
        void listedPullRequest_buildsTheLinkFromTheRepositoryNameAndTheNumber() {
            // Arrange
            GithubApiPullRequest pullRequest = apiPullRequest("open", false, null);

            // Act
            GithubPullRequestSummaryPayload result = mapper.toSummaryPayload(pullRequest, FULL_NAME);

            // Assert
            assertThat(result.number()).isEqualTo(379);
            assertThat(result.title()).isEqualTo("Mobile menu");
            assertThat(result.state()).isEqualTo(GithubPullRequestState.OPEN);
            assertThat(result.authorLogin()).isEqualTo("ada-dev");
            assertThat(result.updatedAt()).isEqualTo(UPDATED_AT);
            assertThat(result.url()).isEqualTo("https://github.com/senseylabs/fabrikam/pull/379");
        }

        @Test
        void searchHit_mapsTheIssueFieldsAndTheMergeTimeOfItsPullRequestPart() {
            // Arrange
            GithubApiIssue issue = apiIssue("closed", false, new GithubApiIssuePullRequest(MERGED_AT));

            // Act
            GithubPullRequestSummaryPayload result = mapper.toSummaryPayload(issue, FULL_NAME);

            // Assert
            assertThat(result.state()).isEqualTo(GithubPullRequestState.MERGED);
            assertThat(result.authorLogin()).isEqualTo("ada-dev");
            assertThat(result.url()).isEqualTo("https://github.com/senseylabs/fabrikam/pull/379");
        }

        /**
         * A full pull request, as a search by number finds it, becomes a picker row with the same number, title, state,
         * author, update time and link, and nothing of its branches, head commit or head repository.
         */
        @Test
        void fullPullRequest_becomesAPickerRowWithTheSameFacts() {
            // Arrange
            GithubPullRequestPayload pullRequest = new GithubPullRequestPayload(379, "Mobile menu",
                    GithubPullRequestState.CLOSED, "ada-dev", "MEMBER", UPDATED_AT,
                    "https://github.com/senseylabs/fabrikam/pull/379", "feature/x", "main",
                    "0123456789abcdef0123456789abcdef01234567", FULL_NAME, null, "main", null, null, null, List.of());

            // Act
            GithubPullRequestSummaryPayload result = mapper.toSummaryPayload(pullRequest);

            // Assert
            assertThat(result).isEqualTo(new GithubPullRequestSummaryPayload(379, "Mobile menu",
                    GithubPullRequestState.CLOSED, "ada-dev", UPDATED_AT,
                    "https://github.com/senseylabs/fabrikam/pull/379"));
        }
    }

    @Nested
    class ToPullRequestPayload {

        /**
         * The detail of a draft pull request maps to DRAFT with its branches, head commit, head repository,
         * the link built from the repository name, GitHub's mergeable answer, which the sweep reads to
         * find merge conflicts, its added and deleted lines, which decide whether an agent's pull request
         * may merge without a person, and its labels, which tell whether a person overrode the size check.
         */
        @Test
        void detailPullRequest_carriesTheBranchesAndTheBuiltLink() {
            // Arrange
            GithubApiPullRequest pullRequest = apiPullRequest("open", true, null);

            // Act
            GithubPullRequestPayload result = mapper.toPullRequestPayload(pullRequest, FULL_NAME);

            // Assert
            assertThat(result.state()).isEqualTo(GithubPullRequestState.DRAFT);
            assertThat(result.headRef()).isEqualTo("feature/ACME-241-mobile-menu");
            assertThat(result.baseRef()).isEqualTo("main");
            assertThat(result.headSha()).isEqualTo("head-sha");
            assertThat(result.headRepository()).isEqualTo(FULL_NAME);
            assertThat(result.url()).isEqualTo("https://github.com/senseylabs/fabrikam/pull/379");
            assertThat(result.mergeable()).isFalse();
            assertThat(result.nodeId()).isEqualTo(NODE_ID);
            assertThat(result.additions()).isEqualTo(412);
            assertThat(result.deletions()).isEqualTo(188);
            assertThat(result.labels()).extracting(GithubLabelPayload::name).containsExactly("size/override");
        }

        @Test
        @DisplayName("The detail of a pull request carries the default branch of its base repository, the only branch "
                + "a merge into closes the agent's ticket")
        void detailPullRequest_carriesTheDefaultBranchOfItsBaseRepository() {
            // Arrange: a pull request whose base repository's default branch is main.
            GithubApiPullRequest pullRequest = apiPullRequest("closed", false, MERGED_AT);

            // Act: map its detail.
            GithubPullRequestPayload pullRequestDetail = mapper.toPullRequestPayload(pullRequest, FULL_NAME);

            // Assert: the detail names main as the default branch.
            assertThat(pullRequestDetail.defaultBranch()).isEqualTo("main");
        }

        @Test
        @DisplayName("A base branch without its repository, which GitHub's schema does not allow but a payload could "
                + "still carry, maps to no default branch rather than failing")
        void baseWithoutRepository_hasNoDefaultBranch() {
            // Arrange: a merged pull request whose base branch names no repository.
            GithubApiPullRequest full = apiPullRequest("closed", false, MERGED_AT);
            GithubApiPullRequest pullRequest = new GithubApiPullRequest(full.number(), full.title(), full.state(),
                    full.draft(), full.mergedAt(), full.updatedAt(), full.user(), full.authorAssociation(), full.head(),
                    new GithubApiBranchRef("main", "base-sha", null), full.mergeable(), full.nodeId(),
                    full.additions(), full.deletions(), full.labels());

            // Act: map its detail.
            GithubPullRequestPayload pullRequestDetail = mapper.toPullRequestPayload(pullRequest, FULL_NAME);

            // Assert: the detail names no default branch.
            assertThat(pullRequestDetail.defaultBranch()).isNull();
        }
    }

    @Nested
    class ToPagePayload {

        @Test
        void rows_keepOrderPageHasMoreAndResultsLimited() {
            // Arrange
            GithubPullRequestSummaryPayload row = new GithubPullRequestSummaryPayload(1, "t",
                    GithubPullRequestState.OPEN, "ada-dev", UPDATED_AT, "u");

            // Act
            GithubPullRequestPagePayload result = mapper.toPagePayload(List.of(row), 3, true, true);

            // Assert
            assertThat(result).isEqualTo(new GithubPullRequestPagePayload(List.of(row), 3, true, true));
            assertThat(result.resultsLimited()).isTrue();
        }

        @Test
        void notLimited_keepsResultsLimitedFalse() {
            // Act
            GithubPullRequestPagePayload result = mapper.toPagePayload(List.of(), 1, false, false);

            // Assert
            assertThat(result).isEqualTo(new GithubPullRequestPagePayload(List.of(), 1, false, false));
        }
    }

    @Nested
    class ToContributorPayload {

        @Test
        void user_carriesOnlyTheLogin() {
            // Arrange
            GithubApiUser user = new GithubApiUser("github-actions[bot]", "Bot");

            // Act
            GithubContributorPayload result = mapper.toContributorPayload(user);

            // Assert
            assertThat(result).isEqualTo(new GithubContributorPayload("github-actions[bot]"));
        }
    }

    @Nested
    class ToState {

        @ParameterizedTest
        @CsvSource({
                "open,false,false,OPEN",
                "open,true,false,DRAFT",
                "closed,false,false,CLOSED",
                "closed,true,false,CLOSED",
                "open,false,true,MERGED",
                "closed,false,true,MERGED",
                "open,true,true,MERGED"
        })
        void stateDraftAndMergeTime_deriveThePickerState(String state, boolean draft, boolean merged,
                                                         GithubPullRequestState expected) {
            // Act
            GithubPullRequestState result = mapper.toState(state, draft, merged ? MERGED_AT : null);

            // Assert
            assertThat(result).isEqualTo(expected);
        }

        @Test
        void issueWithoutPullRequestPart_isNotMerged() {
            // Arrange
            GithubApiIssue issue = apiIssue("closed", false, null);

            // Act
            GithubPullRequestState result = mapper.toState(issue);

            // Assert
            assertThat(result).isEqualTo(GithubPullRequestState.CLOSED);
        }

        @Test
        void issueWithMergeTime_isMerged() {
            // Arrange
            GithubApiIssue issue = apiIssue("closed", false, new GithubApiIssuePullRequest(MERGED_AT));

            // Act
            GithubPullRequestState result = mapper.toState(issue);

            // Assert
            assertThat(result).isEqualTo(GithubPullRequestState.MERGED);
        }

        @Test
        void openDraftPullRequest_isADraft() {
            // Act
            GithubPullRequestState result = mapper.toState(apiPullRequest("open", true, null));

            // Assert
            assertThat(result).isEqualTo(GithubPullRequestState.DRAFT);
        }

        @Test
        void openPullRequestWithoutDraftFlag_isOpen() {
            // Act
            GithubPullRequestState result = mapper.toState(apiPullRequest("open", null, null));

            // Assert
            assertThat(result).isEqualTo(GithubPullRequestState.OPEN);
        }

        @Test
        void openIssueWithoutDraftFlag_isOpen() {
            // Arrange
            GithubApiIssue issue = apiIssue("open", null, null);

            // Act
            GithubPullRequestState result = mapper.toState(issue);

            // Assert
            assertThat(result).isEqualTo(GithubPullRequestState.OPEN);
        }
    }

    @Nested
    class ToPullRequestUrl {

        @Test
        void numberAndRepository_buildAGithubComLink() {
            // Act
            String result = mapper.toPullRequestUrl(12, "senseylabs/village");

            // Assert
            assertThat(result).isEqualTo("https://github.com/senseylabs/village/pull/12");
        }
    }
}
