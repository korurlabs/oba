package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.review.constant.ReviewConstant;
import com.korur.oba.apps.skills.review.service.ReviewQueryService;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.enums.VersionStatus;
import com.korur.oba.apps.skills.version.event.VersionSubmittedEvent;
import com.korur.oba.apps.skills.version.service.VersionQueryService;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentChangeSubmittedListenerUnitTest {

    @Mock
    private UserQueryService userQueryService;
    @Mock
    private VersionQueryService versionQueryService;
    @Mock
    private PackQueryService packQueryService;
    @Mock
    private ReviewQueryService reviewQueryService;
    @Mock
    private AgentRoutineService agentRoutineService;

    private final AgentReviewProperties agentReviewProperties = new AgentReviewProperties();
    private AgentChangeSubmittedListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID versionId = UUID.fromString("7c1d2e3f-4a5b-4c6d-8e7f-9a0b1c2d3e4f");
    private final UUID packId = UUID.fromString("2b7e1c4d-5f6a-4b7c-8d9e-0f1a2b3c4d5e");
    private final UUID reviewerAgentUserId = UUID.randomUUID();
    private final VersionSubmittedEvent event = new VersionSubmittedEvent(organizationId, versionId);
    private final Version version = Version.builder().id(versionId).organizationId(organizationId).packId(packId)
            .number(7).status(VersionStatus.IN_REVIEW).executableChange(false).build();

    @BeforeEach
    void setUp() {
        listener = new AgentChangeSubmittedListener(agentReviewProperties, userQueryService, versionQueryService,
                packQueryService, reviewQueryService, agentRoutineService, new LoggingService());
    }

    private void reviewerOfTheOrganization() {
        agentReviewProperties.setAgentUserId(reviewerAgentUserId);
        when(userQueryService.findAgent(organizationId, reviewerAgentUserId))
                .thenReturn(Optional.of(User.builder().id(reviewerAgentUserId).build()));
        when(versionQueryService.getEntityById(organizationId, versionId)).thenReturn(version);
    }

    @Nested
    @DisplayName("onVersionSubmitted: asking the reviewer agent for its decision on a config change")
    class OnVersionSubmitted {

        @Test
        @DisplayName("A change the agent may decide fires the reviewer's routine once with the change review text")
        void allowedChange_firesOnceWithTheChangeReviewText() {
            // Arrange: a reviewer agent of the organization, a change it may decide and a routine that accepts.
            reviewerOfTheOrganization();
            when(reviewQueryService.findAgentRefusal(organizationId, version, reviewerAgentUserId))
                    .thenReturn(Optional.empty());
            when(packQueryService.getEntityById(organizationId, packId))
                    .thenReturn(Pack.builder().id(packId).name("org-pack").build());
            String fireText = "{\"v\":1,\"kind\":\"CHANGE_REVIEW\",\"versionId\":\"" + versionId + "\",\"packId\":\""
                    + packId + "\",\"pack\":\"org-pack\",\"number\":7}";
            when(agentRoutineService.fire(organizationId, reviewerAgentUserId, fireText)).thenReturn(
                    Optional.of(new RoutineFireResult(RoutineFireStatus.FIRED, 200, "session", "url")));

            // Act: the submit has committed.
            listener.onVersionSubmitted(event);

            // Assert: the reviewer's routine is fired once, in the version's organization, with exactly that text.
            verify(agentRoutineService).fire(organizationId, reviewerAgentUserId, fireText);
        }

        @Test
        @DisplayName("Without a configured reviewer agent nothing is read or fired, so the change waits for a person")
        void noReviewerConfigured_firesNothing() {
            // Act: the submit has committed.
            listener.onVersionSubmitted(event);

            // Assert: nothing is read and no routine is fired.
            verifyNoInteractions(userQueryService, versionQueryService, reviewQueryService, agentRoutineService);
        }

        @Test
        @DisplayName("A reviewer agent of another organization is not asked about this organization's change")
        void reviewerOfAnotherOrganization_firesNothing() {
            // Arrange: a configured reviewer agent that is not an agent of this organization.
            agentReviewProperties.setAgentUserId(reviewerAgentUserId);
            when(userQueryService.findAgent(organizationId, reviewerAgentUserId)).thenReturn(Optional.empty());

            // Act: the submit has committed.
            listener.onVersionSubmitted(event);

            // Assert: the version, the review and the routine are not touched.
            verifyNoInteractions(versionQueryService, reviewQueryService, agentRoutineService);
        }

        @ParameterizedTest
        @ValueSource(strings = {ReviewConstant.REASON_EXECUTABLE, ReviewConstant.REASON_AGENT_PROPOSER,
                ReviewConstant.REASON_PROPOSER_ROLE})
        @DisplayName("An executable change, an agent's change or a MEMBER's change is never sent to the agent")
        void refusedChange_firesNothing(String reason) {
            // Arrange: a reviewer agent of the organization and a change that the agent may not decide, for the given reason.
            reviewerOfTheOrganization();
            when(reviewQueryService.findAgentRefusal(organizationId, version, reviewerAgentUserId))
                    .thenReturn(Optional.of(reason));

            // Act: the submit has committed.
            listener.onVersionSubmitted(event);

            // Assert: no routine is fired and the pack is not even read.
            verify(agentRoutineService, never()).fire(any(), any(), anyString());
            verifyNoInteractions(packQueryService);
        }
    }
}
