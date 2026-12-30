package com.korur.oba.apps.skills.agentwork.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewFolderState;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.dto.GithubComparisonPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.service.AgentTicketReader;

/**
 * Purpose:
 * Pins which pull requests and plans count as inside the folder the review list limits the reviewer agent to.
 *
 * Bigger picture:
 * A wrong "inside" would let the agent decide about files nobody gave it, so no unknown answer may be inside.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("What lies inside the reviewer agent's folder of a repository")
class AgentReviewFolderValidatorUnitTest {

    private static final String REPOSITORY = "korurlabs/example";
    private static final String FOLDER = "apps/web";
    private static final int NUMBER = 42;
    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String MAIN = "main";

    @Mock
    private GithubApprovalsClient githubApprovalsClient;
    @Mock
    private AgentPlanVersionRepository agentPlanVersionRepository;
    @Mock
    private AgentTicketReader agentTicketReader;
    @Mock
    private LoggingService loggingService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID planVersionId = UUID.randomUUID();
    private AgentReviewFolderValidator validator;

    @BeforeEach
    void setUp() {
        AgentReviewProperties properties = new AgentReviewProperties();
        properties.setRepositories(List.of("korurlabs/oba", REPOSITORY + ":" + FOLDER));
        validator = new AgentReviewFolderValidator(properties, githubApprovalsClient, agentPlanVersionRepository,
                agentTicketReader, loggingService);
    }

    /** A file the pull request changes in place. */
    private static GithubPullRequestFilePayload aFile(String filename) {
        return aFile(filename, null, "modified");
    }

    /** A file as GitHub reports it, with the path it had before and its status. */
    private static GithubPullRequestFilePayload aFile(String filename, String previousFilename, String status) {
        return new GithubPullRequestFilePayload(filename, previousFilename, status);
    }

    /** A named case: the files of a pull request that GitHub lists completely. */
    private static Named<GithubComparisonPayload> changes(String description, GithubPullRequestFilePayload... files) {
        return Named.of(description, new GithubComparisonPayload("ahead", Arrays.asList(files), true));
    }

    /** A plan version of the ticket with this file scope. */
    private AgentPlanVersion aPlan(UUID planOrganizationId, String repository, String... fileScope) {
        return AgentPlanVersion.builder().organizationId(planOrganizationId).ticketId(ticketId)
                .planVersionId(planVersionId).repositoryFullName(repository).fileScope(fileScope).build();
    }

    /** The plan is stored and its ticket is live and leads to a pull request, whether or not the check reads both. */
    private void aStoredPlanOfALiveTicket(AgentPlanVersion plan) {
        lenient().when(agentPlanVersionRepository.findByPlanVersionId(planVersionId)).thenReturn(Optional.of(plan));
        lenient().when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(aTicket(false)));
    }

    /** The live ticket of the plan. */
    private AgentTicketView aTicket(boolean withoutPullRequest) {
        return new AgentTicketView(ticketId, "ACME-7", "Add export", null, AgentTicketStage.TODO, false,
                UUID.randomUUID(), organizationId, withoutPullRequest);
    }

    @Nested
    @DisplayName("Asking whether the agent is limited to a folder")
    class IsLimitedToFolder {

        @ParameterizedTest
        @CsvSource({"korurlabs/example, true", "KorurLabs/Example, true", "korurlabs/oba, false",
                "korurlabs/other, false", ", false"})
        @DisplayName("Only a listed repository with a folder limits the agent")
        void onlyAFolderEntry_isLimited(String repository, boolean expectedLimited) {
            // Act and Assert: the review list alone gives the answer.
            assertThat(validator.isLimitedToFolder(repository)).isEqualTo(expectedLimited);
        }
    }

    @Nested
    @DisplayName("Judging a pull request")
    class JudgePullRequest {

        static List<Named<GithubComparisonPayload>> insideChanges() {
            return List.of(
                    changes("files in and deep below the folder", aFile("apps/web/a.ts", null, "added"),
                            aFile("apps/web/src/b.ts"), aFile("apps/web/c.ts", null, "removed")),
                    changes("a rename within", aFile("apps/web/new.ts", "apps/web/old.ts", "renamed")),
                    changes("a copy within", aFile("apps/web/copy.ts", "apps/web/a.ts", "copied")));
        }

        static List<Named<GithubComparisonPayload>> outsideChanges() {
            return List.of(
                    changes("the last file is outside", aFile("apps/web/a.ts"), aFile("apps/api/b.ts")),
                    changes("the first file is outside", aFile("README.md"), aFile("apps/web/a.ts")),
                    changes("a rename out", aFile("apps/api/a.ts", "apps/web/a.ts", "renamed")),
                    changes("a rename in", aFile("apps/web/a.ts", "apps/api/a.ts", "renamed")),
                    changes("a copy from outside", aFile("apps/web/a.ts", "apps/api/a.ts", "copied")),
                    changes("a folder that starts the same", aFile("apps/website/a.ts")),
                    changes("a folder in another case", aFile("apps/Web/a.ts")),
                    changes("a path with ..", aFile("apps/web/../api/a.ts")),
                    changes("the folder itself as a file", aFile(FOLDER)));
        }

        static List<Named<GithubComparisonPayload>> unknownChanges() {
            GithubPullRequestFilePayload inside = aFile("apps/web/a.ts");
            return List.of(
                    Named.of("a list that is cut off", new GithubComparisonPayload("ahead", List.of(inside), false)),
                    Named.of("no list", new GithubComparisonPayload("ahead", null, true)),
                    Named.of("a head behind", new GithubComparisonPayload("behind", List.of(inside), true)),
                    Named.of("an identical head", new GithubComparisonPayload("identical", List.of(inside), true)),
                    Named.of("an unknown status", new GithubComparisonPayload(null, List.of(inside), true)),
                    changes("an empty list"),
                    changes("a missing file", inside, null),
                    changes("a file without a path", inside, aFile(null)),
                    changes("a rename without its old path", inside, aFile("apps/web/b.ts", null, "renamed")),
                    changes("no status and no old path", inside, aFile("apps/web/b.ts", null, null)));
        }

        static List<Named<GithubComparisonPayload>> divergedOutsideChanges() {
            GithubPullRequestFilePayload inside = aFile("apps/web/a.ts");
            GithubPullRequestFilePayload renamedIn = aFile("apps/web/b.ts", "apps/api/b.ts", "renamed");
            return List.of(
                    Named.of("a path outside", new GithubComparisonPayload("diverged",
                            List.of(inside, aFile("apps/api/b.ts")), true)),
                    Named.of("a rename in", new GithubComparisonPayload("diverged", List.of(renamedIn), true)),
                    Named.of("a list cut off", new GithubComparisonPayload("diverged", List.of(inside), false)),
                    Named.of("an empty list", new GithubComparisonPayload("diverged", List.of(), true)));
        }

        @ParameterizedTest
        @MethodSource("insideChanges")
        @DisplayName("A pull request is inside when every path of the judged head, old and new, is below the folder")
        void everyPathBelowTheFolder_isInside(GithubComparisonPayload changes) {
            // Arrange: GitHub compares exactly this head with the default branch, by a ref no tag can stand for.
            when(githubApprovalsClient.compareCommits(REPOSITORY, "refs/heads/main", HEAD_SHA))
                    .thenReturn(Optional.of(changes));

            // Act: the pull request is judged.
            AgentReviewFolderState state = validator.judgePullRequest(REPOSITORY, NUMBER, MAIN, MAIN, HEAD_SHA);

            // Assert: the agent may decide it, by the comparison of this head.
            assertThat(state).isEqualTo(AgentReviewFolderState.INSIDE);
            verify(githubApprovalsClient).compareCommits(REPOSITORY, "refs/heads/main", HEAD_SHA);
        }

        @ParameterizedTest
        @MethodSource({"outsideChanges", "unknownChanges"})
        @DisplayName("One path outside, or a list that may not show every change, makes the pull request outside")
        void pathOutsideOrCutOffList_isOutside(GithubComparisonPayload changes) {
            // Arrange: GitHub gives this answer for the head.
            when(githubApprovalsClient.compareCommits(REPOSITORY, "refs/heads/main", HEAD_SHA))
                    .thenReturn(Optional.of(changes));

            // Act: the pull request is judged.
            AgentReviewFolderState state = validator.judgePullRequest(REPOSITORY, NUMBER, MAIN, MAIN, HEAD_SHA);

            // Assert: a person decides it.
            assertThat(state).isEqualTo(AgentReviewFolderState.OUTSIDE);
        }

        @Test
        @DisplayName("A head that lacks commits of the default branch is behind when its files are below the folder")
        void divergedHeadInsideTheFolder_isBehind() {
            // Arrange: the default branch moved on after the head was made.
            when(githubApprovalsClient.compareCommits(REPOSITORY, "refs/heads/main", HEAD_SHA)).thenReturn(Optional.of(
                    new GithubComparisonPayload("diverged", List.of(aFile("apps/web/a.ts")), true)));

            // Act: the pull request is judged.
            AgentReviewFolderState state = validator.judgePullRequest(REPOSITORY, NUMBER, MAIN, MAIN, HEAD_SHA);

            // Assert: updating the branch can make it fit.
            assertThat(state).isEqualTo(AgentReviewFolderState.BEHIND);
        }

        @ParameterizedTest
        @MethodSource("divergedOutsideChanges")
        @DisplayName("A head that lacks commits is outside when updating the branch cannot make it fit")
        void divergedHeadWithAPathOutsideOrACutOffList_isOutside(GithubComparisonPayload changes) {
            // Arrange: GitHub gives this answer for the head.
            when(githubApprovalsClient.compareCommits(REPOSITORY, "refs/heads/main", HEAD_SHA))
                    .thenReturn(Optional.of(changes));

            // Act: the pull request is judged.
            AgentReviewFolderState state = validator.judgePullRequest(REPOSITORY, NUMBER, MAIN, MAIN, HEAD_SHA);

            // Assert: a person decides it.
            assertThat(state).isEqualTo(AgentReviewFolderState.OUTSIDE);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        @DisplayName("A comparison that fails or answers nothing leaves the head unread")
        void failedOrEmptyRead_isUnread(boolean readFails) {
            // Arrange: GitHub cannot be reached, or does not know the head.
            if (readFails) {
                when(githubApprovalsClient.compareCommits(REPOSITORY, "refs/heads/main", HEAD_SHA))
                        .thenThrow(new IllegalStateException("GitHub is down"));
            } else {
                when(githubApprovalsClient.compareCommits(REPOSITORY, "refs/heads/main", HEAD_SHA))
                        .thenReturn(Optional.empty());
            }

            // Act: the pull request is judged.
            AgentReviewFolderState state = validator.judgePullRequest(REPOSITORY, NUMBER, MAIN, MAIN, HEAD_SHA);

            // Assert: nothing is known about the head.
            assertThat(state).isEqualTo(AgentReviewFolderState.UNREAD);
        }

        @ParameterizedTest
        @CsvSource({"develop, main, " + HEAD_SHA, ", main, " + HEAD_SHA, "main, , " + HEAD_SHA, ", , " + HEAD_SHA,
                "main, main, "})
        @DisplayName("Another base branch, an unknown default branch or an unknown head is outside without a read")
        void otherBaseOrUnknownCommit_isOutsideWithoutARead(String baseRef, String defaultBranch, String headSha) {
            // Act: the pull request is judged.
            AgentReviewFolderState state = validator.judgePullRequest(REPOSITORY, NUMBER, baseRef, defaultBranch,
                    headSha);

            // Assert: a person decides it, and GitHub was not asked.
            assertThat(state).isEqualTo(AgentReviewFolderState.OUTSIDE);
            verifyNoInteractions(githubApprovalsClient);
        }

        @ParameterizedTest
        @CsvSource({"korurlabs/oba, INSIDE", "KorurLabs/Oba, INSIDE", "korurlabs/other, OUTSIDE", ", OUTSIDE"})
        @DisplayName("A whole repository is always inside and one off the list never, without a read")
        void repositoryWithoutFolder_isJudgedWithoutARead(String repository, AgentReviewFolderState expectedState) {
            // Act: a pull request is judged whose files a folder entry would have to read.
            AgentReviewFolderState state = validator.judgePullRequest(repository, NUMBER, MAIN, MAIN, HEAD_SHA);

            // Assert: the review list alone gives the answer.
            assertThat(state).isEqualTo(expectedState);
            verifyNoInteractions(githubApprovalsClient, agentPlanVersionRepository, agentTicketReader);
        }
    }

    @Nested
    @DisplayName("Refusing a pull request outside the folder")
    class EnsurePullRequestInsideFolder {

        @Test
        @DisplayName("A pull request judged inside passes")
        void inside_passes() {
            // Act and Assert: nothing is refused.
            assertThatCode(() -> validator.ensurePullRequestInsideFolder(AgentReviewFolderState.INSIDE,
                    REPOSITORY, NUMBER, HEAD_SHA))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @EnumSource(value = AgentReviewFolderState.class, names = "INSIDE", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("A pull request that is outside, behind or unread is refused with SKL_AGW_051")
        void notInside_isRefused(AgentReviewFolderState state) {
            // Act: a pull request that is not inside the folder is checked.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensurePullRequestInsideFolder(state, REPOSITORY, NUMBER, HEAD_SHA));

            // Assert: the refusal carries only its code.
            assertThat(refusal.getErrorCode()).isEqualTo("SKL_AGW_051");
            assertThat(refusal.getErrorValues()).isNullOrEmpty();
        }
    }

    @Nested
    @DisplayName("Judging a plan")
    class IsPlanInsideFolder {

        static List<Named<String[]>> outsideScopes() {
            return List.of(
                    Named.of("one entry outside", new String[]{"apps/web/a.ts", "apps/api/b.ts"}),
                    Named.of("a scope above the folder", new String[]{"apps"}),
                    Named.of("a folder that starts the same", new String[]{"apps/website"}),
                    Named.of("a path with ..", new String[]{"apps/web/../api"}),
                    Named.of("a missing entry", new String[]{"apps/web", null}),
                    Named.of("an empty scope", new String[0]),
                    Named.of("no scope", null));
        }

        @ParameterizedTest
        @CsvSource({"korurlabs/example, apps/web", "korurlabs/example, apps/web/", "KorurLabs/Example, apps/web/src"})
        @DisplayName("A plan is inside when its scope is the folder or below it, however the repository is spelled")
        void folderOrBelow_isInside(String planRepository, String scopeEntry) {
            // Arrange: a live ticket's plan names this path and a file below the folder.
            aStoredPlanOfALiveTicket(aPlan(organizationId, planRepository, scopeEntry, "apps/web/a.ts"));

            // Act and Assert: the agent may decide the plan.
            assertThat(validator.isPlanInsideFolder(organizationId, REPOSITORY, planVersionId)).isTrue();
        }

        @ParameterizedTest
        @MethodSource("outsideScopes")
        @DisplayName("A plan is outside when its scope is empty or names anything but the folder and what is below it")
        void scopeNotWithinTheFolder_isOutside(String[] fileScope) {
            // Arrange: a live ticket's plan has this scope.
            aStoredPlanOfALiveTicket(aPlan(organizationId, REPOSITORY, fileScope));

            // Act and Assert: a person decides the plan.
            assertThat(validator.isPlanInsideFolder(organizationId, REPOSITORY, planVersionId)).isFalse();
        }

        @Test
        @DisplayName("A plan version no agent submitted is outside")
        void noRow_isOutside() {
            // Arrange: the version has no row of an agent.
            when(agentPlanVersionRepository.findByPlanVersionId(planVersionId)).thenReturn(Optional.empty());

            // Act and Assert: a person decides the plan.
            assertThat(validator.isPlanInsideFolder(organizationId, REPOSITORY, planVersionId)).isFalse();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(strings = "5f0c6a52-3d1e-4b7a-9c48-2e6d8b1f7a90")
        @DisplayName("A plan of another or an unknown organization is outside")
        void otherOrganization_isOutside(UUID planOrganizationId) {
            // Arrange: the scope would be inside, but the plan is not known to belong to the caller's organization.
            aStoredPlanOfALiveTicket(aPlan(planOrganizationId, REPOSITORY, FOLDER));

            // Act and Assert: a person decides the plan.
            assertThat(validator.isPlanInsideFolder(organizationId, REPOSITORY, planVersionId)).isFalse();
        }

        @ParameterizedTest
        @CsvSource({"korurlabs/oba", "''", ","})
        @DisplayName("A plan of another or an unknown repository is outside")
        void otherRepository_isOutside(String planRepository) {
            // Arrange: the scope would be inside, but the plan builds elsewhere.
            aStoredPlanOfALiveTicket(aPlan(organizationId, planRepository, FOLDER));

            // Act and Assert: a person decides the plan.
            assertThat(validator.isPlanInsideFolder(organizationId, REPOSITORY, planVersionId)).isFalse();
        }

        @Test
        @DisplayName("A plan whose ticket is no longer live is outside")
        void ticketNotLive_isOutside() {
            // Arrange: the scope is inside, but the ticket was deleted.
            aStoredPlanOfALiveTicket(aPlan(organizationId, REPOSITORY, FOLDER));
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.empty());

            // Act and Assert: a person decides the plan.
            assertThat(validator.isPlanInsideFolder(organizationId, REPOSITORY, planVersionId)).isFalse();
        }

        @Test
        @DisplayName("A plan whose ticket is worked without a pull request is outside, as no files show its change")
        void ticketWithoutPullRequest_isOutside() {
            // Arrange: the scope is inside, but the ticket is a drill.
            aStoredPlanOfALiveTicket(aPlan(organizationId, REPOSITORY, FOLDER));
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(aTicket(true)));

            // Act and Assert: a person decides the plan.
            assertThat(validator.isPlanInsideFolder(organizationId, REPOSITORY, planVersionId)).isFalse();
        }

        @ParameterizedTest
        @CsvSource({"korurlabs/oba, true", "KorurLabs/Oba, true", "korurlabs/other, false", ", false"})
        @DisplayName("A plan for a whole repository is always inside and one off the list never, without a read")
        void repositoryWithoutFolder_isJudgedWithoutARead(String repository, boolean expectedInside) {
            // Act: the plan is judged.
            boolean inside = validator.isPlanInsideFolder(organizationId, repository, planVersionId);

            // Assert: the review list alone gives the answer.
            assertThat(inside).isEqualTo(expectedInside);
            verifyNoInteractions(githubApprovalsClient, agentPlanVersionRepository, agentTicketReader);
        }
    }

    @Nested
    @DisplayName("Refusing a plan outside the folder")
    class EnsurePlanInsideFolder {

        @Test
        @DisplayName("A plan inside the folder passes")
        void inside_passes() {
            // Arrange: a live ticket's plan names the folder.
            aStoredPlanOfALiveTicket(aPlan(organizationId, REPOSITORY, FOLDER));

            // Act and Assert: nothing is refused.
            assertThatCode(() -> validator.ensurePlanInsideFolder(organizationId, REPOSITORY, planVersionId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A plan outside the folder is refused with SKL_AGW_051")
        void outside_isRefused() {
            // Arrange: a live ticket's plan names another folder.
            aStoredPlanOfALiveTicket(aPlan(organizationId, REPOSITORY, "apps/api"));

            // Act: the plan is checked.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensurePlanInsideFolder(organizationId, REPOSITORY, planVersionId));

            // Assert: the refusal carries only its code.
            assertThat(refusal.getErrorCode()).isEqualTo("SKL_AGW_051");
            assertThat(refusal.getErrorValues()).isNullOrEmpty();
        }
    }
}
