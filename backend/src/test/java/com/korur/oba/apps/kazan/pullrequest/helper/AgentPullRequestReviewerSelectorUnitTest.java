package com.korur.oba.apps.kazan.pullrequest.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.enums.BoardMemberSpecialtyType;

/**
 * Covers each rule of the reviewer choice for an agent's pull request share, in order: the ticket's own
 * reviewers, the kinds of work of the ticket's labels, the kinds of the plan's files, the board members of
 * those kinds, every member of a review specialty as the last resort, and the reviewer limit.
 */
class AgentPullRequestReviewerSelectorUnitTest {

    private final AgentPullRequestReviewerSelector selector = new AgentPullRequestReviewerSelector();

    private final UUID ticketReviewer = UUID.randomUUID();
    private final UUID backendMember = UUID.randomUUID();
    private final UUID frontendMember = UUID.randomUUID();
    private final UUID devopsMember = UUID.randomUUID();
    private final Map<BoardMemberSpecialtyType, List<UUID>> members = Map.of(
            BoardMemberSpecialtyType.BACKEND_DEVELOPER, List.of(backendMember),
            BoardMemberSpecialtyType.FRONTEND_DEVELOPER, List.of(frontendMember),
            BoardMemberSpecialtyType.DEVOPS_ENGINEER, List.of(devopsMember));
    private final Set<UUID> everyone = Set.of(ticketReviewer, backendMember, frontendMember, devopsMember);

    @Nested
    @DisplayName("Choosing the reviewers of an agent's pull request share")
    class SelectReviewers {

        @Test
        @DisplayName("A ticket reviewer who may review decides: only the ticket's reviewers are asked")
        void ticketHasAnEligibleReviewer_onlyTheTicketsReviewersAreAsked() {
            // Arrange: the ticket has a reviewer who may review, a backend label and a frontend file.

            // Act: the reviewers are chosen.
            List<UUID> reviewers = selector.selectReviewers(List.of(ticketReviewer), List.of("backend"),
                    List.of("frontend/app.tsx"), members, everyone);

            // Assert: only the ticket's reviewer is asked.
            assertThat(reviewers).containsExactly(ticketReviewer);
        }

        @Test
        @DisplayName("When no ticket reviewer may review, the ticket's labels decide")
        void ticketReviewersMayNotReview_theLabelsDecide() {
            // Arrange: the ticket's reviewer may not review, and the ticket carries a frontend label.
            Set<UUID> everyoneButTheTicketReviewer = Set.of(backendMember, frontendMember, devopsMember);

            // Act: the reviewers are chosen.
            List<UUID> reviewers = selector.selectReviewers(List.of(ticketReviewer), List.of("Frontend"), List.of(),
                    members, everyoneButTheTicketReviewer);

            // Assert: the frontend developer is asked.
            assertThat(reviewers).containsExactly(frontendMember);
        }

        @Test
        @DisplayName("Labels name kinds of work in any case and outweigh the plan's files")
        void labelsNameKindsInAnyCase_theirMembersAreAskedAndTheFilesIgnored() {
            // Arrange: the labels name infrastructure and backend work in mixed case, beside a label of no kind.

            // Act: the reviewers are chosen with a frontend file in the plan.
            List<UUID> reviewers = selector.selectReviewers(List.of(), List.of("INFRA", " Backend ", "bug"),
                    List.of("frontend/app.tsx"), members, everyone);

            // Assert: the backend and devops members are asked, in the order of the review specialties.
            assertThat(reviewers).containsExactly(backendMember, devopsMember);
        }

        @Test
        @DisplayName("Without a label that names a kind of work, the kinds of the plan's files decide")
        void noLabelNamesAKind_theKindsOfThePlansFilesDecide() {
            // Arrange: the only label names no kind, and the plan changes a web page and a pipeline.

            // Act: the reviewers are chosen.
            List<UUID> reviewers = selector.selectReviewers(List.of(), List.of("bug"),
                    List.of("frontend/apps/web/page.tsx", ".github/workflows/ci.yml"), members, everyone);

            // Assert: the frontend and devops members are asked.
            assertThat(reviewers).containsExactly(frontendMember, devopsMember);
        }

