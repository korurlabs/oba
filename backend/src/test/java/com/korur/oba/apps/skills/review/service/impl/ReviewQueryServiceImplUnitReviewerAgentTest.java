package com.korur.oba.apps.skills.review.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.review.constant.ReviewConstant;
import com.korur.oba.apps.skills.review.dto.response.AgentChangeReviewResponse;
import com.korur.oba.apps.skills.review.helper.ReviewAccessHelper;
import com.korur.oba.apps.skills.review.mapper.ReviewMapper;
import com.korur.oba.apps.skills.review.repository.ReviewRepository;
import com.korur.oba.apps.skills.review.validator.ReviewValidator;
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.validation.enums.ViolationRule;
import com.korur.oba.apps.skills.version.dto.response.FileDiffResponse;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.enums.VersionSource;
import com.korur.oba.apps.skills.version.enums.VersionStatus;
import com.korur.oba.apps.skills.version.service.VersionQueryService;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReviewQueryServiceImplUnitReviewerAgentTest {

    @Mock
    private VersionQueryService versionQueryService;
    @Mock
    private ReleaseQueryService releaseQueryService;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private PackQueryService packQueryService;

    private ReviewQueryServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID versionId = UUID.randomUUID();
    private final UUID packId = UUID.randomUUID();
    private final UUID proposerId = UUID.randomUUID();
    private final User reviewer = agent(UUID.randomUUID());
    private Version version;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        AgentReviewProperties properties = new AgentReviewProperties();
        properties.setAgentUserId(reviewer.getId());
        AgentReviewValidator agentReviewValidator = new AgentReviewValidator(mock(GithubClient.class),
                mock(GithubReviewerClient.class), mock(OrganizationMemberQueryService.class), properties,
                loggingService);
        ReviewAccessHelper reviewAccessHelper = new ReviewAccessHelper();
        service = new ReviewQueryServiceImpl(mock(OrganizationAccessQueryService.class), versionQueryService,
                releaseQueryService, mock(ReviewRepository.class), reviewAccessHelper,
                new ReviewMapper(mock(SkillsUserQueryService.class), releaseQueryService, reviewAccessHelper),
                loggingService, skillsUserQueryService, organizationMemberQueryService, packQueryService,
                agentReviewValidator, new ReviewValidator(loggingService));
        version = Version.builder().id(versionId).organizationId(organizationId).packId(packId).number(4)
                .proposedBy(proposerId).status(VersionStatus.IN_REVIEW).source(VersionSource.MANUAL)
                .executableChange(false).build();
        when(versionQueryService.getEntityById(organizationId, versionId)).thenReturn(version);
        proposer(UserKind.HUMAN, OrganizationMemberRole.ADMIN, OrganizationMemberStatus.ACTIVE);
    }

    @Nested
    @DisplayName("getAgentChangeReview: the reviewer agent reads a config change before its decision")
    class GetAgentChangeReview {

        @Test
        @DisplayName("A change the agent may decide is served with its pack name, violations and file diffs")
        void allowedChange_servedWithPackViolationsAndDiffs() {
            // Arrange: an ADMIN's change in review, with one violation, one file diff and a pack name.
            VersionResponse versionResponse = VersionResponse.builder().id(versionId).packId(packId).number(4)
                    .status(VersionStatus.IN_REVIEW).proposedBy(proposerId).proposedByName("Ada Admin").build();
            List<Violation> violations = List.of(new Violation("AGENTS.md", ViolationRule.SYMLINK_DANGLING, "dangling",
                    UUID.randomUUID(), null));
            List<FileDiffResponse> files = List.of(FileDiffResponse.builder().path("AGENTS.md").build());
            when(versionQueryService.getVersionResponse(organizationId, version)).thenReturn(versionResponse);
            when(releaseQueryService.validateVersion(organizationId, version)).thenReturn(violations);
            when(versionQueryService.getDiff(organizationId, versionId, null, null)).thenReturn(files);
            when(packQueryService.getEntityById(organizationId, packId))
                    .thenReturn(Pack.builder().id(packId).name("org-pack").build());

            // Act: the reviewer agent reads the change.
            AgentChangeReviewResponse response = service.getAgentChangeReview(reviewer, versionId);

            // Assert: the response holds the version, the pack name, the violations and the files.
            assertSame(versionResponse, response.version());
            assertEquals("org-pack", response.packName());
            assertEquals(violations, response.violations());
            assertEquals(files, response.files());
        }

        @Test
        @DisplayName("A MEMBER's change is not served to the agent, so it never reads a change an admin must decide")
        void memberProposedChange_forbiddenWithTheReason() {
            // Arrange: a change in review that a MEMBER proposed.
            proposer(UserKind.HUMAN, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE);

            // Act: the reviewer agent reads the change.
            ForbiddenException exception = assertThrows(ForbiddenException.class,
                    () -> service.getAgentChangeReview(reviewer, versionId));

            // Assert: the read is forbidden with PROPOSER_ROLE and no diff is read.
            assertEquals("SKL_CFG_004", exception.getErrorCode());
            assertEquals(ReviewConstant.REASON_PROPOSER_ROLE, exception.getErrorValues().get(ReviewConstant.FIELD_REASON));
            verify(versionQueryService, never()).getDiff(any(), any(), any(), any());
        }

        @Test
        @DisplayName("A version that no longer waits for a review is a conflict")
        void versionNotInReview_conflict() {
            // Arrange: a version that is a draft again.
            version.setStatus(VersionStatus.DRAFT);

            // Act: the reviewer agent reads the change.
            ConflictException exception = assertThrows(ConflictException.class,
                    () -> service.getAgentChangeReview(reviewer, versionId));

            // Assert: the read is a conflict and the releases are not checked.
            assertEquals("SKL_CFG_017", exception.getErrorCode());
            verifyNoInteractions(releaseQueryService);
        }

        @Test
        @DisplayName("A caller that is not the reviewer agent is refused before the version is read")
        void callerNotTheReviewerAgent_forbiddenBeforeTheVersionIsRead() {
            // Act: an agent that is not the reviewer agent reads the change.
            ForbiddenException exception = assertThrows(ForbiddenException.class,
                    () -> service.getAgentChangeReview(agent(UUID.randomUUID()), versionId));

            // Assert: the read is forbidden and the version is never read.
            assertEquals("SKL_AGW_045", exception.getErrorCode());
            verifyNoInteractions(versionQueryService);
        }
    }

    @Nested
    @DisplayName("findAgentRefusal: why the reviewer agent may not decide a change")
    class FindAgentRefusal {

        @Test
        @DisplayName("A plain change of an active ADMIN may be decided by the agent")
        void activeAdminProposer_noRefusal() {
            // Act: the refusal for the reviewer agent is looked up.
            Optional<String> refusal = service.findAgentRefusal(organizationId, version, reviewer.getId());

            // Assert: there is no refusal.
            assertEquals(Optional.empty(), refusal);
        }

        @Test
        @DisplayName("An executable change waits for an OWNER")
        void executableChange_refusedAsExecutable() {
            // Arrange: a change in review that runs code on a developer's machine.
            version.setExecutableChange(true);

            // Act: the refusal for the reviewer agent is looked up.
            Optional<String> refusal = service.findAgentRefusal(organizationId, version, reviewer.getId());

            // Assert: the refusal is EXECUTABLE.
            assertEquals(Optional.of(ReviewConstant.REASON_EXECUTABLE), refusal);
        }

        @Test
        @DisplayName("A change an agent proposed waits for a person")
        void agentProposer_refusedAsAgentProposer() {
            // Arrange: a proposer that is an agent.
            proposer(UserKind.AGENT, OrganizationMemberRole.ADMIN, OrganizationMemberStatus.ACTIVE);

            // Act: the refusal for the reviewer agent is looked up.
            Optional<String> refusal = service.findAgentRefusal(organizationId, version, reviewer.getId());

            // Assert: the refusal is AGENT_PROPOSER.
            assertEquals(Optional.of(ReviewConstant.REASON_AGENT_PROPOSER), refusal);
        }

        @Test
        @DisplayName("A change of a disabled ADMIN still needs an admin")
        void disabledAdminProposer_refusedForProposerRole() {
            // Arrange: a proposer who is an ADMIN with a disabled membership.
            proposer(UserKind.HUMAN, OrganizationMemberRole.ADMIN, OrganizationMemberStatus.DISABLED);

            // Act: the refusal for the reviewer agent is looked up.
            Optional<String> refusal = service.findAgentRefusal(organizationId, version, reviewer.getId());

            // Assert: the refusal is PROPOSER_ROLE.
            assertEquals(Optional.of(ReviewConstant.REASON_PROPOSER_ROLE), refusal);
        }

        @Test
        @DisplayName("A change of someone who is no member any more still needs an admin")
        void removedProposer_refusedForProposerRole() {
            // Arrange: a proposer who is no member of the organization any more.
            when(organizationMemberQueryService.findMember(organizationId, proposerId)).thenReturn(Optional.empty());

            // Act: the refusal for the reviewer agent is looked up.
            Optional<String> refusal = service.findAgentRefusal(organizationId, version, reviewer.getId());

            // Assert: the refusal is PROPOSER_ROLE.
            assertEquals(Optional.of(ReviewConstant.REASON_PROPOSER_ROLE), refusal);
        }
    }

    private void proposer(UserKind kind, OrganizationMemberRole role, OrganizationMemberStatus status) {
        when(skillsUserQueryService.getKinds(organizationId, List.of(proposerId))).thenReturn(Map.of(proposerId, kind));
        when(organizationMemberQueryService.findMember(organizationId, proposerId))
                .thenReturn(Optional.of(OrganizationMember.builder().role(role).status(status).build()));
    }

    private User agent(UUID id) {
        return User.builder().id(id).kind(UserKind.AGENT)
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build()).build();
    }
}
