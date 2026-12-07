package com.korur.oba.apps.kazan.pullrequest.helper;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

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
    class Select {

        @Test
        void ticketHasAnEligibleReviewer_returnsTheTicketsReviewersOnly() {
            // Act
            List<UUID> reviewers = selector.select(List.of(ticketReviewer), List.of("backend"),
                    List.of("frontend/app.tsx"), members, everyone);

            // Assert
            assertThat(reviewers).containsExactly(ticketReviewer);
        }

        @Test
        void ticketReviewersNotEligible_choosesByLabelsInstead() {
            // Act
            List<UUID> reviewers = selector.select(List.of(ticketReviewer), List.of("Frontend"), List.of(), members,
                    Set.of(backendMember, frontendMember, devopsMember));

            // Assert
            assertThat(reviewers).containsExactly(frontendMember);
        }

        @Test
        void labelsNameKindsInAnyCase_returnsTheMembersOfThoseKindsAndIgnoresTheFiles() {
            // Act
            List<UUID> reviewers = selector.select(List.of(), List.of("INFRA", " Backend ", "bug"),
                    List.of("frontend/app.tsx"), members, everyone);

            // Assert
            assertThat(reviewers).containsExactly(backendMember, devopsMember);
        }

        @Test
        void noLabelNamesAKind_choosesByTheKindsOfThePlansFiles() {
            // Act
            List<UUID> reviewers = selector.select(List.of(), List.of("bug"),
                    List.of("frontend/apps/web/page.tsx", ".github/workflows/ci.yml"), members, everyone);

            // Assert
            assertThat(reviewers).containsExactly(frontendMember, devopsMember);
        }

        @Test
        void memberWithSeveralMatchingSpecialties_isListedOnceInSpecialtyOrder() {
            // Arrange
            UUID fullStack = UUID.randomUUID();
            Map<BoardMemberSpecialtyType, List<UUID>> boardMembers = Map.of(
                    BoardMemberSpecialtyType.BACKEND_DEVELOPER, List.of(fullStack, backendMember),
                    BoardMemberSpecialtyType.FRONTEND_DEVELOPER, List.of(frontendMember, fullStack));
            Set<UUID> eligible = Set.of(fullStack, backendMember, frontendMember);

            // Act
            List<UUID> reviewers = selector.select(List.of(), List.of("frontend", "backend"), List.of(),
                    boardMembers, eligible);

            // Assert
            assertThat(reviewers).containsExactly(fullStack, backendMember, frontendMember);
        }

        @Test
        void kindsHaveNoEligibleMember_returnsEveryEligibleMemberOfAReviewSpecialty() {
            // Act
            List<UUID> reviewers = selector.select(List.of(), List.of("backend"), List.of(), members,
                    Set.of(frontendMember, devopsMember));

            // Assert
            assertThat(reviewers).containsExactly(frontendMember, devopsMember);
        }

        @Test
        void nothingNamesAKind_returnsEveryEligibleMemberOfAReviewSpecialty() {
            // Act
            List<UUID> reviewers = selector.select(List.of(), List.of(), List.of(), members, everyone);

            // Assert
            assertThat(reviewers).containsExactly(backendMember, frontendMember, devopsMember);
        }

        @Test
        void nobodyIsEligible_returnsEmpty() {
            // Act
            List<UUID> reviewers = selector.select(List.of(ticketReviewer), List.of("backend"), List.of(), members,
                    Set.of());

            // Assert
            assertThat(reviewers).isEmpty();
        }

        @Test
        void moreThanTenCandidates_keepsTheFirstTenInOrder() {
            // Arrange
            List<UUID> ticketReviewers = IntStream.range(0, 12).mapToObj((int index) -> UUID.randomUUID()).toList();

            // Act
            List<UUID> reviewers = selector.select(ticketReviewers, List.of(), List.of(), members,
                    new HashSet<>(ticketReviewers));

            // Assert
            assertThat(reviewers).containsExactlyElementsOf(ticketReviewers.subList(0, 10));
        }
    }

    @Nested
    class SpecialtiesOfFiles {

        @ParameterizedTest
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
        void onePath_hasTheKindOfItsSegmentsAndName(String path, BoardMemberSpecialtyType expected) {
            // Act and Assert
            assertThat(selector.specialtiesOfFiles(List.of(path))).containsExactly(expected);
        }

        @Test
        void blankAndMixedPaths_ignoreTheBlankAndCollectEveryKind() {
            // Act
            Set<BoardMemberSpecialtyType> specialties = selector.specialtiesOfFiles(
                    List.of(" ", "backend/pom.xml", "frontend/package.json"));

            // Assert
            assertThat(specialties).containsExactlyInAnyOrder(BoardMemberSpecialtyType.BACKEND_DEVELOPER,
                    BoardMemberSpecialtyType.FRONTEND_DEVELOPER);
        }
    }
}