        @ParameterizedTest(name = "{0} is {1} work")
        @CsvSource({
                "frontend/apps/web/page.tsx, FRONTEND_DEVELOPER",
                "projects/app/mobile/App.tsx, FRONTEND_DEVELOPER",
                "frontend, FRONTEND_DEVELOPER",
                ".github/workflows/ci.yml, DEVOPS_ENGINEER",
                "kubernetes/, DEVOPS_ENGINEER",
                "storm/cloud/main.tf, DEVOPS_ENGINEER",
                "infra/network.tf, DEVOPS_ENGINEER",
                "backend/Dockerfile, DEVOPS_ENGINEER",
                "frontend/apps/web/Dockerfile, DEVOPS_ENGINEER",
                "backend/src/main/java/App.java, BACKEND_DEVELOPER",
                "frontend-tools/build.ts, BACKEND_DEVELOPER",
                "docs/terraform.md, BACKEND_DEVELOPER",
                "README.md, BACKEND_DEVELOPER",
                "/, BACKEND_DEVELOPER"
        })
        @DisplayName("A file is infrastructure work in a pipeline, cluster or cloud folder, as Terraform or as a "
                + "Dockerfile; otherwise client work in a frontend or mobile folder; otherwise backend work")
        void onePlannedFile_itsKindOfWorkDecides(String path, BoardMemberSpecialtyType expected) {
            // Arrange: the ticket has no reviewer and no label, and the plan changes one file.

            // Act: the reviewers are chosen.
            List<UUID> reviewers = selector.selectReviewers(List.of(), List.of(), List.of(path), members, everyone);

            // Assert: the member of the file's kind of work is asked.
            assertThat(reviewers).containsExactly(members.get(expected).getFirst());
        }

        @Test
        @DisplayName("A blank path in the plan names no file and counts for no kind of work")
        void blankPlannedPath_countsForNothing() {
            // Arrange: the plan holds a blank path beside a frontend file.

            // Act: the reviewers are chosen.
            List<UUID> reviewers = selector.selectReviewers(List.of(), List.of(), List.of(" ", "frontend/package.json"),
                    members, everyone);

            // Assert: only the frontend developer is asked.
            assertThat(reviewers).containsExactly(frontendMember);
        }

        @Test
        @DisplayName("A member of several matching specialties is asked once, in the order of the review specialties")
        void memberWithSeveralMatchingSpecialties_isAskedOnceInSpecialtyOrder() {
            // Arrange
            // A full-stack member is a backend and a frontend developer of the board.
            UUID fullStack = UUID.randomUUID();
            Map<BoardMemberSpecialtyType, List<UUID>> boardMembers = Map.of(
                    BoardMemberSpecialtyType.BACKEND_DEVELOPER, List.of(fullStack, backendMember),
                    BoardMemberSpecialtyType.FRONTEND_DEVELOPER, List.of(frontendMember, fullStack));
            // All three may review.
            Set<UUID> eligible = Set.of(fullStack, backendMember, frontendMember);

            // Act: the reviewers are chosen for a frontend and backend ticket.
            List<UUID> reviewers = selector.selectReviewers(List.of(), List.of("frontend", "backend"), List.of(),
                    boardMembers, eligible);

            // Assert: the full-stack member is asked once, with the backend members first.
            assertThat(reviewers).containsExactly(fullStack, backendMember, frontendMember);
        }

        @Test
        @DisplayName("When no member of the named kinds may review, every eligible member of a review specialty is "
                + "asked")
        void namedKindsHaveNoEligibleMember_everyEligibleSpecialistIsAsked() {
            // Arrange: the ticket names backend work, and the backend developer may not review.
            Set<UUID> everyoneButTheBackendMember = Set.of(frontendMember, devopsMember);

            // Act: the reviewers are chosen.
            List<UUID> reviewers = selector.selectReviewers(List.of(), List.of("backend"), List.of(), members,
                    everyoneButTheBackendMember);

            // Assert: the frontend and devops members are asked.
            assertThat(reviewers).containsExactly(frontendMember, devopsMember);
        }

        @Test
        @DisplayName("When nothing names a kind of work, every eligible member of a review specialty is asked")
        void nothingNamesAKind_everyEligibleSpecialistIsAsked() {
            // Arrange: the ticket has no reviewer, no label and no planned file.

            // Act: the reviewers are chosen.
            List<UUID> reviewers = selector.selectReviewers(List.of(), List.of(), List.of(), members, everyone);

            // Assert: the backend, frontend and devops members are asked, in that order.
            assertThat(reviewers).containsExactly(backendMember, frontendMember, devopsMember);
        }

        @Test
        @DisplayName("When nobody may review, nobody is asked")
        void nobodyMayReview_nobodyIsAsked() {
            // Arrange: the ticket has a reviewer and a backend label, but nobody may review.

            // Act: the reviewers are chosen.
            List<UUID> reviewers = selector.selectReviewers(List.of(ticketReviewer), List.of("backend"), List.of(),
                    members, Set.of());

            // Assert: the list is empty.
            assertThat(reviewers).isEmpty();
        }

        @Test
        @DisplayName("At most ten reviewers are asked, the first ten in order")
        void moreThanTenTicketReviewers_theFirstTenAreAsked() {
            // Arrange
            // The ticket has twelve reviewers, who all may review.
            List<UUID> ticketReviewers = new ArrayList<>();
            for (int index = 0; index < 12; index++) {
                ticketReviewers.add(UUID.randomUUID());
            }

            // Act: the reviewers are chosen.
            List<UUID> reviewers = selector.selectReviewers(ticketReviewers, List.of(), List.of(), members,
                    new HashSet<>(ticketReviewers));

            // Assert: the first ten are asked, in the ticket's order.
            assertThat(reviewers).containsExactlyElementsOf(ticketReviewers.subList(0, 10));
        }
    }
}
