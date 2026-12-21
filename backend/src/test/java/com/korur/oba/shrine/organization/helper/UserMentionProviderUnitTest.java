package com.korur.oba.shrine.organization.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberKindSummaryProjection;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class UserMentionProviderUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private LoggingService loggingService;

    private UserMentionProvider provider;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final UUID orgId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        provider = new UserMentionProvider(organizationMemberQueryService, clock, loggingService);
    }

    @Nested
    @DisplayName("type")
    class Type {

        @Test
        @DisplayName("The provider finds users")
        void always_returnsUser() {
            // Arrange: nothing to prepare

            // Act: the provider is asked which kind of target it finds.
            MentionEntityType type = provider.type();

            // Assert: it answers users.
            assertThat(type).isEqualTo(MentionEntityType.USER);
        }
    }

    @Nested
    @DisplayName("search active members as mention targets")
    class Search {

        @Test
        @DisplayName("A text found in the label, in any letter case, returns the members whose name holds it")
        void matchingLabel_returnsMembersWhoseNameContainsTheTextIgnoringCase() {
            // Arrange
            // Three active members: Ada and ADAM hold "ada" in their names, Grace does not.
            MemberRow ada = member("ada@example.com", "Ada", "Lovelace");
            MemberRow grace = member("grace@example.com", "Grace", "Hopper");
            MemberRow adam = member("adam@example.com", "ADAM", "Smith");
            // The organization returns them with Grace first.
            givenActiveMembers(grace, ada, adam);

            // Act: the picker searches for "aDa" with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(null, orgId, "  aDa ", 10);

            // Assert: Ada and ADAM match regardless of case, Grace does not, in label order.
            assertThat(targets).extracting(MentionTargetSummary::label).containsExactly("Ada Lovelace", "ADAM Smith");
        }

        @Test
        @DisplayName("A text found only in the email of a member with a name matches nobody")
        void textOnlyInEmailOfNamedMember_returnsNoMatch() {
            // Arrange: one active member named Ada Lovelace whose email holds the word secret.
            givenActiveMembers(member("secret@example.com", "Ada", "Lovelace"));

            // Act: the picker searches for "secret" with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(null, orgId, "secret", 10);

            // Assert: nobody matches, because a member with a name is found by name only.
            assertThat(targets).isEmpty();
        }

        @Test
        @DisplayName("A member without a name is labelled and found by the email")
        void namelessMember_isLabelledAndMatchedByEmail() {
            // Arrange
            // One active member whose first name is blank and who has no last name.
            MemberRow nameless = member("nameless@example.com", " ", null);
            // The organization returns that member.
            givenActiveMembers(nameless);

            // Act: the picker searches for "NAMELESS@" with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(null, orgId, "NAMELESS@", 10);

            // Assert: the member is found and is labelled with the email.
            assertThat(targets).hasSize(1);
            assertThat(targets.get(0).id()).isEqualTo(nameless.getUserId());
            assertThat(targets.get(0).label()).isEqualTo("nameless@example.com");
        }

        @Test
        @DisplayName("A null or blank text matches every active member")
        void blankOrNullSearch_returnsEveryMember() {
            // Arrange: two active members, Ada and Grace.
            givenActiveMembers(member("a@example.com", "Ada", "Lovelace"), member("g@example.com", "Grace", "Hopper"));

            // Act: the picker searches once with no text and once with a blank text.
            List<MentionTargetSummary> withNull = provider.search(null, orgId, null, 10);
            List<MentionTargetSummary> withBlank = provider.search(null, orgId, "   ", 10);

            // Assert: both searches list both members in label order.
            assertThat(withNull).extracting(MentionTargetSummary::label).containsExactly("Ada Lovelace", "Grace Hopper");
            assertThat(withBlank).extracting(MentionTargetSummary::label).containsExactly("Ada Lovelace", "Grace Hopper");
        }

        @Test
        @DisplayName("Members with the same label come back ordered by id, whatever order they were read in")
        void equalLabels_areOrderedByLabelThenId() {
            // Arrange
            // Two ids, one lower than the other.
            UUID lowerId = UUID.fromString("00000000-0000-0000-0000-000000000001");
            UUID higherId = UUID.fromString("00000000-0000-0000-0000-000000000002");
            // Two members whose labels differ only in letter case, the higher id read first, and one member whose label sorts before both.
            givenActiveMembers(
                    new MemberRow(higherId, "one@example.com", "Sam", "Lee", "MEMBER"),
                    new MemberRow(lowerId, "two@example.com", "sam", "lee", "MEMBER"),
                    member("zed@example.com", "Aaron", "Zed"));

            // Act: the picker searches with no text and room for ten targets.
            List<MentionTargetSummary> targets = provider.search(null, orgId, null, 10);

            // Assert: the member with the first label comes first, then the two equal labels ordered by id.
            assertThat(targets).extracting(MentionTargetSummary::id).containsExactly(
                    targets.get(0).id(), lowerId, higherId);
            assertThat(targets.get(0).label()).isEqualTo("Aaron Zed");
        }

        @Test
        @DisplayName("More matches than the amount asked returns only the first amount of them")
        void moreMatchesThanAmount_returnsFirstAmountTargets() {
            // Arrange: three active members whose names all hold "test", read out of label order.
            givenActiveMembers(
                    member("c@example.com", "Cara", "Test"),
                    member("a@example.com", "Abe", "Test"),
                    member("b@example.com", "Bea", "Test"));

            // Act: the picker searches for "test" with room for two targets.
            List<MentionTargetSummary> targets = provider.search(null, orgId, "test", 2);

            // Assert: only the first two matches in label order come back.
            assertThat(targets).extracting(MentionTargetSummary::label).containsExactly("Abe Test", "Bea Test");
        }

        @Test
        @DisplayName("An amount below one returns nothing and reads no members")
        void amountZero_returnsEmptyWithoutReadingMembers() {
            // Arrange: nothing to prepare

            // Act: the picker searches with room for zero targets.
            List<MentionTargetSummary> targets = provider.search(null, orgId, "ada", 0);

            // Assert: nothing comes back and no members were read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(organizationMemberQueryService);
        }

        @Test
        @DisplayName("Every target is a user target without a path of its own")
        void anyTarget_hasTypeUserAndEmptyPath() {
            // Arrange
            // One active member, Ada Lovelace.
            MemberRow ada = member("ada@example.com", "Ada", "Lovelace");
            // The organization returns her.
            givenActiveMembers(ada);

            // Act: the picker searches with no text and room for five targets.
            List<MentionTargetSummary> targets = provider.search(null, orgId, null, 5);

            // Assert: the one target is a user target with an empty path and Ada's id.
            assertThat(targets).hasSize(1);
            assertThat(targets.get(0).type()).isEqualTo(MentionEntityType.USER);
            assertThat(targets.get(0).path()).isEmpty();
            assertThat(targets.get(0).id()).isEqualTo(ada.getUserId());
        }

        @Test
        @DisplayName("Members are read for the given organization only, as of the current instant")
        void readsMembers_ofTheGivenOrganizationAtTheClockInstant() {
            // Arrange: one active member in the organization.
            givenActiveMembers(member("ada@example.com", "Ada", "Lovelace"));

            // Act: the picker searches for "ada" with room for five targets.
            provider.search(null, orgId, "ada", 5);

            // Assert: the members were read for that organization at the fixed clock instant.
            verify(organizationMemberQueryService).listActiveMemberKindSummaries(orgId, Instant.now(clock));
        }

        @Test
        @DisplayName("No log line carries the search text, a name or an email")
        void logLines_neverCarryTheSearchTextNamesOrEmails() {
            // Arrange: one active member whose name and email are known.
            givenActiveMembers(member("zorba.quill@example.com", "Zorba", "Quill"));

            // Act: the picker searches for "zorb" with room for five targets.
            provider.search(null, orgId, "zorb", 5);

            // Assert: the logging service was called, and the checks below read every value it received.
            // Every value passed to the logger is collected, lowercased.
            List<String> loggedValues = new ArrayList<>();
            for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    loggedValues.add(String.valueOf(argument).toLowerCase());
                }
            }
            // Something was logged, and no value holds the text, the name or the email.
            assertThat(loggedValues).isNotEmpty();
            for (String loggedValue : loggedValues) {
                assertThat(loggedValue).doesNotContain("zorb", "quill", "example.com");
            }
        }
    }

    @Nested
    @DisplayName("resolve mentioned users")
    class ResolveReadable {

        @Test
        @DisplayName("Ids of active members resolve to a target with their label and an empty path")
        void activeMemberIds_resolveWithLabelAndEmptyPath() {
            // Arrange
            // Three active members: Ada, Grace and Alan.
            MemberRow ada = member("ada@example.com", "Ada", "Lovelace");
            MemberRow grace = member("grace@example.com", "Grace", "Hopper");
            MemberRow alan = member("alan@example.com", "Alan", "Turing");
            // The organization returns all three.
            givenActiveMembers(ada, grace, alan);

            // Act: the ids of Ada and Grace are resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(
                    null, orgId, List.of(ada.getUserId(), grace.getUserId()));

            // Assert: only Ada and Grace resolve, Ada with her label and an empty path, Grace with her label.
            assertThat(targets).containsOnlyKeys(ada.getUserId(), grace.getUserId());
            assertThat(targets.get(ada.getUserId()))
                    .isEqualTo(new MentionTargetSummary(MentionEntityType.USER, ada.getUserId(), "Ada Lovelace", ""));
            assertThat(targets.get(grace.getUserId()).label()).isEqualTo("Grace Hopper");
        }

        @Test
        @DisplayName("An id the organization does not return, as another organization's or an inactive user, is absent")
        void idNotAmongActiveMembers_isAbsent() {
            // Arrange
            // One active member, Ada, and the id of a user outside the organization.
            MemberRow ada = member("ada@example.com", "Ada", "Lovelace");
            UUID outsiderId = UUID.randomUUID();
            // The organization returns only Ada.
            givenActiveMembers(ada);

            // Act: the ids of Ada and of the outsider are resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(
                    null, orgId, List.of(ada.getUserId(), outsiderId));

            // Assert: only Ada resolves and the outsider is absent.
            assertThat(targets).containsOnlyKeys(ada.getUserId());
            assertThat(targets).doesNotContainKey(outsiderId);
        }

        @Test
        @DisplayName("No ids returns an empty map and reads no members")
        void emptyIds_returnsEmptyWithoutReadingMembers() {
            // Arrange: an empty list of ids.
            Collection<UUID> noIds = List.of();

            // Act: the empty list of ids is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(null, orgId, noIds);

            // Assert: nothing resolves and no members were read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(organizationMemberQueryService);
        }
    }

    @Nested
    @DisplayName("filter the readers of a mention")
    class FilterReaders {

        @Test
        @DisplayName("When the mentioned user is an active member, only the active members among the users are readers")
        void entityIsActiveMember_keepsOnlyActiveMembersAmongUsers() {
            // Arrange
            // The mentioned user and two other users are all active members.
            MemberRow mentioned = member("m@example.com", "Mia", "Mentioned");
            MemberRow first = member("f@example.com", "Finn", "First");
            MemberRow second = member("s@example.com", "Sue", "Second");
            // The organization returns them with the second user first.
            givenActiveMembers(second, mentioned, first);

            // Act: the readers are filtered from the first and second users.
            Set<UUID> readers = provider.filterReaders(
                    orgId, mentioned.getUserId(), List.of(first.getUserId(), second.getUserId()));

            // Assert: both users are readers, in the order they were asked for.
            assertThat(readers).containsExactly(first.getUserId(), second.getUserId());
        }

        @Test
        @DisplayName("A user who is not an active member of the organization is not a reader")
        void userOutsideActiveMembers_isNotAReader() {
            // Arrange
            // The mentioned user and one reader are active members, and a third user is not.
            MemberRow mentioned = member("m@example.com", "Mia", "Mentioned");
            MemberRow reader = member("r@example.com", "Rae", "Reader");
            UUID outsiderId = UUID.randomUUID();
            // The organization returns only the two active members.
            givenActiveMembers(mentioned, reader);

            // Act: the readers are filtered from the reader and the outsider.
            Set<UUID> readers = provider.filterReaders(
                    orgId, mentioned.getUserId(), List.of(reader.getUserId(), outsiderId));

            // Assert: only the reader remains.
            assertThat(readers).containsExactly(reader.getUserId());
        }

        @Test
        @DisplayName("When the mentioned user is no active member, nobody may read the mention")
        void entityNotActiveMember_returnsEmpty() {
            // Arrange
            // One active member, who is not the mentioned user.
            MemberRow reader = member("r@example.com", "Rae", "Reader");
            // The organization returns only that member.
            givenActiveMembers(reader);

            // Act: the readers are filtered for a mentioned user who is no active member.
            Set<UUID> readers = provider.filterReaders(orgId, UUID.randomUUID(), List.of(reader.getUserId()));

            // Assert: nobody may read the mention.
            assertThat(readers).isEmpty();
        }

        @Test
        @DisplayName("No users to check returns an empty set and reads no members")
        void emptyUserIds_returnsEmptyWithoutReadingMembers() {
            // Arrange: an empty list of users.
            Collection<UUID> noUsers = List.of();

            // Act: the readers are filtered from the empty list of users.
            Set<UUID> readers = provider.filterReaders(orgId, UUID.randomUUID(), noUsers);

            // Assert: no readers come back and no members were read.
            assertThat(readers).isEmpty();
            verifyNoInteractions(organizationMemberQueryService);
        }
    }

    private void givenActiveMembers(MemberRow... members) {
        when(organizationMemberQueryService.listActiveMemberKindSummaries(orgId, NOW))
                .thenReturn(List.<OrganizationMemberKindSummaryProjection>of(members));
    }

    private MemberRow member(String email, String firstName, String lastName) {
        return new MemberRow(UUID.randomUUID(), email, firstName, lastName, "MEMBER");
    }

    private record MemberRow(UUID getUserId, String getEmail, String getFirstName, String getLastName,
                             String getRole, String getKind, String getAgentRole, String getAgentFlow,
                             String getAgentProvider) implements OrganizationMemberKindSummaryProjection {

        private MemberRow(UUID userId, String email, String firstName, String lastName, String role) {
            this(userId, email, firstName, lastName, role, "HUMAN", null, null, null);
        }
    }
}
