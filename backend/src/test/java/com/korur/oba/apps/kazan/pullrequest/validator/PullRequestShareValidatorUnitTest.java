package com.korur.oba.apps.kazan.pullrequest.validator;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

// 4. Internal
import com.korur.oba.apps.kazan.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequest.constant.PullRequestShareConstant;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShare;
import com.korur.oba.apps.kazan.pullrequest.entity.PullRequestShareReviewer;
import com.korur.oba.apps.kazan.pullrequest.mock_data.PullRequestMocks;
import com.korur.oba.apps.kazan.pullrequest.repository.PullRequestShareRepository;
import com.korur.oba.apps.kazan.pullrequest.repository.PullRequestShareReviewerRepository;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubRepositoryPayload;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class PullRequestShareValidatorUnitTest {

    @Mock
    private PullRequestShareRepository pullRequestShareRepository;
    @Mock
    private AppAccessValidator appAccessValidator;
    @Mock
    private AppAccessQueryService appAccessQueryService;
    @Mock
    private PullRequestShareReviewerRepository pullRequestShareReviewerRepository;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private ChatChannelQueryService chatChannelQueryService;
    @Mock
    private GithubClient githubClient;
    @Mock
    private UserQueryService userQueryService;

    private PullRequestShareValidator validator;

    private final UUID organizationId = UUID.randomUUID();
    private final User author = PullRequestMocks.user("Ada", "Lovelace");
    private final User reviewer = PullRequestMocks.user("Alan", "Turing");

    @BeforeEach
    void setUp() {
        validator = new PullRequestShareValidator(pullRequestShareRepository, pullRequestShareReviewerRepository,
                organizationMemberQueryService, appAccessValidator, appAccessQueryService, userQueryService,
                chatChannelQueryService, githubClient, new LoggingService());
    }

    private static void assertRefusal(Throwable thrown, Class<? extends Exception> type,
                                      ExceptionDomainKazanError error) {
        assertThat(thrown).isInstanceOf(type).extracting("errorCode").isEqualTo(error.getCode());
    }

    @Nested
    class EnsureRelatedTicketsValid {

        @Test
        void tenDifferentIds_passes() {
            // Arrange
            List<UUID> ids = Stream.generate(UUID::randomUUID).limit(10).toList();

            // Act and Assert
            assertThatCode(() -> validator.ensureRelatedTicketsValid(ids)).doesNotThrowAnyException();
        }

        @Test
        void emptyList_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureRelatedTicketsValid(List.of())).doesNotThrowAnyException();
        }

        @Test
        void elevenIds_throwsValidationNamingTheField() {
            // Arrange
            List<UUID> ids = Stream.generate(UUID::randomUUID).limit(11).toList();

            // Act
            Throwable thrown = catchThrowable(() -> validator.ensureRelatedTicketsValid(ids));

            // Assert
            assertRefusal(thrown, ValidationException.class, ExceptionDomainKazanError.VAL_PULL_REQUEST_SHARE_INVALID);
            assertThat(((ValidationException) thrown).getErrorValues())
                    .containsKey(PullRequestShareConstant.FIELD_RELATED_TICKET_IDS);
        }

        @Test
        void repeatedId_throwsValidationNamingTheRepeatedId() {
            // Arrange
            UUID repeated = UUID.randomUUID();

            // Act
            Throwable thrown = catchThrowable(
                    () -> validator.ensureRelatedTicketsValid(List.of(repeated, UUID.randomUUID(), repeated)));

            // Assert
            assertRefusal(thrown, ValidationException.class, ExceptionDomainKazanError.VAL_PULL_REQUEST_SHARE_INVALID);
            assertThat(((ValidationException) thrown).getErrorValues())
                    .containsEntry(PullRequestShareConstant.FIELD_RELATED_TICKET_IDS, repeated);
        }

        @Test
        void nullId_throwsValidation() {
            // Arrange
            List<UUID> ids = Arrays.asList(UUID.randomUUID(), null);

            // Act and Assert
            assertRefusal(catchThrowable(() -> validator.ensureRelatedTicketsValid(ids)),
                    ValidationException.class, ExceptionDomainKazanError.VAL_PULL_REQUEST_SHARE_INVALID);
        }

        @Test
        void nullList_throwsValidation() {
            // Act and Assert
            assertRefusal(catchThrowable(() -> validator.ensureRelatedTicketsValid(null)),
                    ValidationException.class, ExceptionDomainKazanError.VAL_PULL_REQUEST_SHARE_INVALID);
        }
    }

    @Nested
    class EnsureRelatedTicketsAccessible {

        @Test
        void everyRequestedTicketFound_passes() {
            // Arrange
            Ticket ticket = PullRequestMocks.ticket(PullRequestMocks.board("Fabrikam"), "ACME-1", "One");

            // Act and Assert
            assertThatCode(() -> validator.ensureRelatedTicketsAccessible(List.of(ticket.getId()), List.of(ticket)))
                    .doesNotThrowAnyException();
        }

        @Test
        void oneTicketMissing_throwsNotFoundNamingTheFirstMissing() {
            // Arrange
            Ticket found = PullRequestMocks.ticket(PullRequestMocks.board("Fabrikam"), "ACME-1", "One");
            UUID missing = UUID.randomUUID();

            // Act
            Throwable thrown = catchThrowable(() -> validator.ensureRelatedTicketsAccessible(
                    List.of(found.getId(), missing, UUID.randomUUID()), List.of(found)));

            // Assert
            assertRefusal(thrown, NotFoundException.class, ExceptionDomainKazanError.NOT_TICKET_FOUND);
            assertThat(((NotFoundException) thrown).getErrorValues())
                    .containsEntry(PullRequestShareConstant.FIELD_TICKET_ID, missing);
        }
    }

    @Nested
    class EnsureShareExists {

        @Test
        void shareInOrganization_returnsShare() {
            // Arrange
            PullRequestShare share = PullRequestMocks.share(author, organizationId);
            when(pullRequestShareRepository.findByIdAndOrganizationId(share.getId(), organizationId))
                    .thenReturn(Optional.of(share));

            // Act and Assert
            assertThat(validator.ensureShareExists(organizationId, share.getId())).isSameAs(share);
        }

        @Test
        void shareOfAnotherOrganizationOrDeleted_throwsNotFound() {
            // Arrange
            UUID shareId = UUID.randomUUID();
            when(pullRequestShareRepository.findByIdAndOrganizationId(shareId, organizationId))
                    .thenReturn(Optional.empty());

            // Act
            Throwable thrown = catchThrowable(
                    () -> validator.ensureShareExists(organizationId, shareId));

            // Assert
            assertRefusal(thrown, NotFoundException.class, ExceptionDomainKazanError.NOT_PULL_REQUEST_SHARE_FOUND);
        }
    }

    /**
     * Who may edit or delete a share: its author, and on a share an agent posted also an OWNER or ADMIN of the
     * organization, because an agent cannot manage the shares it posted.
     */
    @Nested
    @DisplayName("Checking who may manage a share")
    class EnsureCanManage {

        /** A share an agent of the organization posted. */
        private PullRequestShare anAgentsShare() {
            User agent = PullRequestMocks.user("Build", "Agent");
            agent.setKind(UserKind.AGENT);
            return PullRequestMocks.share(agent, organizationId);
        }

        /** The reviewer's ACTIVE membership of the organization, with the given role. */
        private OrganizationMember anActiveMembership(OrganizationMemberRole role) {
            return OrganizationMember.builder().user(reviewer).role(role)
                    .status(OrganizationMemberStatus.ACTIVE).build();
        }

        /**
         * The author manages their own share without any role being read.
         */
        @Test
        @DisplayName("The author may manage their own share")
        void author_passes() {
            // Arrange: a share a person posted.
            PullRequestShare share = PullRequestMocks.share(author, organizationId);

            // Act and Assert: the author passes, and no role is read.
            assertThatCode(() -> validator.ensureCanManage(organizationId, share, author)).doesNotThrowAnyException();
            verifyNoInteractions(organizationMemberQueryService);
        }

        /**
         * An ADMIN manages a share an agent posted, so a share the agent cannot fix itself is never stuck.
         */
        @Test
        @DisplayName("An ADMIN may manage a share an agent posted")
        void adminOnAnAgentsShare_passes() {
            // Arrange: an agent's share, and a reviewer who is an ADMIN.
            PullRequestShare share = anAgentsShare();
            when(organizationMemberQueryService.findMember(organizationId, reviewer.getId()))
                    .thenReturn(Optional.of(anActiveMembership(OrganizationMemberRole.ADMIN)));

            // Act and Assert: the ADMIN passes.
            assertThatCode(() -> validator.ensureCanManage(organizationId, share, reviewer))
                    .doesNotThrowAnyException();
        }

        /**
         * A person's share stays theirs alone: an ADMIN is refused, and no role is even read.
         */
        @Test
        @DisplayName("Someone else, also an ADMIN, may not manage a share a person posted")
        void adminOnAPersonsShare_throwsForbidden() {
            // Arrange: a share a person posted.
            PullRequestShare share = PullRequestMocks.share(author, organizationId);

            // Act and Assert: anyone but the author is refused without a role read.
            assertThatThrownBy(() -> validator.ensureCanManage(organizationId, share, reviewer))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_EDIT_OTHERS_SHARE.getCode());
            verifyNoInteractions(organizationMemberQueryService);
        }

        /**
         * A MEMBER may not manage an agent's share, which only an OWNER or ADMIN takes over.
         */
        @Test
        @DisplayName("A MEMBER may not manage a share an agent posted")
        void memberOnAnAgentsShare_throwsForbidden() {
            // Arrange: an agent's share, and a reviewer who is a MEMBER.
            PullRequestShare share = anAgentsShare();
            when(organizationMemberQueryService.findMember(organizationId, reviewer.getId()))
                    .thenReturn(Optional.of(anActiveMembership(OrganizationMemberRole.MEMBER)));

            // Act and Assert: the MEMBER is refused.
            assertThatThrownBy(() -> validator.ensureCanManage(organizationId, share, reviewer))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_EDIT_OTHERS_SHARE.getCode());
        }
    }

    /**
     * Only the author changes a share's note, because the card shows the note in the author's name; an OWNER or
     * ADMIN who manages an agent's share must send the stored note unchanged.
     */
    @Nested
    @DisplayName("Checking who may change a share's note")
    class EnsureOnlyAuthorChangesNote {

        /** An agent of the organization, which posts shares in its own name. */
        private User anAgent() {
            User agent = PullRequestMocks.user("Build", "Agent");
            agent.setKind(UserKind.AGENT);
            return agent;
        }

        /** A share of the organization the given author posted, with the given note. */
        private PullRequestShare aShareWithNote(User shareAuthor, String note) {
            PullRequestShare share = PullRequestMocks.share(shareAuthor, organizationId);
            share.setNote(note);
            return share;
        }

        /**
         * The author rewrites the note of their own share.
         */
        @Test
        @DisplayName("The author may change the note of their own share")
        void authorWithANewNote_passes() {
            // Arrange: a share a person posted with a note.
            PullRequestShare share = aShareWithNote(author, "please look");

            // Act and Assert: the author's new note passes.
            assertThatCode(() -> validator.ensureOnlyAuthorChangesNote(share, author, "merged for testing"))
                    .doesNotThrowAnyException();
        }

        /**
         * An ADMIN who sends the stored note unchanged writes nothing in the agent's name.
         */
        @Test
        @DisplayName("An ADMIN who keeps the stored note of an agent's share passes")
        void adminKeepingTheStoredNote_passes() {
            // Arrange: an agent's share with the ticket's key as its note.
            PullRequestShare share = aShareWithNote(anAgent(), "ACME-241");

            // Act and Assert: the ADMIN, sending the same note, passes.
            assertThatCode(() -> validator.ensureOnlyAuthorChangesNote(share, reviewer, "ACME-241"))
                    .doesNotThrowAnyException();
        }

        /**
         * An ADMIN's own words would read as the agent's on the card, so a changed note is refused.
         */
        @Test
        @DisplayName("An ADMIN may not change the note of an agent's share")
        void adminWithANewNote_throwsForbidden() {
            // Arrange: an agent's share with the ticket's key as its note.
            PullRequestShare share = aShareWithNote(anAgent(), "ACME-241");

            // Act: the ADMIN sends a note of their own.
            Throwable thrown = catchThrowable(
                    () -> validator.ensureOnlyAuthorChangesNote(share, reviewer, "looks fine to me"));

            // Assert: the ADMIN is refused as for a share they may not edit.
            assertRefusal(thrown, ForbiddenException.class, ExceptionDomainKazanError.SEC_CANNOT_EDIT_OTHERS_SHARE);
        }
    }

    @Nested
    class EnsureReviewer {

        @Test
        void reviewerRow_isReturned() {
            // Arrange
            PullRequestShare share = PullRequestMocks.share(author, organizationId);
            PullRequestShareReviewer row = PullRequestMocks.reviewer(share, reviewer, 0, null);
            when(pullRequestShareReviewerRepository.findByShareIdAndUserId(share.getId(), reviewer.getId()))
                    .thenReturn(Optional.of(row));

            // Act and Assert
            assertThat(validator.ensureReviewer(share, reviewer)).isSameAs(row);
        }

        @Test
        void nonReviewer_throwsForbidden() {
            // Arrange
            PullRequestShare share = PullRequestMocks.share(author, organizationId);
            when(pullRequestShareReviewerRepository.findByShareIdAndUserId(share.getId(), author.getId()))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureReviewer(share, author))
                    .isInstanceOf(ForbiddenException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.SEC_NOT_PULL_REQUEST_REVIEWER.getCode());
        }
    }

    @Nested
    class EnsureWithinLimits {

        @Test
        void noteAtLimitAndTenReviewers_passes() {
            // Arrange
            List<UUID> ids = new ArrayList<>();
            for (int index = 0; index < PullRequestShareConstant.MAX_REVIEWERS; index++) {
                ids.add(UUID.randomUUID());
            }

            // Act and Assert
            assertThatCode(() -> validator.ensureWithinLimits("n".repeat(PullRequestShareConstant.MAX_NOTE_LENGTH),
                    ids)).doesNotThrowAnyException();
        }

        @Test
        void noteOf501Characters_throwsValidation() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureWithinLimits("n".repeat(501), List.of()))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_PULL_REQUEST_SHARE_INVALID.getCode());
        }

        @Test
        void elevenReviewers_throwsValidation() {
            // Arrange
            List<UUID> ids = new ArrayList<>();
            for (int index = 0; index < 11; index++) {
                ids.add(UUID.randomUUID());
            }

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureWithinLimits(null, ids))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void nullReviewerList_throwsValidation() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureWithinLimits(null, null))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void immutableReviewerList_passesWithoutNullPointerException() {
            // Act and Assert
            assertThatCode(() -> validator.ensureWithinLimits(null, List.of(UUID.randomUUID())))
                    .doesNotThrowAnyException();
        }

        @Test
        void nullReviewerId_throwsValidation() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureWithinLimits(null, Arrays.asList(UUID.randomUUID(), null)))
                    .isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    class EnsureReviewersEligible {

        @Test
        void emptyList_passesWithoutLookup() {
            // Act and Assert
            assertThatCode(() -> validator.ensureReviewersEligible(organizationId, author, List.of()))
                    .doesNotThrowAnyException();
        }

        @Test
        void authorAsReviewer_throwsValidation() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureReviewersEligible(organizationId, author,
                    List.of(author.getId())))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_PULL_REQUEST_SHARE_INVALID.getCode());
        }

        @Test
        void duplicateReviewer_throwsValidation() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureReviewersEligible(organizationId, author,
                    List.of(reviewer.getId(), reviewer.getId())))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void reviewerWithoutKazan_throwsMemberWithoutAppAccess() {
            // Arrange
            when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                    PullRequestShareConstant.REVIEWER_ROLES)).thenReturn(Set.of(reviewer.getId()));
            doThrow(new ValidationException(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS))
                    .when(appAccessValidator)
                    .ensureUsersHaveAppAccess(organizationId, App.KAZAN, List.of(reviewer.getId()));

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureReviewersEligible(organizationId, author,
                    List.of(reviewer.getId())))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS.getCode());
        }

        @Test
        void guestOrInactiveReviewer_throwsValidation() {
            // Arrange
            when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                    PullRequestShareConstant.REVIEWER_ROLES)).thenReturn(Set.of());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureReviewersEligible(organizationId, author,
                    List.of(reviewer.getId())))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_PULL_REQUEST_SHARE_INVALID.getCode());
        }

        @Test
        void activeOwnerAdminOrMember_passes() {
            // Arrange
            when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                    PullRequestShareConstant.REVIEWER_ROLES)).thenReturn(Set.of(reviewer.getId()));

            // Act and Assert
            assertThatCode(() -> validator.ensureReviewersEligible(organizationId, author,
                    List.of(reviewer.getId()))).doesNotThrowAnyException();
        }

        @Test
        void reviewerRolesExcludeGuest() {
            // Assert
            assertThat(PullRequestShareConstant.REVIEWER_ROLES).extracting(Enum::name)
                    .containsExactlyInAnyOrder("OWNER", "ADMIN", "MEMBER");
        }
    }

    @Nested
    @DisplayName("Finding who may review a share the server chooses the reviewers of")
    class FindEligibleReviewers {

        @Test
        @DisplayName("The author never reviews their own share")
        void authorAmongThePossibleReviewers_isLeftOut() {
            // Arrange
            // The author and a reviewer are both active members who may open Kazan.
            when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                    PullRequestShareConstant.REVIEWER_ROLES)).thenReturn(Set.of(author.getId(), reviewer.getId()));
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(reviewer.getId())))
                    .thenReturn(Set.of(reviewer.getId()));

            // Act: the reviewers who may review are looked up.
            Set<UUID> eligibleReviewers = validator.findEligibleReviewers(organizationId, author,
                    List.of(author.getId(), reviewer.getId()));

            // Assert: only the reviewer is eligible.
            assertThat(eligibleReviewers).containsExactly(reviewer.getId());
        }

        @Test
        @DisplayName("A user who is no ACTIVE owner, admin or member of the organization, such as a guest, may not "
                + "review")
        void guestAmongThePossibleReviewers_isLeftOut() {
            // Arrange
            // The guest is no active owner, admin or member; the reviewer is one and may open Kazan.
            User guest = PullRequestMocks.user("Gus", "Guest");
            when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                    PullRequestShareConstant.REVIEWER_ROLES)).thenReturn(Set.of(reviewer.getId()));
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, Set.of(reviewer.getId())))
                    .thenReturn(Set.of(reviewer.getId()));

            // Act: the reviewers who may review are looked up.
            Set<UUID> eligibleReviewers = validator.findEligibleReviewers(organizationId, author,
                    List.of(guest.getId(), reviewer.getId()));

            // Assert: only the reviewer is eligible.
            assertThat(eligibleReviewers).containsExactly(reviewer.getId());
        }

        @Test
        @DisplayName("A member who may not open Kazan in the organization may not review")
        void memberWithoutKazanAccess_isLeftOut() {
            // Arrange
            // Both are active members, and only the reviewer may open Kazan.
            User withoutKazan = PullRequestMocks.user("Nora", "Nokazan");
            when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                    PullRequestShareConstant.REVIEWER_ROLES)).thenReturn(Set.of(withoutKazan.getId(), reviewer.getId()));
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                    Set.of(withoutKazan.getId(), reviewer.getId()))).thenReturn(Set.of(reviewer.getId()));

            // Act: the reviewers who may review are looked up.
            Set<UUID> eligibleReviewers = validator.findEligibleReviewers(organizationId, author,
                    List.of(withoutKazan.getId(), reviewer.getId()));

            // Assert: only the reviewer is eligible.
            assertThat(eligibleReviewers).containsExactly(reviewer.getId());
        }

        @Test
        @DisplayName("Each eligible reviewer counts once, in the order given")
        void possibleReviewersRepeated_eachCountsOnceInTheOrderGiven() {
            // Arrange
            // Two active members who may open Kazan; the second is named twice and first.
            User second = PullRequestMocks.user("Grace", "Hopper");
            when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                    PullRequestShareConstant.REVIEWER_ROLES)).thenReturn(Set.of(reviewer.getId(), second.getId()));
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                    Set.of(second.getId(), reviewer.getId()))).thenReturn(Set.of(reviewer.getId(), second.getId()));

            // Act: the reviewers who may review are looked up.
            Set<UUID> eligibleReviewers = validator.findEligibleReviewers(organizationId, author,
                    List.of(second.getId(), reviewer.getId(), second.getId()));

            // Assert: each is eligible once, in the order given.
            assertThat(eligibleReviewers).containsExactly(second.getId(), reviewer.getId());
        }

        @Test
        @DisplayName("With only the author as possible reviewer, nobody is eligible and nothing is read")
        void onlyTheAuthor_nobodyIsEligibleAndNothingIsRead() {
            // Act: the reviewers who may review are looked up for the author alone.
            Set<UUID> eligibleReviewers = validator.findEligibleReviewers(organizationId, author,
                    List.of(author.getId()));

            // Assert
            // Nobody is eligible.
            assertThat(eligibleReviewers).isEmpty();
            // Neither the organization's members nor anyone's Kazan access is read.
            verifyNoInteractions(organizationMemberQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("When no possible reviewer is an active member, nobody's Kazan access is read")
        void noActiveMemberLeft_kazanAccessIsNotRead() {
            // Arrange: the reviewer is no active owner, admin or member.
            when(organizationMemberQueryService.findActiveUserIdsByRoles(organizationId,
                    PullRequestShareConstant.REVIEWER_ROLES)).thenReturn(Set.of());

            // Act: the reviewers who may review are looked up.
            Set<UUID> eligibleReviewers = validator.findEligibleReviewers(organizationId, author,
                    List.of(reviewer.getId()));

            // Assert
            // Nobody is eligible.
            assertThat(eligibleReviewers).isEmpty();
            // Nobody's Kazan access is read.
            verifyNoInteractions(appAccessQueryService);
        }
    }

    @Nested
    @DisplayName("Ensuring an agent may share a pull request in its own name")
    class EnsureAgentMayShare {

        private final User agent = PullRequestMocks.user("Build", "Agent");
        private final Organization organization = Organization.builder().status(OrganizationStatus.ACTIVE).build();
        private final OrganizationMember membership = OrganizationMember.builder().organization(organization)
                .user(agent).role(OrganizationMemberRole.MEMBER).status(OrganizationMemberStatus.ACTIVE).build();

        /**
         * The agent belongs to the organization with an ACTIVE account, an ACTIVE MEMBER membership of an ACTIVE
         * organization, and may open Kazan there. Each test changes one of these.
         */
        @BeforeEach
        void anAgentWhoMayShareInTheOrganization() {
            agent.setStatus(UserStatus.ACTIVE);
            organization.setId(organizationId);
            lenient().when(userQueryService.findAgent(organizationId, agent.getId())).thenReturn(Optional.of(agent));
            lenient().when(organizationMemberQueryService.findMember(organizationId, agent.getId()))
                    .thenReturn(Optional.of(membership));
            lenient().when(appAccessQueryService.hasAppAccess(membership, App.KAZAN)).thenReturn(true);
        }

        @Test
        @DisplayName("An agent that passes every check a person's share passes may share, and is returned")
        void agentWithEveryAccess_isReturned() {
            // Act: the agent's right to share is checked.
            User sharingAgent = validator.ensureAgentMayShare(organizationId, agent.getId());

            // Assert: the agent is returned.
            assertThat(sharingAgent).isSameAs(agent);
        }

        @Test
        @DisplayName("An agent gone from the organization may not share")
        void agentGoneFromTheOrganization_isRefused() {
            // Arrange: the organization no longer has the agent.
            when(userQueryService.findAgent(organizationId, agent.getId())).thenReturn(Optional.empty());

            // Act: the agent's right to share is checked.
            Throwable thrown = catchThrowable(() -> validator.ensureAgentMayShare(organizationId, agent.getId()));

            // Assert: the agent is refused.
            assertThat(thrown).isInstanceOf(ForbiddenException.class).extracting("errorCode")
                    .isEqualTo(ExceptionSecurityError.FORBIDDEN.getCode());
        }

        @Test
        @DisplayName("An agent whose account is not ACTIVE may not share")
        void agentAccountDisabled_isRefused() {
            // Arrange: the agent's account is disabled.
            agent.setStatus(UserStatus.DISABLED);

            // Act: the agent's right to share is checked.
            Throwable thrown = catchThrowable(() -> validator.ensureAgentMayShare(organizationId, agent.getId()));

            // Assert: the agent is refused.
            assertThat(thrown).isInstanceOf(ForbiddenException.class).extracting("errorCode")
                    .isEqualTo(ExceptionSecurityError.FORBIDDEN.getCode());
        }

        @Test
        @DisplayName("An agent without a membership of the organization may not share")
        void agentWithoutMembership_isRefused() {
            // Arrange: the agent has no membership of the organization.
            when(organizationMemberQueryService.findMember(organizationId, agent.getId())).thenReturn(Optional.empty());

            // Act: the agent's right to share is checked.
            Throwable thrown = catchThrowable(() -> validator.ensureAgentMayShare(organizationId, agent.getId()));

            // Assert: the agent is refused.
            assertThat(thrown).isInstanceOf(ForbiddenException.class).extracting("errorCode")
                    .isEqualTo(ExceptionSecurityError.FORBIDDEN.getCode());
        }

        @Test
        @DisplayName("An agent whose membership is not ACTIVE may not share")
        void agentMembershipDisabled_isRefused() {
            // Arrange: the agent's membership is disabled.
            membership.setStatus(OrganizationMemberStatus.DISABLED);

            // Act: the agent's right to share is checked.
            Throwable thrown = catchThrowable(() -> validator.ensureAgentMayShare(organizationId, agent.getId()));

            // Assert: the agent is refused.
            assertThat(thrown).isInstanceOf(ForbiddenException.class).extracting("errorCode")
                    .isEqualTo(ExceptionSecurityError.FORBIDDEN.getCode());
        }

        @Test
        @DisplayName("An agent of an organization that is not ACTIVE may not share")
        void organizationDisabled_isRefused() {
            // Arrange: the organization is disabled.
            organization.setStatus(OrganizationStatus.DISABLED);

            // Act: the agent's right to share is checked.
            Throwable thrown = catchThrowable(() -> validator.ensureAgentMayShare(organizationId, agent.getId()));

            // Assert: the agent is refused.
            assertThat(thrown).isInstanceOf(ForbiddenException.class).extracting("errorCode")
                    .isEqualTo(ExceptionSecurityError.FORBIDDEN.getCode());
        }

        @Test
        @DisplayName("An agent below the MEMBER role may not share")
        void agentIsGuest_isRefused() {
            // Arrange: the agent is a guest of the organization.
            membership.setRole(OrganizationMemberRole.GUEST);

            // Act: the agent's right to share is checked.
            Throwable thrown = catchThrowable(() -> validator.ensureAgentMayShare(organizationId, agent.getId()));

            // Assert: the agent is refused.
            assertThat(thrown).isInstanceOf(ForbiddenException.class).extracting("errorCode")
                    .isEqualTo(ExceptionSecurityError.FORBIDDEN.getCode());
        }

        @Test
        @DisplayName("An agent that may not open Kazan in the organization may not share")
        void agentWithoutKazanAccess_isRefused() {
            // Arrange: the agent may not open Kazan in the organization.
            when(appAccessQueryService.hasAppAccess(membership, App.KAZAN)).thenReturn(false);

            // Act: the agent's right to share is checked.
            Throwable thrown = catchThrowable(() -> validator.ensureAgentMayShare(organizationId, agent.getId()));

            // Assert: the agent is refused.
            assertThat(thrown).isInstanceOf(ForbiddenException.class).extracting("errorCode")
                    .isEqualTo(ExceptionSecurityError.FORBIDDEN.getCode());
        }
    }

    @Nested
    class EnsurePickerQueryValid {

        @Test
        void searchOf101Characters_throwsValidation() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensurePickerQueryValid("s".repeat(101), null, 1))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void pageZero_throwsValidation() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensurePickerQueryValid(null, null, 0))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void fiveAuthorsThatAreLogins_pass() {
            // Act and Assert
            assertThatCode(() -> validator.ensurePickerQueryValid(null,
                    List.of("a", "Ada-Dev", "dependabot[bot]", "x1", "z"), 1)).doesNotThrowAnyException();
        }

        @Test
        void sixAuthors_throwValidation() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensurePickerQueryValid(null,
                    List.of("a", "b", "c", "d", "e", "f"), 1)).isInstanceOf(ValidationException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"a b", "a:b", "", "-a", "a-b[bot", "a\n", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "[bot]", "a OR b"})
        void authorThatIsNotALogin_throwsValidation(String login) {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensurePickerQueryValid(null, List.of(login), 1))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void nullEntryAmongAuthors_isTolerated() {
            // Arrange
            List<String> authors = new ArrayList<>();
            authors.add(null);
            authors.add("octo");

            // Act and Assert
            assertThatCode(() -> validator.ensurePickerQueryValid(null, authors, 1)).doesNotThrowAnyException();
        }

        @Test
        void searchAtLimitAndFirstPage_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensurePickerQueryValid("s".repeat(100), null, 1))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    class GithubLookups {

        @Test
        void organizationNotEnabled_throwsNotFound() {
            // Arrange
            when(githubClient.isEnabledFor(organizationId)).thenReturn(false);

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureGithubEnabled(organizationId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_GITHUB_NOT_CONFIGURED.getCode());
        }

        @Test
        void organizationEnabled_passes() {
            // Arrange
            when(githubClient.isEnabledFor(organizationId)).thenReturn(true);

            // Act and Assert
            assertThatCode(() -> validator.ensureGithubEnabled(organizationId)).doesNotThrowAnyException();
        }

        @Test
        void repositoryOutsideInstallation_throwsNotFound() {
            // Arrange
            when(githubClient.findRepository(5L)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureRepositoryExists(5L))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_GITHUB_REPOSITORY_FOUND.getCode());
        }

        @Test
        void repositoryInInstallation_returnsIt() {
            // Arrange
            GithubRepositoryPayload repository = PullRequestMocks.repository();
            when(githubClient.findRepository(repository.githubRepositoryId())).thenReturn(Optional.of(repository));

            // Act and Assert
            assertThat(validator.ensureRepositoryExists(repository.githubRepositoryId())).isSameAs(repository);
        }

        @Test
        void unknownPullRequest_throwsNotFound() {
            // Arrange
            GithubRepositoryPayload repository = PullRequestMocks.repository();
            when(githubClient.getPullRequest(repository.fullName(), 9)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensurePullRequestExists(repository, 9))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.NOT_GITHUB_PULL_REQUEST_FOUND.getCode());
        }

        @Test
        void knownPullRequest_returnsIt() {
            // Arrange
            GithubRepositoryPayload repository = PullRequestMocks.repository();
            GithubPullRequestPayload pullRequest = PullRequestMocks.pullRequest(9, "Title", "branch");
            when(githubClient.getPullRequest(repository.fullName(), 9)).thenReturn(Optional.of(pullRequest));

            // Act and Assert
            assertThat(validator.ensurePullRequestExists(repository, 9)).isSameAs(pullRequest);
        }
    }

    @Nested
    class EnsurePullRequestChannelExists {

        @Test
        void channelPresent_returnsId() {
            // Arrange
            UUID channelId = UUID.randomUUID();
            when(chatChannelQueryService.findPullRequestChannelId(organizationId))
                    .thenReturn(Optional.of(channelId));

            // Act and Assert
            assertThat(validator.ensurePullRequestChannelExists(organizationId)).isEqualTo(channelId);
        }

        @Test
        void noChannel_throwsValidation() {
            // Arrange
            when(chatChannelQueryService.findPullRequestChannelId(organizationId)).thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensurePullRequestChannelExists(organizationId))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_PULL_REQUEST_CHANNEL_ABSENT.getCode());
        }
    }
}
