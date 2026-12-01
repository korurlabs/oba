package com.korur.oba.apps.kaya.agentwork.helper;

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
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;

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

    @Test
    void sharedPaths_equalPaths_overlap() {
        assertThat(FileScopeOverlap.sharedPaths(new String[] {"README.md"}, new String[] {"README.md"}))
                .containsExactly("README.md");
    }

    @Test
    void sharedPaths_directoryAndAFileInIt_overlapInBothDirections() {
        assertThat(FileScopeOverlap.sharedPaths(new String[] {"backend/src/"},
                new String[] {"backend/src/main/App.java"})).containsExactly("backend/src/");
        assertThat(FileScopeOverlap.sharedPaths(new String[] {"backend/src/main/App.java"},
                new String[] {"backend/src"})).containsExactly("backend/src/main/App.java");
    }

    // A shared start of a name is not a shared directory.
    @Test
    void sharedPaths_siblingWithTheSameStart_doesNotOverlap() {
        assertThat(FileScopeOverlap.sharedPaths(new String[] {"src/app"}, new String[] {"src/application.yml"}))
                .isEmpty();
    }

    @Test
    void sharedPaths_severalEntries_listsEachSharedEntryOnceInScopeOrder() {
        assertThat(FileScopeOverlap.sharedPaths(new String[] {"docs/", "src/a.java", "src/b.java"},
                new String[] {"src/", "src/a.java"})).containsExactly("src/a.java", "src/b.java");
    }

    @Test
    void findOverlap_otherTicketBuildsOnASharedFile_namesThatTicketAndThePaths() {
        UUID otherTicketId = UUID.randomUUID();
        AgentPlanVersion approved = plan(ticketId, "backend/src/", "README.md");
        when(agentPlanVersionRepository.findPlansInBuild(organizationId, ticketId, REPOSITORY, AgentRunKind.BUILD,
                AgentRunConstant.OPEN_STATES, AgentPullRequestState.OPEN))
                .thenReturn(List.of(plan(UUID.randomUUID(), "frontend/"), plan(otherTicketId, "backend/src/main/")));

        Optional<FileScopeOverlap.Overlap> found = overlap().findOverlap(approved);

        assertThat(found).contains(new FileScopeOverlap.Overlap(otherTicketId, List.of("backend/src/")));
    }

    @Test
    void findOverlap_noSharedFile_findsNothing() {
        AgentPlanVersion approved = plan(ticketId, "backend/src/");
        when(agentPlanVersionRepository.findPlansInBuild(organizationId, ticketId, REPOSITORY, AgentRunKind.BUILD,
                AgentRunConstant.OPEN_STATES, AgentPullRequestState.OPEN))
                .thenReturn(List.of(plan(UUID.randomUUID(), "frontend/")));

        assertThat(overlap().findOverlap(approved)).isEmpty();
    }

    @Test
    void isBuilding_openPullRequestWithoutAnOpenBuild_stillBuilds() {
        when(agentRunRepository.existsByTicketIdAndKindAndStateIn(ticketId, AgentRunKind.BUILD,
                AgentRunConstant.OPEN_STATES)).thenReturn(false);
        when(agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN))
                .thenReturn(Optional.of(AgentPullRequest.builder().ticketId(ticketId).build()));

        assertThat(overlap().isBuilding(ticketId)).isTrue();
    }

    @Test
    void isBuilding_buildEndedWithoutAPullRequest_buildsNoMore() {
        when(agentRunRepository.existsByTicketIdAndKindAndStateIn(ticketId, AgentRunKind.BUILD,
                AgentRunConstant.OPEN_STATES)).thenReturn(false);
        when(agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN))
                .thenReturn(Optional.empty());

        assertThat(overlap().isBuilding(ticketId)).isFalse();
    }
}
