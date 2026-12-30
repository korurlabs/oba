package com.korur.oba.apps.otak.fact.mapper;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.dto.request.FactCreateRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactListResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactPersonResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionListResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionPublicResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Tests that a version of a fact, and a fact with its versions, are mapped without a changed or a lost value. The
 * one exception is the response for public content, which leaves the source out on purpose.
 *
 * Bigger picture:
 * People approve the text and see the answer as mapped here, and the service alone decides number and status. An
 * administrator reads the history of a fact in the order of its versions, so mapping must keep that order. The source
 * of a public fact can still be internal, so it must not reach public content. Every member reads the list, so the
 * people in it are never named by their email address.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
@ExtendWith(MockitoExtension.class)
class FactMapperUnitTest {

    private static final LocalDate END_DATE = LocalDate.of(2027, 12, 31);
    private static final ObjectMapper JSON = new ObjectMapper();

    @Mock private UserQueryService userQueryService;
    @Mock private LoggingService loggingService;

    private FactMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new FactMapper(userQueryService, loggingService);
    }

    @Nested
    @DisplayName("Building a version from a request")
    class ToEntity {

        @Test
        @DisplayName("A version holds the values as sent, and leaves what the service decides unset")
        void request_isCopiedAsSentAndTheRestStaysUnset() {
            // Arrange: the text and the source have spaces around them, which must survive.
            UUID organizationId = UUID.randomUUID();
            UUID ownerUserId = UUID.randomUUID();
            FactCreateRequest request = new FactCreateRequest("SAMPLE-KEY", " Sample text ", " Sample source ",
                    END_DATE, FactVisibility.PUBLIC, ownerUserId);

            // Act: the request becomes a version.
            FactVersion version = mapper.toEntity(organizationId, request);

            // Assert: every value is the one sent.
            assertThat(version.getOrganizationId()).isEqualTo(organizationId);
            assertThat(version.getText()).isEqualTo(" Sample text ");
            assertThat(version.getSource()).isEqualTo(" Sample source ");
            assertThat(version.getEndDate()).isEqualTo(END_DATE);
            assertThat(version.getVisibility()).isEqualTo(FactVisibility.PUBLIC);
            assertThat(version.getOwnerUserId()).isEqualTo(ownerUserId);
            // The fact, number, status and proposer are not the mapper's to choose.
            assertThat(version.getFact()).isNull();
            assertThat(version.getVersionNumber()).isZero();
            assertThat(version.getStatus()).isNull();
            assertThat(version.getProposedByUserId()).isNull();
        }
    }

    @Nested
    @DisplayName("Answering with a version")
    class ToVersionResponse {

        @Test
        @DisplayName("The answer holds every value of the version and the key of its fact")
        void version_isCopiedWithTheKeyOfItsFact() {
            // Arrange: a stored version; its number differs from the counter of its fact.
            UUID versionId = UUID.randomUUID();
            Instant createdAt = Instant.parse("2026-12-27T09:00:00Z");
            Fact fact = Fact.builder().id(UUID.randomUUID()).key("SAMPLE-KEY").latestVersionNumber(3).build();
            FactVersion version = FactVersion.builder().id(versionId).fact(fact).versionNumber(2).text("Sample text")
                    .source("Sample source").endDate(END_DATE).visibility(FactVisibility.INTERNAL)
                    .status(FactStatus.APPROVED).createdAt(createdAt).build();

            // Act: the version becomes an answer.
            FactVersionResponse response = mapper.toVersionResponse(version);

            // Assert: all nine fields match.
            assertThat(response).isEqualTo(new FactVersionResponse(versionId, "SAMPLE-KEY", 2, "Sample text",
                    "Sample source", END_DATE, FactVisibility.INTERNAL, FactStatus.APPROVED, createdAt));
        }
    }

    @Nested
    @DisplayName("Answering with a version for public content")
    class ToVersionPublicResponse {

        @Test
        @DisplayName("The answer holds every value of the version except its source, and the key of its fact")
        void version_isCopiedWithTheKeyOfItsFact() {
            // Arrange: a stored public version that has a source.
            UUID versionId = UUID.randomUUID();
            Instant createdAt = Instant.parse("2026-12-27T09:00:00Z");
            FactVersion version = aPublicVersionWithSource(versionId, createdAt);

            // Act: the version becomes an answer for public content.
            FactVersionPublicResponse response = mapper.toVersionPublicResponse(version);

            // Assert: all eight fields match.
            assertThat(response).isEqualTo(new FactVersionPublicResponse(versionId, "SAMPLE-KEY", 2, "Sample text",
                    END_DATE, FactVisibility.PUBLIC, FactStatus.APPROVED, createdAt));
        }

        @Test
        @DisplayName("The source of a version is nowhere in the JSON for public content")
        void versionWithSource_isWrittenWithoutIt() {
            // Arrange: a stored public version that has a source.
            FactVersion version = aPublicVersionWithSource(UUID.randomUUID(), Instant.parse("2026-12-27T09:00:00Z"));

            // Act: the answer is written as the JSON a reader gets.
            String json = JSON.writeValueAsString(mapper.toVersionPublicResponse(version));

            // Assert: the text is there, but neither the key nor the value of the source.
            assertThat(json).contains("Sample text").doesNotContain("\"source\"", "Sample source");
        }

        // The number of the version differs from the counter of its fact, so a mix-up of the two shows.
        private FactVersion aPublicVersionWithSource(UUID versionId, Instant createdAt) {
            Fact fact = Fact.builder().id(UUID.randomUUID()).key("SAMPLE-KEY").latestVersionNumber(3).build();
            return FactVersion.builder().id(versionId).fact(fact).versionNumber(2).text("Sample text")
                    .source("Sample source").endDate(END_DATE).visibility(FactVisibility.PUBLIC)
                    .status(FactStatus.APPROVED).createdAt(createdAt).build();
        }
    }

    @Nested
    @DisplayName("Listing facts with their versions and the people behind them")
    class ToListResponses {

        private final UUID organizationId = UUID.randomUUID();
        private final Fact fact = Fact.builder().id(UUID.randomUUID()).key("SAMPLE-KEY-A").latestVersionNumber(2)
                .build();

        @Test
        @DisplayName("The answer holds every value of the fact, of its version and of the four people behind it")
        void retiredVersion_isCopiedWithItsPeopleAndMoments() {
            // Arrange
            // A version that four different people looked after, proposed, approved and retired.
            User owner = aUser("Sample", "Owner", UserKind.HUMAN);
            User proposer = aUser("Sample", "Proposer", UserKind.HUMAN);
            User approver = aUser("Sample", "Approver", UserKind.HUMAN);
            User retirer = aUser("Sample", "Retirer", UserKind.HUMAN);
            Instant createdAt = Instant.parse("2026-12-27T09:00:00Z");
            Instant approvedAt = Instant.parse("2026-12-28T09:00:00Z");
            Instant retiredAt = Instant.parse("2026-12-29T09:00:00Z");
            FactVersion version = aVersion(fact, 2).ownerUserId(owner.getId()).proposedByUserId(proposer.getId())
                    .approvedByUserId(approver.getId()).approvedAt(approvedAt).retiredByUserId(retirer.getId())
                    .retiredAt(retiredAt).status(FactStatus.RETIRED).createdAt(createdAt).build();
            theLookupFinds(owner, proposer, approver, retirer);

            // Act: the page becomes the list.
            List<FactListResponse> factList = mapper.toListResponses(organizationId, List.of(fact),
                    Map.of(fact.getId(), List.of(version)));

            // Assert: every field of the fact and of the version matches.
            FactVersionListResponse versionAnswer = new FactVersionListResponse(version.getId(), "SAMPLE-KEY-A", 2,
                    "Sample text", "Sample source", END_DATE, FactVisibility.INTERNAL, FactStatus.RETIRED, createdAt,
                    aPerson(owner, "Sample Owner"), aPerson(proposer, "Sample Proposer"),
                    aPerson(approver, "Sample Approver"), approvedAt, aPerson(retirer, "Sample Retirer"), retiredAt);
            assertThat(factList).containsExactly(
                    new FactListResponse(fact.getId(), "SAMPLE-KEY-A", List.of(versionAnswer)));
        }

        @Test
        @DisplayName("Facts keep the order of the page, and each keeps its own versions in their order")
        void severalFacts_keepTheOrderOfFactsAndVersions() {
            // Arrange: two facts, the first of them with two versions given newest first.
            Fact secondFact = Fact.builder().id(UUID.randomUUID()).key("SAMPLE-KEY-B").latestVersionNumber(1).build();
            FactVersion newer = aVersion(fact, 2).build();
            FactVersion older = aVersion(fact, 1).build();
            FactVersion other = aVersion(secondFact, 1).build();

            // Act: the page becomes the list.
            List<FactListResponse> factList = mapper.toListResponses(organizationId, List.of(fact, secondFact),
                    Map.of(secondFact.getId(), List.of(other), fact.getId(), List.of(newer, older)));

            // Assert: the order of facts and of versions is kept.
            assertThat(factList).extracting(FactListResponse::key).containsExactly("SAMPLE-KEY-A", "SAMPLE-KEY-B");
            assertThat(factList.get(0).versions()).extracting(FactVersionListResponse::id)
                    .containsExactly(newer.getId(), older.getId());
            assertThat(factList.get(1).versions()).extracting(FactVersionListResponse::id)
                    .containsExactly(other.getId());
        }

        @Test
        @DisplayName("The people of a page are asked for once, each of them once")
        void repeatedPeople_areLookedUpOnceEach() {
            // Arrange: the same two people stand behind the versions of two facts.
            UUID firstPersonId = UUID.randomUUID();
            UUID secondPersonId = UUID.randomUUID();
            Fact secondFact = Fact.builder().id(UUID.randomUUID()).key("SAMPLE-KEY-B").latestVersionNumber(1).build();
            FactVersion version = aVersion(fact, 1).ownerUserId(firstPersonId).proposedByUserId(firstPersonId)
                    .approvedByUserId(secondPersonId).build();
            FactVersion otherVersion = aVersion(secondFact, 1).ownerUserId(secondPersonId)
                    .proposedByUserId(firstPersonId).build();

            // Act: the page becomes the list.
            mapper.toListResponses(organizationId, List.of(fact, secondFact),
                    Map.of(fact.getId(), List.of(version), secondFact.getId(), List.of(otherVersion)));

            // Assert: one lookup within the organization, for the two ids.
            verify(userQueryService).getUserEntitiesByIdsIncludingDeleted(organizationId,
                    Set.of(firstPersonId, secondPersonId));
            verifyNoMoreInteractions(userQueryService);
        }

        @Test
        @DisplayName("An agent is marked as one")
        void agentProposer_isMarkedAsAnAgent() {
            // Arrange: an agent proposed the version.
            User agent = aUser("Sample agent", null, UserKind.AGENT);
            FactVersion version = aVersion(fact, 1).proposedByUserId(agent.getId()).build();
            theLookupFinds(agent);

            // Act: the version is listed.
            FactVersionListResponse answer = theListedVersion(version);

            // Assert: the proposer has the name and the kind of the agent.
            assertThat(answer.proposedBy()).isEqualTo(
                    new FactPersonResponse(agent.getId(), "Sample agent", UserKind.AGENT));
        }

        @Test
        @DisplayName("A version whose user ids were cleared names nobody")
        void clearedUserId_givesNoPerson() {
            // Arrange: the users of the version were removed from the database, which clears their ids.
            FactVersion version = aVersion(fact, 1).build();

            // Act: the version is listed.
            FactVersionListResponse answer = theListedVersion(version);

            // Assert: there is no person at all.
            assertThat(answer.owner()).isNull();
            assertThat(answer.proposedBy()).isNull();
            assertThat(answer.approvedBy()).isNull();
            assertThat(answer.retiredBy()).isNull();
        }

        @Test
        @DisplayName("An id without a user is kept, without a name or a kind")
        void unknownUserId_keepsTheIdOnly() {
            // Arrange: the lookup finds nobody for the proposer.
            UUID unknownId = UUID.randomUUID();
            FactVersion version = aVersion(fact, 1).proposedByUserId(unknownId).build();

            // Act: the version is listed.
            FactVersionListResponse answer = theListedVersion(version);

            // Assert: the answer still shows that somebody proposed it.
            assertThat(answer.proposedBy()).isEqualTo(new FactPersonResponse(unknownId, null, null));
        }

        @Test
        @DisplayName("A user without a name has none, and the email address is not shown instead")
        void userWithoutName_hasNoNameAndNoEmail() {
            // Arrange: one user has a blank name, and another one no profile at all.
            User blankName = aUser(" ", null, UserKind.HUMAN);
            User noProfile = aUser(null, null, UserKind.HUMAN);
            noProfile.setProfile(null);
            FactVersion version = aVersion(fact, 1).ownerUserId(blankName.getId()).proposedByUserId(noProfile.getId())
                    .build();
            theLookupFinds(blankName, noProfile);

            // Act: the version is listed.
            FactVersionListResponse answer = theListedVersion(version);

            // Assert: both keep their id and kind, and neither shows a name or an address.
            assertThat(answer.owner()).isEqualTo(new FactPersonResponse(blankName.getId(), null, UserKind.HUMAN));
            assertThat(answer.proposedBy()).isEqualTo(
                    new FactPersonResponse(noProfile.getId(), null, UserKind.HUMAN));
        }

        @Test
        @DisplayName("A page without facts is an empty list and asks for no people")
        void pageWithoutFacts_asksForNobody() {
            // Act: an empty page becomes the list.
            List<FactListResponse> factList = mapper.toListResponses(organizationId, List.of(), Map.of());

            // Assert: the list is empty and no user was read.
            assertThat(factList).isEmpty();
            verifyNoInteractions(userQueryService);
        }

        @Test
        @DisplayName("A fact without versions is answered with an empty list, not a missing one")
        void factWithoutVersions_hasAnEmptyList() {
            // Act: a fact without an entry for its versions is listed.
            List<FactListResponse> factList = mapper.toListResponses(organizationId, List.of(fact), Map.of());

            // Assert: the fact is there, its list of versions is empty and no user was read.
            assertThat(factList).containsExactly(new FactListResponse(fact.getId(), "SAMPLE-KEY-A", List.of()));
            verifyNoInteractions(userQueryService);
        }

        // A version of the fact that names nobody yet.
        private FactVersion.FactVersionBuilder<?, ?> aVersion(Fact versionedFact, int versionNumber) {
            return FactVersion.builder().id(UUID.randomUUID()).fact(versionedFact).versionNumber(versionNumber)
                    .text("Sample text").source("Sample source").endDate(END_DATE)
                    .visibility(FactVisibility.INTERNAL).status(FactStatus.PROPOSED);
        }

        private User aUser(String firstName, String lastName, UserKind kind) {
            return User.builder().id(UUID.randomUUID()).email("sample@example.invalid").kind(kind)
                    .profile(UserProfile.builder().firstName(firstName).lastName(lastName).build()).build();
        }

        private FactPersonResponse aPerson(User user, String name) {
            return new FactPersonResponse(user.getId(), name, user.getKind());
        }

        // The lookup returns these users, in whatever order the database gives them.
        private void theLookupFinds(User... users) {
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(users));
        }

        private FactVersionListResponse theListedVersion(FactVersion version) {
            return mapper.toListResponses(organizationId, List.of(fact), Map.of(fact.getId(), List.of(version)))
                    .get(0).versions().get(0);
        }
    }
}
