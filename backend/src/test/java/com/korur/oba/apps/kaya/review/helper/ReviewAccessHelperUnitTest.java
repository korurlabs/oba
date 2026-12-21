package com.korur.oba.apps.kaya.review.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.review.constant.ReviewConstant;
import com.korur.oba.apps.kaya.version.entity.Version;
import com.korur.oba.apps.kaya.version.enums.VersionSource;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReviewAccessHelperUnitTest {

    private final ReviewAccessHelper helper = new ReviewAccessHelper();
    private final UUID proposer = UUID.randomUUID();
    private final UUID reviewer = UUID.randomUUID();

    @Test
    void requiredRole_executableChange_needsOwner() {
        assertEquals(OrganizationMemberRole.OWNER, helper.requiredRole(true));
        assertEquals(OrganizationMemberRole.ADMIN, helper.requiredRole(false));
        assertEquals(OrganizationMemberRole.ADMIN, helper.requiredRole(null));
    }

    @Test
    void refusal_adminApprovesPlainChange_allowed() {
        assertEquals(Optional.empty(), helper.refusal(reviewer, OrganizationMemberRole.ADMIN, version(false, VersionSource.MANUAL), true));
    }

    @Test
    void refusal_adminApprovesExecutableChange_refusedForRole() {
        assertEquals(Optional.of(ReviewConstant.REASON_ROLE),
                helper.refusal(reviewer, OrganizationMemberRole.ADMIN, version(true, VersionSource.MANUAL), true));
    }

    @Test
    void refusal_adminRejectsExecutableChange_allowed() {
        assertEquals(Optional.empty(), helper.refusal(reviewer, OrganizationMemberRole.ADMIN, version(true, VersionSource.MANUAL), false));
    }

    @Test
    void refusal_member_refusedForRole() {
        assertEquals(Optional.of(ReviewConstant.REASON_ROLE),
                helper.refusal(reviewer, OrganizationMemberRole.MEMBER, version(false, VersionSource.MANUAL), false));
    }

    @Test
    void refusal_ownerProposedRollback_refusedAsProposer() {
        assertEquals(Optional.of(ReviewConstant.REASON_PROPOSER),
                helper.refusal(proposer, OrganizationMemberRole.OWNER, version(false, VersionSource.ROLLBACK), true));
    }

    @Nested
    @DisplayName("agentRefusal: which changes the reviewer agent may decide")
    class AgentRefusal {

        @Test
        @DisplayName("The agent may decide a change that runs nothing and that an ADMIN proposed")
        void adminProposedPlainChange_allowed() {
            // Arrange
            Version version = agentReviewed(false, proposer);

            // Act
            Optional<String> refusal = helper.agentRefusal(reviewer, version, false, OrganizationMemberRole.ADMIN);

            // Assert
            assertEquals(Optional.empty(), refusal);
        }

        @Test
        @DisplayName("The agent may decide a change that runs nothing and that an OWNER proposed")
        void ownerProposedPlainChange_allowed() {
            // Arrange
            Version version = agentReviewed(false, proposer);

            // Act
            Optional<String> refusal = helper.agentRefusal(reviewer, version, false, OrganizationMemberRole.OWNER);

            // Assert
            assertEquals(Optional.empty(), refusal);
        }

        @Test
        @DisplayName("An agent never approves code that runs on a developer's machine, even an OWNER's")
        void executableChange_refusedAsExecutable() {
            // Arrange
            Version version = agentReviewed(true, proposer);

            // Act
            Optional<String> refusal = helper.agentRefusal(reviewer, version, false, OrganizationMemberRole.OWNER);

            // Assert
            assertEquals(Optional.of(ReviewConstant.REASON_EXECUTABLE), refusal);
        }

        @Test
        @DisplayName("A change whose executable flag was never set is treated as executable")
        void executableFlagUnset_refusedAsExecutable() {
            // Arrange
            Version version = Version.builder().id(UUID.randomUUID()).proposedBy(proposer).executableChange(null)
                    .source(VersionSource.MANUAL).build();

            // Act
            Optional<String> refusal = helper.agentRefusal(reviewer, version, false, OrganizationMemberRole.OWNER);

            // Assert
            assertEquals(Optional.of(ReviewConstant.REASON_EXECUTABLE), refusal);
        }

        @Test
        @DisplayName("A change an agent proposed waits for a person")
        void agentProposer_refusedAsAgentProposer() {
            // Arrange
            Version version = agentReviewed(false, proposer);

            // Act
            Optional<String> refusal = helper.agentRefusal(reviewer, version, true, OrganizationMemberRole.ADMIN);

            // Assert
            assertEquals(Optional.of(ReviewConstant.REASON_AGENT_PROPOSER), refusal);
        }

        @Test
        @DisplayName("The reviewer agent never decides its own change")
        void reviewerAgentIsProposer_refusedAsAgentProposer() {
            // Arrange
            Version version = agentReviewed(false, reviewer);

            // Act
            Optional<String> refusal = helper.agentRefusal(reviewer, version, false, OrganizationMemberRole.ADMIN);

            // Assert
            assertEquals(Optional.of(ReviewConstant.REASON_AGENT_PROPOSER), refusal);
        }

        @Test
        @DisplayName("A MEMBER's change still needs an admin")
        void memberProposer_refusedForProposerRole() {
            // Arrange
            Version version = agentReviewed(false, proposer);

            // Act
            Optional<String> refusal = helper.agentRefusal(reviewer, version, false, OrganizationMemberRole.MEMBER);

            // Assert
            assertEquals(Optional.of(ReviewConstant.REASON_PROPOSER_ROLE), refusal);
        }

        @Test
        @DisplayName("A change of someone who is no active member any more still needs an admin")
        void proposerNoActiveMember_refusedForProposerRole() {
            // Arrange
            Version version = agentReviewed(false, proposer);

            // Act
            Optional<String> refusal = helper.agentRefusal(reviewer, version, false, null);

            // Assert
            assertEquals(Optional.of(ReviewConstant.REASON_PROPOSER_ROLE), refusal);
        }

        @Test
        @DisplayName("An executable change of an agent is refused for running code first")
        void executableChangeOfAnAgent_refusedAsExecutableFirst() {
            // Arrange
            Version version = agentReviewed(true, proposer);

            // Act
            Optional<String> refusal = helper.agentRefusal(reviewer, version, true, OrganizationMemberRole.MEMBER);

            // Assert
            assertEquals(Optional.of(ReviewConstant.REASON_EXECUTABLE), refusal);
        }

        private Version agentReviewed(boolean executable, UUID proposedBy) {
            return Version.builder().id(UUID.randomUUID()).proposedBy(proposedBy).executableChange(executable)
                    .source(VersionSource.MANUAL).build();
        }
    }

    private Version version(boolean executable, VersionSource source) {
        return Version.builder().id(UUID.randomUUID()).proposedBy(proposer).executableChange(executable).source(source).build();
    }
}
