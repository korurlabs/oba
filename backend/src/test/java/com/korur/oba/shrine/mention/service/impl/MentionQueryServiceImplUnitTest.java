package com.korur.oba.shrine.mention.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.dto.internal.MentionRow;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.dto.request.MentionKeyRequest;
import com.korur.oba.shrine.mention.dto.request.MentionResolveRequest;
import com.korur.oba.shrine.mention.dto.request.MentionTargetQueryRequest;
import com.korur.oba.shrine.mention.dto.request.MentionedInQueryRequest;
import com.korur.oba.shrine.mention.dto.response.MentionSourceResponse;
import com.korur.oba.shrine.mention.dto.response.MentionTargetResponse;
import com.korur.oba.shrine.mention.entity.EntityMention;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.exception.ExceptionDomainMentionError;
import com.korur.oba.shrine.mention.helper.MentionProviderRegistry;
import com.korur.oba.shrine.mention.mapper.EntityMentionMapper;
import com.korur.oba.shrine.mention.provider.MentionProvider;
import com.korur.oba.shrine.mention.repository.EntityMentionRepository;
import com.korur.oba.shrine.mention.validator.MentionValidator;

/**
 * Purpose:
 * Pins that the mentioned-in list shows only sources the caller may read, newest first, and refuses an
 * unreadable target before any mention row is read. Pins too that resolving mentioned items to their names
 * answers only the items the caller may read, in the order asked, and leaves out the rest without a hint. Pins
 * too that searching for items to mention asks only the types asked for in apps open to the caller, and that
 * the stored mentions of several sources are handed out per source.
 *
 * Bigger picture:
 * Readability is decided by app access and the provider of each type, scoped to the caller's organization, so
 * an object of another organization or a deleted object never shows in any answer.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Listing where an object is mentioned, resolving mentioned items and searching for items to mention")
class MentionQueryServiceImplUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The object whose mentions are listed.
    private final UUID targetId = UUID.randomUUID();

    // Answers which mention rows exist.
    @Mock
    private EntityMentionRepository entityMentionRepository;

    // Must stay untouched for a type that belongs to no app.
    @Mock
    private AppAccessQueryService appAccessQueryService;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The user provider, whose readable set the tests change.
    private TestMentionProvider provider;

    // Serves the compliance policy type, which belongs to an app; it must stay unasked for a closed app.
    private TestMentionProvider compliancePolicyProvider;

    // The acting user.
    private User user;

    // The service under test.
    private MentionQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        user = User.builder().build();
        provider = new TestMentionProvider(MentionEntityType.USER);
        provider.makeReadable(organizationId, targetId);
        compliancePolicyProvider = new TestMentionProvider(MentionEntityType.COMPLIANCE_POLICY);
        MentionProviderRegistry registry = new MentionProviderRegistry(
                withSilentProvidersForOtherTypes(provider, compliancePolicyProvider), loggingService);
        MentionValidator validator = new MentionValidator(registry, appAccessQueryService, loggingService);
        EntityMentionMapper mapper = new EntityMentionMapper(loggingService);
        service = new MentionQueryServiceImpl(entityMentionRepository, validator, registry,
                appAccessQueryService, mapper, loggingService);
    }

    @Nested
    @DisplayName("Listing the sources of a target")
    class ListMentionedIn {

        @Test
        @DisplayName("Readable sources come newest first, each with the time it was mentioned")
        void readableSources_returnedNewestFirstWithMentionedAt() {
            // Arrange
            UUID newerSource = UUID.randomUUID();
            UUID olderSource = UUID.randomUUID();
            Instant newerAt = Instant.parse("2026-12-20T10:00:00Z");
            Instant olderAt = Instant.parse("2026-12-19T10:00:00Z");
            provider.makeReadable(organizationId, newerSource);
            provider.makeReadable(organizationId, olderSource);
            givenRows(aMention(newerSource, newerAt), aMention(olderSource, olderAt));

            // Act
            List<MentionSourceResponse> result = service.listMentionedIn(organizationId, user, aRequest());

            // Assert
            assertThat(result).hasSize(2);
            assertThat(result.get(0).source().id()).isEqualTo(newerSource);
            assertThat(result.get(0).mentionedAt()).isEqualTo(newerAt);
            assertThat(result.get(1).source().id()).isEqualTo(olderSource);
            assertThat(result.get(1).mentionedAt()).isEqualTo(olderAt);
        }

        @Test
        @DisplayName("A source the caller may not read is left out")
        void unreadableSource_isOmitted() {
            // Arrange
            UUID readableSource = UUID.randomUUID();
            UUID hiddenSource = UUID.randomUUID();
            provider.makeReadable(organizationId, readableSource);
            givenRows(aMention(hiddenSource, Instant.parse("2026-12-20T10:00:00Z")),
                    aMention(readableSource, Instant.parse("2026-12-19T10:00:00Z")));

            // Act
            List<MentionSourceResponse> result = service.listMentionedIn(organizationId, user, aRequest());

            // Assert
            assertThat(result).hasSize(1);
            assertThat(result.get(0).source().id()).isEqualTo(readableSource);
        }

        @Test
        @DisplayName("A soft-deleted source is left out and listed again with the same rows after a restore")
        void softDeletedSource_omittedThenListedAfterRestore() {
            // Arrange
            UUID source = UUID.randomUUID();
            provider.makeReadable(organizationId, source);
            givenRows(aMention(source, Instant.parse("2026-12-20T10:00:00Z")));

            // Act
            provider.makeUnreadable(organizationId, source);
            List<MentionSourceResponse> whileDeleted = service.listMentionedIn(organizationId, user, aRequest());
            provider.makeReadable(organizationId, source);
            List<MentionSourceResponse> afterRestore = service.listMentionedIn(organizationId, user, aRequest());

            // Assert
            assertThat(whileDeleted).isEmpty();
            assertThat(afterRestore).hasSize(1);
            assertThat(afterRestore.get(0).source().id()).isEqualTo(source);
            assertThat(afterRestore.get(0).mentionedAt()).isEqualTo(Instant.parse("2026-12-20T10:00:00Z"));
        }

        @Test
        @DisplayName("All source ids of a type are resolved in one provider call")
        void severalSources_oneProviderCallPerType() {
            // Arrange
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            UUID third = UUID.randomUUID();
            provider.makeReadable(organizationId, first);
            provider.makeReadable(organizationId, second);
            provider.makeReadable(organizationId, third);
            givenRows(aMention(first, Instant.parse("2026-12-20T10:00:00Z")),
                    aMention(second, Instant.parse("2026-12-19T10:00:00Z")),
                    aMention(first, Instant.parse("2026-12-18T10:00:00Z")),
                    aMention(third, Instant.parse("2026-12-17T10:00:00Z")));

            // Act
            List<MentionSourceResponse> result = service.listMentionedIn(organizationId, user, aRequest());

            // Assert
            assertThat(result).hasSize(4);
            // One call checks the target and one resolves every source.
            assertThat(provider.recordedIds).hasSize(2);
            assertThat(provider.recordedIds.get(1)).containsExactlyInAnyOrder(first, second, third);
            assertThat(compliancePolicyProvider.recordedIds).isEmpty();
        }

        @Test
        @DisplayName("A target without mentions gives an empty list and asks no provider about sources")
        void noRows_returnsEmptyList() {
            // Arrange
            givenRows();

            // Act
            List<MentionSourceResponse> result = service.listMentionedIn(organizationId, user, aRequest());

            // Assert
            assertThat(result).isEmpty();
            // Only the target check reached the provider.
            assertThat(provider.recordedIds).hasSize(1);
            assertThat(compliancePolicyProvider.recordedIds).isEmpty();
        }

        @Test
        @DisplayName("An unreadable target is refused as not found and no mention row is read")
        void unreadableTarget_throwsNotFoundAndSkipsRepository() {
            // Arrange
            provider.makeUnreadable(organizationId, targetId);

            // Act and assert
            assertThatThrownBy(() -> service.listMentionedIn(organizationId, user, aRequest()))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(thrown -> assertThat(((NotFoundException) thrown).getErrorCode())
                            .isEqualTo(ExceptionDomainMentionError.NOT_MENTION_TARGET_FOUND.getCode()));
            verifyNoInteractions(entityMentionRepository);
        }

        @Test
        @DisplayName("The rows are read for the caller's organization and target, bounded by the row limit")
        void request_asksRepositoryWithOrganizationTargetAndLimit() {
            // Arrange
            givenRows();

            // Act
            service.listMentionedIn(organizationId, user, aRequest());

            // Assert
            verify(entityMentionRepository)
                    .findByOrganizationIdAndTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(
                            eq(organizationId), eq(MentionEntityType.USER), eq(targetId),
                            eq(Limit.of(MentionConstant.MENTIONED_IN_MAX_ROWS)));
        }

        @Test
        @DisplayName("Every provider call, for the target and for the sources, gets the caller's organization")
        void providerCalls_receiveCallerOrganization() {
            // Arrange
            UUID source = UUID.randomUUID();
            provider.makeReadable(organizationId, source);
            givenRows(aMention(source, Instant.parse("2026-12-20T10:00:00Z")));

            // Act
            service.listMentionedIn(organizationId, user, aRequest());

            // Assert
            assertThat(provider.recordedOrganizations).hasSize(2);
            assertThat(provider.recordedOrganizations).containsOnly(organizationId);
            assertThat(compliancePolicyProvider.recordedIds).isEmpty();
        }

        @Test
        @DisplayName("A row whose source the provider does not know in the caller's organization is left out")
        void sourceOfAnotherOrganization_isOmitted() {
            // Arrange
            UUID foreignSource = UUID.randomUUID();
            UUID ownSource = UUID.randomUUID();
            UUID otherOrganization = UUID.randomUUID();
            provider.makeReadable(otherOrganization, foreignSource);
            provider.makeReadable(organizationId, ownSource);
            givenRows(aMention(foreignSource, Instant.parse("2026-12-20T10:00:00Z")),
                    aMention(ownSource, Instant.parse("2026-12-19T10:00:00Z")));

            // Act
            List<MentionSourceResponse> result = service.listMentionedIn(organizationId, user, aRequest());

            // Assert
            assertThat(result).hasSize(1);
            assertThat(result.get(0).source().id()).isEqualTo(ownSource);
        }

        @Test
        @DisplayName("Sources in an app closed to the caller are left out and their provider is never asked")
        void sourcesInClosedApp_omittedWithoutAskingTheirProvider() {
            // Arrange
            UUID policySource = UUID.randomUUID();
            UUID userSource = UUID.randomUUID();
            provider.makeReadable(organizationId, userSource);
            when(appAccessQueryService.hasAppAccess(organizationId, user.getId(), App.KAZAN)).thenReturn(false);
            givenRows(
                    aMention(MentionEntityType.COMPLIANCE_POLICY, policySource, Instant.parse("2026-12-20T10:00:00Z")),
                    aMention(userSource, Instant.parse("2026-12-19T10:00:00Z")));

            // Act
            List<MentionSourceResponse> result = service.listMentionedIn(organizationId, user, aRequest());

            // Assert
            assertThat(result).hasSize(1);
            assertThat(result.get(0).source().id()).isEqualTo(userSource);
            verify(appAccessQueryService).hasAppAccess(organizationId, user.getId(), App.KAZAN);
            assertThat(compliancePolicyProvider.recordedIds).isEmpty();
        }
    }

    @Nested
    @DisplayName("Resolving mentioned items to their names")
    class ResolveMentions {

        @Test
        @DisplayName("Of a readable and an unreadable item, only the readable one is returned")
        void unreadableItem_isLeftOut() {
            // Arrange
            // The caller may read one of two users.
            UUID readableUser = UUID.randomUUID();
            UUID hiddenUser = UUID.randomUUID();
            provider.makeReadable(organizationId, readableUser);

            // Act: the caller asks for the items.
            List<MentionTargetResponse> resolvedItems = service.resolveMentions(organizationId, user,
                    aResolveRequest(aUserItem(hiddenUser), aUserItem(readableUser)));

            // Assert: only the readable user is answered, with its label.
            assertThat(resolvedItems).extracting(MentionTargetResponse::id).containsExactly(readableUser);
            assertThat(resolvedItems.get(0).label()).isEqualTo("Label " + readableUser);
        }

        @Test
        @DisplayName("An unknown item and an unreadable item give the same answer, so neither reveals that it exists")
        void unknownAndUnreadableItem_giveEqualAnswers() {
            // Arrange
            // The caller may read one user, and lost the right to read a second one.
            UUID readableUser = UUID.randomUUID();
            UUID hiddenUser = UUID.randomUUID();
            provider.makeReadable(organizationId, readableUser);
            provider.makeReadable(organizationId, hiddenUser);
            provider.makeUnreadable(organizationId, hiddenUser);
            // No user has the third id.
            UUID unknownUser = UUID.randomUUID();

            // Act: the caller asks for the readable user beside the unknown one, then beside the unreadable one.
            List<MentionTargetResponse> besideUnknown = service.resolveMentions(organizationId, user,
                    aResolveRequest(aUserItem(readableUser), aUserItem(unknownUser)));
            List<MentionTargetResponse> besideUnreadable = service.resolveMentions(organizationId, user,
                    aResolveRequest(aUserItem(readableUser), aUserItem(hiddenUser)));

            // Assert: both answers hold the readable user only and are equal in every field.
            assertThat(besideUnknown).extracting(MentionTargetResponse::id).containsExactly(readableUser);
            assertThat(besideUnreadable).isEqualTo(besideUnknown);
        }

        @Test
        @DisplayName("An item of another organization is left out, and only the caller's organization is asked about")
        void itemOfAnotherOrganization_isLeftOut() {
            // Arrange
            // The user is readable in another organization, not in the caller's.
            UUID foreignUser = UUID.randomUUID();
            UUID otherOrganization = UUID.randomUUID();
            provider.makeReadable(otherOrganization, foreignUser);

            // Act: the caller asks for the item.
            List<MentionTargetResponse> resolvedItems = service.resolveMentions(organizationId, user,
                    aResolveRequest(aUserItem(foreignUser)));

            // Assert: nothing is answered, and only the caller's organization was asked about.
            assertThat(resolvedItems).isEmpty();
            assertThat(provider.recordedOrganizations).containsExactly(organizationId);
        }

        @Test
        @DisplayName("An item in an app closed to the caller is left out and its provider is never asked")
        void itemInClosedApp_isLeftOutWithoutAskingItsProvider() {
            // Arrange
            // The provider would show the policy, so only the closed app can keep it out.
            UUID policy = UUID.randomUUID();
            UUID readableUser = UUID.randomUUID();
            compliancePolicyProvider.makeReadable(organizationId, policy);
            provider.makeReadable(organizationId, readableUser);
            // The app of the policies is closed to the caller.
            when(appAccessQueryService.hasAppAccess(organizationId, user.getId(), App.KAZAN)).thenReturn(false);

            // Act: the caller asks for the items.
            List<MentionTargetResponse> resolvedItems = service.resolveMentions(organizationId, user,
                    aResolveRequest(aPolicyItem(policy), aUserItem(readableUser)));

            // Assert: only the user is answered, and the policy provider was not asked.
            assertThat(resolvedItems).extracting(MentionTargetResponse::id).containsExactly(readableUser);
            assertThat(compliancePolicyProvider.recordedIds).isEmpty();
        }

        @Test
        @DisplayName("An item in an app open to the caller is returned with that app")
        void itemInOpenApp_isReturnedWithItsApp() {
            // Arrange
            // The caller may read the policy.
            UUID policy = UUID.randomUUID();
            compliancePolicyProvider.makeReadable(organizationId, policy);
            // The app of the policies is open to the caller.
            when(appAccessQueryService.hasAppAccess(organizationId, user.getId(), App.KAZAN)).thenReturn(true);

            // Act: the caller asks for the item.
            List<MentionTargetResponse> resolvedItems = service.resolveMentions(organizationId, user,
                    aResolveRequest(aPolicyItem(policy)));

            // Assert: the policy is answered as an item of its app.
            assertThat(resolvedItems).extracting(MentionTargetResponse::id).containsExactly(policy);
            assertThat(resolvedItems.get(0).type()).isEqualTo(MentionEntityType.COMPLIANCE_POLICY);
            assertThat(resolvedItems.get(0).app()).isEqualTo(App.KAZAN);
        }

        @Test
        @DisplayName("A user belongs to no app, so it is returned without one and app access is not asked")
        void userItem_isReturnedWithoutAppAndAppAccessIsNotAsked() {
            // Arrange
            // The caller may read the user.
            UUID readableUser = UUID.randomUUID();
            provider.makeReadable(organizationId, readableUser);

            // Act: the caller asks for the item.
            List<MentionTargetResponse> resolvedItems = service.resolveMentions(organizationId, user,
                    aResolveRequest(aUserItem(readableUser)));

            // Assert: the user is answered without an app, and no app was checked.
            assertThat(resolvedItems).extracting(MentionTargetResponse::id).containsExactly(readableUser);
            assertThat(resolvedItems.get(0).app()).isNull();
            verifyNoInteractions(appAccessQueryService);
        }

        @Test
        @DisplayName("Several items of two types cause one provider call per type, with every id of that type")
        void severalItemsOfTwoTypes_oneProviderCallPerType() {
            // Arrange
            // The caller asks about two users and two policies.
            UUID firstUser = UUID.randomUUID();
            UUID secondUser = UUID.randomUUID();
            UUID firstPolicy = UUID.randomUUID();
            UUID secondPolicy = UUID.randomUUID();
            // The app of the policies is open to the caller.
            when(appAccessQueryService.hasAppAccess(organizationId, user.getId(), App.KAZAN)).thenReturn(true);

            // Act: the caller asks for the items, the types mixed.
            service.resolveMentions(organizationId, user,
                    aResolveRequest(aUserItem(firstUser), aPolicyItem(firstPolicy), aUserItem(secondUser),
                            aPolicyItem(secondPolicy)));

            // Assert: each provider was asked once, with both of its ids.
            assertThat(provider.recordedIds).hasSize(1);
            assertThat(provider.recordedIds.get(0)).containsExactlyInAnyOrder(firstUser, secondUser);
            assertThat(compliancePolicyProvider.recordedIds).hasSize(1);
            assertThat(compliancePolicyProvider.recordedIds.get(0))
                    .containsExactlyInAnyOrder(firstPolicy, secondPolicy);
        }

        @Test
        @DisplayName("A repeated item is returned once at its first place, and its provider receives the id once")
        void repeatedItem_isReturnedOnceAtItsFirstPlace() {
            // Arrange
            // The caller may read both users.
            UUID repeatedUser = UUID.randomUUID();
            UUID otherUser = UUID.randomUUID();
            provider.makeReadable(organizationId, repeatedUser);
            provider.makeReadable(organizationId, otherUser);

            // Act: the caller asks for one user before and after the other.
            List<MentionTargetResponse> resolvedItems = service.resolveMentions(organizationId, user,
                    aResolveRequest(aUserItem(repeatedUser), aUserItem(otherUser), aUserItem(repeatedUser)));

            // Assert: the repeated user is answered once, before the other, and was looked up once.
            assertThat(resolvedItems).extracting(MentionTargetResponse::id).containsExactly(repeatedUser, otherUser);
            assertThat(provider.recordedIds).hasSize(1);
            assertThat(provider.recordedIds.get(0)).containsExactlyInAnyOrder(repeatedUser, otherUser);
        }

        @Test
        @DisplayName("Items of alternating types come back in the order asked")
        void alternatingTypes_keepRequestOrder() {
            // Arrange
            // The caller asks about two users and two policies.
            UUID firstUser = UUID.randomUUID();
            UUID secondUser = UUID.randomUUID();
            UUID firstPolicy = UUID.randomUUID();
            UUID secondPolicy = UUID.randomUUID();
            // The caller may read all four.
            provider.makeReadable(organizationId, firstUser);
            provider.makeReadable(organizationId, secondUser);
            compliancePolicyProvider.makeReadable(organizationId, firstPolicy);
            compliancePolicyProvider.makeReadable(organizationId, secondPolicy);
            // The app of the policies is open to the caller.
            when(appAccessQueryService.hasAppAccess(organizationId, user.getId(), App.KAZAN)).thenReturn(true);

            // Act: the caller asks for a policy and a user in turn.
            List<MentionTargetResponse> resolvedItems = service.resolveMentions(organizationId, user,
                    aResolveRequest(aPolicyItem(firstPolicy), aUserItem(firstUser), aPolicyItem(secondPolicy),
                            aUserItem(secondUser)));

            // Assert: the answer follows the request and is not grouped by type.
            assertThat(resolvedItems).extracting(MentionTargetResponse::id)
                    .containsExactly(firstPolicy, firstUser, secondPolicy, secondUser);
        }

        @Test
        @DisplayName("When no item is readable, the answer is an empty list")
        void noReadableItem_returnsEmptyList() {
            // Arrange
            // The caller may read neither user.
            UUID firstHiddenUser = UUID.randomUUID();
            UUID secondHiddenUser = UUID.randomUUID();

            // Act: the caller asks for the items.
            List<MentionTargetResponse> resolvedItems = service.resolveMentions(organizationId, user,
                    aResolveRequest(aUserItem(firstHiddenUser), aUserItem(secondHiddenUser)));

            // Assert: the answer is empty and no error is raised.
            assertThat(resolvedItems).isEmpty();
        }
    }

    @Nested
    @DisplayName("Searching for items to mention")
    class ListMentionTargets {

        // One recording provider per type, so a case sees which types were searched.
        private final Map<MentionEntityType, TestMentionProvider> providers = new EnumMap<>(MentionEntityType.class);

        // The service built over the recording providers.
        private MentionQueryServiceImpl searchService;

        @BeforeEach
        void setUpSearch() {
            for (MentionEntityType type : MentionEntityType.values()) {
                providers.put(type, new TestMentionProvider(type));
            }
            MentionProviderRegistry registry =
                    new MentionProviderRegistry(new ArrayList<>(providers.values()), loggingService);
            searchService = new MentionQueryServiceImpl(entityMentionRepository,
                    new MentionValidator(registry, appAccessQueryService, loggingService), registry,
                    appAccessQueryService, new EntityMentionMapper(loggingService), loggingService);
        }

        @Test
        @DisplayName("Results are grouped in the declared order of the types, whatever order they were asked in")
        void typesAskedInAnotherOrder_resultsFollowDeclaredOrder() {
            // Arrange
            // Every app is open, and the caller asks for three types in reverse order.
            givenEveryAppOpen();
            UUID member = givenMatch(MentionEntityType.USER, "Ada");
            UUID ticket = givenMatch(MentionEntityType.TICKET, "OBA-1 Ada");
            UUID page = givenMatch(MentionEntityType.KALKAN_PAGE, "Ada notes");

            // Act: the caller searches.
            List<MentionTargetResponse> targets = search(aSearch(MentionEntityType.KALKAN_PAGE,
                    MentionEntityType.TICKET, MentionEntityType.USER));

            // Assert: the answer follows the declared order.
            assertThat(targets).extracting(MentionTargetResponse::id).containsExactly(member, ticket, page);
        }

        @Test
        @DisplayName("Within a type the results keep the order of its provider, with label, app and path")
        void severalMatchesOfAType_keepProviderOrder() {
            // Arrange
            // The provider answers two tickets in the reverse of their label order.
            givenEveryAppOpen();
            UUID first = givenMatch(MentionEntityType.TICKET, "OBA-9 Zulu");
            UUID second = givenMatch(MentionEntityType.TICKET, "OBA-2 Alpha");

            // Act: the caller searches the tickets.
            List<MentionTargetResponse> targets = search(aSearch(MentionEntityType.TICKET));

            // Assert: both come as the provider ordered them.
            assertThat(targets).extracting(MentionTargetResponse::id).containsExactly(first, second);
            assertThat(targets.get(0).label()).isEqualTo("OBA-9 Zulu");
            assertThat(targets.get(0).app()).isEqualTo(App.KAZAN);
            assertThat(targets.get(0).path()).isEqualTo("/path/" + first);
        }

        @Test
        @DisplayName("Each type asked for is searched once, and a type not asked for is not searched")
        void askedTypes_areEachSearchedOnce() {
            // Arrange
            // The caller asks for two of the types.
            givenEveryAppOpen();

            // Act: the caller searches.
            search(aSearch(MentionEntityType.USER, MentionEntityType.DOCUMENT));

            // Assert: one search for each of the two, none for the rest.
            for (MentionEntityType type : MentionEntityType.values()) {
                int expectedSearches = 0;
                if (type == MentionEntityType.USER || type == MentionEntityType.DOCUMENT) {
                    expectedSearches = 1;
                }
                assertThat(providers.get(type).recordedSearches).as(type.name()).hasSize(expectedSearches);
            }
        }

        @Test
        @DisplayName("Naming no type searches every type once")
        void noTypes_searchesEveryType() {
            // Arrange
            // The request leaves the types out.
            givenEveryAppOpen();
            MentionTargetQueryRequest request = aSearch();
            request.setTypes(null);

            // Act: the caller searches.
            search(request);

            // Assert: every provider was asked once.
            for (MentionEntityType type : MentionEntityType.values()) {
                assertThat(providers.get(type).recordedSearches).as(type.name()).hasSize(1);
            }
        }

        @Test
        @DisplayName("An empty set of types searches every type once")
        void emptyTypes_searchesEveryType() {
            // Arrange
            // The request names an empty set of types.
            givenEveryAppOpen();

            // Act: the caller searches.
            search(aSearch());

            // Assert: every provider was asked once.
            for (MentionEntityType type : MentionEntityType.values()) {
                assertThat(providers.get(type).recordedSearches).as(type.name()).hasSize(1);
            }
        }

        @Test
        @DisplayName("Types of a closed app are left out without asking their providers, and others are still found")
        void closedApp_typesLeftOutAndUsersStillAnswered() {
            // Arrange
            // Every provider would answer, but Kazan is closed to the caller.
            givenEveryAppOpen();
            when(appAccessQueryService.hasAppAccess(organizationId, user.getId(), App.KAZAN)).thenReturn(false);
            UUID member = givenMatch(MentionEntityType.USER, "Ada");
            givenMatch(MentionEntityType.TICKET, "OBA-1 Ada");
            givenMatch(MentionEntityType.COMPLIANCE_POLICY, "POL-1 Ada");
            // A relation is searched after the closed types and belongs to an open app.
            UUID relation = givenMatch(MentionEntityType.RELATION, "Ada Ltd");

            // Act: the caller searches every type.
            List<MentionTargetResponse> targets = search(aSearch());

            // Assert: the member and the relation are answered, and the Kazan providers were not asked.
            assertThat(targets).extracting(MentionTargetResponse::id).containsExactly(member, relation);
            assertThat(providers.get(MentionEntityType.TICKET).recordedSearches).isEmpty();
            assertThat(providers.get(MentionEntityType.COMPLIANCE_POLICY).recordedSearches).isEmpty();
        }

        @Test
        @DisplayName("A search for members only asks for no app access, as a user belongs to no app")
        void usersOnly_appAccessIsNotAsked() {
            // Arrange
            // One member matches.
            UUID member = givenMatch(MentionEntityType.USER, "Ada");

            // Act: the caller searches the members.
            List<MentionTargetResponse> targets = search(aSearch(MentionEntityType.USER));

            // Assert: the member is answered and no app was checked.
            assertThat(targets).extracting(MentionTargetResponse::id).containsExactly(member);
            verifyNoInteractions(appAccessQueryService);
        }

        @Test
        @DisplayName("The provider gets the caller, organization, text and amount of the request unchanged")
        void providerSearch_receivesCallerOrganizationTextAndAmount() {
            // Arrange
            // The request has its own text and amount.
            MentionTargetQueryRequest request = aSearch(MentionEntityType.USER);
            request.setSearch("onboarding");
            request.setAmount(7);

            // Act: the caller searches.
            search(request);

            // Assert: the one call carries the values as given.
            assertThat(providers.get(MentionEntityType.USER).recordedSearches)
                    .containsExactly(new SearchCall(user, organizationId, "onboarding", 7));
        }

        @Test
        @DisplayName("When nothing matches, the answer is an empty list")
        void noMatch_returnsEmptyList() {
            // Arrange
            // No provider has a match.
            givenEveryAppOpen();

            // Act: the caller searches every type.
            List<MentionTargetResponse> targets = search(aSearch());

            // Assert: the answer is empty.
            assertThat(targets).isEmpty();
        }

        private List<MentionTargetResponse> search(MentionTargetQueryRequest request) {
            return searchService.listMentionTargets(organizationId, user, request);
        }

        // The types keep the order given here, so a case can ask in another order than the declared one.
        private MentionTargetQueryRequest aSearch(MentionEntityType... types) {
            MentionTargetQueryRequest request = new MentionTargetQueryRequest();
            request.setSearch("ada");
            request.setTypes(new LinkedHashSet<>(List.of(types)));
            return request;
        }

        private UUID givenMatch(MentionEntityType type, String label) {
            UUID id = UUID.randomUUID();
            providers.get(type).searchResults.add(new MentionTargetSummary(type, id, label, "/path/" + id));
            return id;
        }

        private void givenEveryAppOpen() {
            when(appAccessQueryService.hasAppAccess(eq(organizationId), eq(user.getId()), any(App.class)))
                    .thenReturn(true);
        }
    }

    @Nested
    @DisplayName("Reading the stored mentions of several sources")
    class ListBySources {

        @Test
        @DisplayName("Each source gets its own mentions in the order read, and a source without mentions no entry")
        void severalSources_mentionsAreGroupedPerSource() {
            // Arrange
            // The rows of two sources come back mixed, and a third source has none.
            UUID firstSource = UUID.randomUUID();
            UUID secondSource = UUID.randomUUID();
            List<UUID> askedSources = List.of(firstSource, secondSource, UUID.randomUUID());
            Instant earliest = Instant.parse("2026-12-18T10:00:00Z");
            Instant middle = Instant.parse("2026-12-19T10:00:00Z");
            Instant latest = Instant.parse("2026-12-20T10:00:00Z");
            when(entityMentionRepository
                    .findByOrganizationIdAndSourceTypeAndSourceIdInOrderByPositionAscTargetTypeAscIdAsc(
                            organizationId, MentionEntityType.TICKET, askedSources))
                    .thenReturn(List.of(aMention(MentionEntityType.TICKET, firstSource, latest),
                            aMention(MentionEntityType.TICKET, secondSource, middle),
                            aMention(MentionEntityType.TICKET, firstSource, earliest)));

            // Act
            Map<UUID, List<MentionRow>> mentions =
                    service.listBySources(organizationId, MentionEntityType.TICKET, askedSources);

            // Assert: the creation times tell the rows apart.
            assertThat(mentions).containsOnlyKeys(firstSource, secondSource);
            assertThat(mentions.get(firstSource)).extracting(MentionRow::createdAt).containsExactly(latest, earliest);
            assertThat(mentions.get(secondSource)).extracting(MentionRow::createdAt).containsExactly(middle);
        }

        @Test
        @DisplayName("Asking about no source gives an empty answer without reading the database")
        void noSources_returnsEmptyMapWithoutQuery() {
            // Act
            Map<UUID, List<MentionRow>> mentions =
                    service.listBySources(organizationId, MentionEntityType.TICKET, List.of());

            // Assert
            assertThat(mentions).isEmpty();
            verifyNoInteractions(entityMentionRepository);
        }
    }

    private MentionResolveRequest aResolveRequest(MentionKeyRequest... items) {
        return new MentionResolveRequest(List.of(items));
    }

    private MentionKeyRequest aUserItem(UUID id) {
        return new MentionKeyRequest(MentionEntityType.USER, id);
    }

    private MentionKeyRequest aPolicyItem(UUID id) {
        return new MentionKeyRequest(MentionEntityType.COMPLIANCE_POLICY, id);
    }

    private MentionedInQueryRequest aRequest() {
        MentionedInQueryRequest request = new MentionedInQueryRequest();
        request.setType(MentionEntityType.USER);
        request.setId(targetId);
        return request;
    }

    private EntityMention aMention(UUID sourceId, Instant createdAt) {
        return aMention(MentionEntityType.USER, sourceId, createdAt);
    }

    private EntityMention aMention(MentionEntityType sourceType, UUID sourceId, Instant createdAt) {
        return EntityMention.builder()
                .id(UUID.randomUUID())
                .createdAt(createdAt)
                .organizationId(organizationId)
                .sourceType(sourceType)
                .sourceId(sourceId)
                .targetType(MentionEntityType.USER)
                .targetId(targetId)
                .build();
    }

    private void givenRows(EntityMention... mentions) {
        when(entityMentionRepository.findByOrganizationIdAndTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(
                any(UUID.class), any(MentionEntityType.class), any(UUID.class), any(Limit.class)))
                .thenReturn(List.of(mentions));
    }

    /**
     * The given providers plus one that reads nothing for every other mention type. The registry refuses to start
     * while a type has no provider, so the cases keep working when a later change adds a type they do not use.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param userProvider             the provider of the USER type
     * @param compliancePolicyProvider the provider of the COMPLIANCE_POLICY type
     * @return the two providers and one silent provider for each other type
     */
    private static List<MentionProvider> withSilentProvidersForOtherTypes(MentionProvider userProvider,
            MentionProvider compliancePolicyProvider) {
        List<MentionProvider> providers = new ArrayList<>();
        providers.add(userProvider);
        providers.add(compliancePolicyProvider);
        for (MentionEntityType type : MentionEntityType.values()) {
            if (type != MentionEntityType.USER && type != MentionEntityType.COMPLIANCE_POLICY) {
                providers.add(new TestSilentProvider(type));
            }
        }
        return providers;
    }

    /**
     * Serves one mention type from a readable set per organization and prepared search results that a test can
     * change, and records what every call asked for.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-22
     */
    private static final class TestMentionProvider implements MentionProvider {

        private final MentionEntityType servedType;
        private final Map<UUID, Set<UUID>> readableByOrganization = new HashMap<>();
        private final List<UUID> recordedOrganizations = new ArrayList<>();
        private final List<List<UUID>> recordedIds = new ArrayList<>();
        private final List<MentionTargetSummary> searchResults = new ArrayList<>();
        private final List<SearchCall> recordedSearches = new ArrayList<>();

        private TestMentionProvider(MentionEntityType servedType) {
            this.servedType = servedType;
        }

        private void makeReadable(UUID organizationId, UUID id) {
            Set<UUID> readable = readableByOrganization.get(organizationId);
            if (readable == null) {
                readable = new HashSet<>();
                readableByOrganization.put(organizationId, readable);
            }
            readable.add(id);
        }

        private void makeUnreadable(UUID organizationId, UUID id) {
            Set<UUID> readable = readableByOrganization.get(organizationId);
            if (readable != null) {
                readable.remove(id);
            }
        }

        @Override
        public MentionEntityType type() {
            return servedType;
        }

        @Override
        public List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount) {
            recordedSearches.add(new SearchCall(user, orgId, search, amount));
            return searchResults;
        }

        @Override
        public Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids) {
            recordedOrganizations.add(orgId);
            recordedIds.add(new ArrayList<>(ids));
            Map<UUID, MentionTargetSummary> result = new HashMap<>();
            Set<UUID> readable = readableByOrganization.get(orgId);
            if (readable == null) {
                return result;
            }
            for (UUID id : ids) {
                if (readable.contains(id)) {
                    result.put(id, new MentionTargetSummary(servedType, id, "Label " + id, ""));
                }
            }
            return result;
        }

        @Override
        public Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds) {
            return Set.of();
        }
    }

    // What one search call of a provider was given.
    private record SearchCall(User user, UUID organizationId, String search, int amount) {
    }

    /**
     * Serves one mention type the cases do not use, with nothing readable.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private static final class TestSilentProvider implements MentionProvider {

        private final MentionEntityType servedType;

        private TestSilentProvider(MentionEntityType servedType) {
            this.servedType = servedType;
        }

        @Override
        public MentionEntityType type() {
            return servedType;
        }

        @Override
        public List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount) {
            return List.of();
        }

        @Override
        public Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids) {
            return new HashMap<>();
        }

        @Override
        public Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds) {
            return Set.of();
        }
    }
}
