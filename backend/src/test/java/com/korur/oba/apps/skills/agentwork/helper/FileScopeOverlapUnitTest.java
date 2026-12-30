package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.dto.internal.FileScopeOverlapInternal;
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;

@ExtendWith(MockitoExtension.class)
class FileScopeOverlapUnitTest {

    private static final String REPOSITORY = "korurlabs/sandbox";

    @Mock
    private AgentPlanVersionRepository agentPlanVersionRepository;
    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();

    private FileScopeOverlap overlap() {
        return new FileScopeOverlap(agentPlanVersionRepository, agentRunRepository, agentPullRequestRepository);
    }

    private AgentPlanVersion plan(UUID planTicketId, String... fileScope) {
        return AgentPlanVersion.builder().id(UUID.randomUUID()).organizationId(organizationId).ticketId(planTicketId)
                .repositoryFullName(REPOSITORY).fileScope(fileScope).build();
    }

    /**
     * Two scopes that name the same file share that file.
     */
    @Test
    void sharedPaths_equalPaths_overlap() {
        assertThat(FileScopeOverlap.sharedPaths(new String[] {"README.md"}, new String[] {"README.md"}))
                .containsExactly("README.md");
    }

    /**
     * A directory and a file inside it overlap in either order, also when the other scope names the directory without
     * its trailing slash, and the shared entry listed is the one of the first scope.
     */
    @Test
    void sharedPaths_directoryAndAFileInIt_overlapInBothDirections() {
        assertThat(FileScopeOverlap.sharedPaths(new String[] {"backend/src/"},
                new String[] {"backend/src/main/App.java"})).containsExactly("backend/src/");
        assertThat(FileScopeOverlap.sharedPaths(new String[] {"backend/src/main/App.java"},
                new String[] {"backend/src"})).containsExactly("backend/src/main/App.java");
    }

    // A shared start of a name is not a shared directory.
    /**
     * The entry src/app shares nothing with src/application.yml, although one name starts with the other.
     */
    @Test
    void sharedPaths_siblingWithTheSameStart_doesNotOverlap() {
        assertThat(FileScopeOverlap.sharedPaths(new String[] {"src/app"}, new String[] {"src/application.yml"}))
                .isEmpty();
    }

    /**
     * Of several entries, only those the other scope covers are listed, in the first scope's order and each once,
     * although src/a.java matches both the other scope's directory and its own entry.
     */
    @Test
    void sharedPaths_severalEntries_listsEachSharedEntryOnceInScopeOrder() {
        assertThat(FileScopeOverlap.sharedPaths(new String[] {"docs/", "src/a.java", "src/b.java"},
                new String[] {"src/", "src/a.java"})).containsExactly("src/a.java", "src/b.java");
    }

    /**
     * Among the plans in build in the same repository, the one of another ticket whose scope lies under the approved
     * plan's backend/src/ is found: the overlap names that ticket and the approved plan's shared entry, and the plan on
     * frontend/ is passed over.
     */
    @Test
    void findOverlap_otherTicketBuildsOnASharedFile_namesThatTicketAndThePaths() {
        UUID otherTicketId = UUID.randomUUID();
        AgentPlanVersion approved = plan(ticketId, "backend/src/", "README.md");
        when(agentPlanVersionRepository.findPlansInBuild(organizationId, ticketId, REPOSITORY, AgentRunKind.BUILD,
                AgentRunConstant.OPEN_STATES, AgentPullRequestState.OPEN))
                .thenReturn(List.of(plan(UUID.randomUUID(), "frontend/"), plan(otherTicketId, "backend/src/main/")));

        Optional<FileScopeOverlapInternal> found = overlap().findOverlap(approved);

        assertThat(found).contains(new FileScopeOverlapInternal(otherTicketId, List.of("backend/src/")));
    }

    /**
     * When the only plan in build covers other files than the approved plan, no overlap is found.
     */
    @Test
    void findOverlap_noSharedFile_findsNothing() {
        AgentPlanVersion approved = plan(ticketId, "backend/src/");
        when(agentPlanVersionRepository.findPlansInBuild(organizationId, ticketId, REPOSITORY, AgentRunKind.BUILD,
                AgentRunConstant.OPEN_STATES, AgentPullRequestState.OPEN))
                .thenReturn(List.of(plan(UUID.randomUUID(), "frontend/")));

        assertThat(overlap().findOverlap(approved)).isEmpty();
    }

    /**
     * An empty scope, the plan of a drill that changes no file, shares nothing with a scope of entries, in either
     * order, and nothing with another empty scope.
     */
    @Test
    void sharedPaths_emptyScope_sharesNothingInBothDirections() {
        assertThat(FileScopeOverlap.sharedPaths(new String[0], new String[] {"README.md", "backend/"})).isEmpty();
        assertThat(FileScopeOverlap.sharedPaths(new String[] {"README.md", "backend/"}, new String[0])).isEmpty();
        assertThat(FileScopeOverlap.sharedPaths(new String[0], new String[0])).isEmpty();
    }

    /**
     * A drill plan with an empty scope finds no overlap while another ticket builds README.md, so its build does not
     * wait; and a plan on README.md finds no overlap with the drill in build, so the drill holds no build back.
     */
    @Test
    void findOverlap_emptyScopeEitherSide_findsNothing() {
        UUID otherTicketId = UUID.randomUUID();
        AgentPlanVersion drill = plan(ticketId);
        AgentPlanVersion other = plan(otherTicketId, "README.md");
        when(agentPlanVersionRepository.findPlansInBuild(organizationId, ticketId, REPOSITORY, AgentRunKind.BUILD,
                AgentRunConstant.OPEN_STATES, AgentPullRequestState.OPEN)).thenReturn(List.of(other));
        when(agentPlanVersionRepository.findPlansInBuild(organizationId, otherTicketId, REPOSITORY, AgentRunKind.BUILD,
                AgentRunConstant.OPEN_STATES, AgentPullRequestState.OPEN)).thenReturn(List.of(drill));

        assertThat(overlap().findOverlap(drill)).isEmpty();
        assertThat(overlap().findOverlap(other)).isEmpty();
    }

    /**
     * A ticket without an open BUILD run but with an open pull request still counts as building, so a run that waits
     * for it keeps waiting.
     */
    @Test
    void isBuilding_openPullRequestWithoutAnOpenBuild_stillBuilds() {
        when(agentRunRepository.existsByTicketIdAndKindAndStateIn(ticketId, AgentRunKind.BUILD,
                AgentRunConstant.OPEN_STATES)).thenReturn(false);
        when(agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN))
                .thenReturn(Optional.of(AgentPullRequest.builder().ticketId(ticketId).build()));

        assertThat(overlap().isBuilding(ticketId)).isTrue();
    }

    /**
     * A ticket with neither an open BUILD run nor an open pull request no longer counts as building, so a run that
     * waits for it stops waiting.
     */
    @Test
    void isBuilding_buildEndedWithoutAPullRequest_buildsNoMore() {
        when(agentRunRepository.existsByTicketIdAndKindAndStateIn(ticketId, AgentRunKind.BUILD,
                AgentRunConstant.OPEN_STATES)).thenReturn(false);
        when(agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN))
                .thenReturn(Optional.empty());

        assertThat(overlap().isBuilding(ticketId)).isFalse();
    }
}
