package com.korur.oba.shrine.document.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.document.constant.document.DocumentConstant;
import com.korur.oba.shrine.document.entity.document.Document;
import com.korur.oba.shrine.document.enums.document.DocumentEntityType;
import com.korur.oba.shrine.document.enums.document.DocumentKind;
import com.korur.oba.shrine.document.helper.document.DocumentAccessHelper;
import com.korur.oba.shrine.document.service.document.DocumentQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins who may find and read documents through a mention, and what a document target looks like.
 *
 * Bigger picture:
 * Mentions follow the rule of the document endpoints: a guest and a member without Aru access get no
 * document, a member with Aru but without Otak gets only the documents without an owner, a document of
 * another organization never counts, and a search text must never reach a log.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Documents as mention targets")
class DocumentMentionProviderUnitTest {

    // The roles that may read documents: every role at or above member, never a guest.
    private static final Set<OrganizationMemberRole> READER_ROLES = Set.of(OrganizationMemberRole.MEMBER,
            OrganizationMemberRole.ADMIN, OrganizationMemberRole.OWNER);

    // The organization whose documents every test reads.
    private final UUID orgId = UUID.randomUUID();

    // The user who searches or reads in most tests.
    private final UUID userId = UUID.randomUUID();

    @Mock
    private DocumentQueryService documentQueryService;

    @Mock
    private DocumentAccessHelper documentAccessHelper;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private LoggingService loggingService;

    private DocumentMentionProvider provider;

    @BeforeEach
    void setUp() {
        provider = new DocumentMentionProvider(documentQueryService, documentAccessHelper, appAccessQueryService,
                organizationMemberQueryService, loggingService);
    }

    @Nested
    @DisplayName("type")
    class Type {

        @Test
        @DisplayName("The provider finds documents")
        void always_returnsDocument() {
            // Arrange: nothing to prepare.

            // Act: the provider is asked which kind of target it finds.
            MentionEntityType type = provider.type();

            // Assert: it answers documents.
            assertThat(type).isEqualTo(MentionEntityType.DOCUMENT);
        }
    }

    @Nested
    @DisplayName("search documents as mention targets")
    class Search {

        @Test
        @DisplayName("A member with Aru and Otak access gets each document labelled with its title and linked to its page, in query order")
        void member_getsTitleLabelAndDocumentPathInQueryOrder() {
            // Arrange: the user is an active member with Aru and Otak access, and the search finds a relation's
            // document and a library document.
            givenReader(OrganizationMemberRole.MEMBER);
            Document contract = aRelationDocument("Contract");
            Document offer = aDocument("Offer");
            when(documentQueryService.searchEntities(orgId, "o", 10)).thenReturn(List.of(contract, offer));

            // Act: the picker searches for "o" with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "o", 10);

            // Assert: each target carries the type, the id, the title and the document page, in query order.
            assertThat(targets).containsExactly(
                    new MentionTargetSummary(MentionEntityType.DOCUMENT, contract.getId(), "Contract",
                            "/documents/" + contract.getId()),
                    new MentionTargetSummary(MentionEntityType.DOCUMENT, offer.getId(), "Offer",
                            "/documents/" + offer.getId()));
        }

        @Test
        @DisplayName("An amount below one reads nothing")
        void amountZero_readsNothing() {
            // Arrange: nothing to prepare.

            // Act: the picker searches with room for zero targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "o", 0);

            // Assert: nothing comes back and nothing was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(documentQueryService, organizationMemberQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("A guest gets nothing and no document is searched")
        void guest_getsNothingWithoutSearch() {
            // Arrange: the user is an active guest.
            when(organizationMemberQueryService.findMember(orgId, userId))
                    .thenReturn(Optional.of(aMembership(OrganizationMemberRole.GUEST)));

            // Act: the picker searches with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "o", 10);

            // Assert: nothing comes back, and neither documents nor app access were read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(documentQueryService, appAccessQueryService, documentAccessHelper);
        }

        @Test
        @DisplayName("A member with Otak but without Aru access gets nothing and no document is searched")
        void otakWithoutAru_getsNothingWithoutSearch() {
            // Arrange: the user is an active member who may open Otak but not Aru.
            givenMemberWithAppAccess(false);

            // Act: the picker searches with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "o", 10);

            // Assert: nothing comes back, no document was searched and Otak was never asked about.
            assertThat(targets).isEmpty();
            verifyNoInteractions(documentQueryService, documentAccessHelper);
        }

        @Test
        @DisplayName("A member with Aru but without Otak access searches only the library, so the page can hold amount documents")
        void aruWithoutOtak_searchesOnlyDocumentsWithoutAnOwner() {
            // Arrange: the user may open Aru but not Otak, and the library search finds two documents.
            givenMemberWithAppAccess(true);
            when(documentAccessHelper.isRelationDocumentReader(any(User.class), eq(orgId))).thenReturn(false);
            Document handbook = aDocument("Handbook");
            Document offer = aDocument("Offer");
            when(documentQueryService.searchLibraryEntities(orgId, "o", 2)).thenReturn(List.of(handbook, offer));

            // Act: the picker searches with room for two targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "o", 2);

            // Assert: both library documents come back, and the search that includes relation documents was never run.
            assertThat(targets).extracting(MentionTargetSummary::id).containsExactly(handbook.getId(), offer.getId());
            verify(documentQueryService, never()).searchEntities(any(), any(), anyInt());
        }

        @Test
        @DisplayName("A search without text asks for at most amount documents of the organization only")
        void nullText_asksForAmountDocumentsOfTheOrganization() {
            // Arrange: a reader, and the organization's search answers two documents.
            givenReader(OrganizationMemberRole.ADMIN);
            Document first = aDocument("First");
            Document second = aDocument("Second");
            when(documentQueryService.searchEntities(orgId, null, 2)).thenReturn(List.of(first, second));

            // Act: the picker opens without text and with room for two targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, null, 2);

            // Assert: the search was scoped to this organization and capped at two, and both documents came back.
            verify(documentQueryService).searchEntities(orgId, null, 2);
            assertThat(targets).hasSize(2);
            assertThat(targets.get(0).id()).isEqualTo(first.getId());
            assertThat(targets.get(1).id()).isEqualTo(second.getId());
        }

        @Test
        @DisplayName("A search over the list search limit goes to the document search unchanged, which reads nothing")
        void textOverMaxLength_passedThroughAndGetsNothing() {
            // Arrange: a reader, and a search text one character over the limit.
            givenReader(OrganizationMemberRole.MEMBER);
            String tooLongText = "a".repeat(DocumentConstant.SEARCH_MAX_LENGTH + 1);

            // Act: the picker searches for the long text with room for five targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, tooLongText, 5);

            // Assert: the document search got the text as typed, and nothing came back.
            verify(documentQueryService).searchEntities(orgId, tooLongText, 5);
            assertThat(targets).isEmpty();
        }

        @Test
        @DisplayName("No log line carries the search text or a document title")
        void logLines_neverCarryTheSearchText() {
            // Arrange: a reader and a document whose title differs from the search text.
            givenReader(OrganizationMemberRole.MEMBER);
            when(documentQueryService.searchEntities(orgId, "zorbquill", 5))
                    .thenReturn(List.of(aDocument("Secret agreement")));

            // Act: the picker searches for a distinctive text.
            provider.search(aUser(), orgId, "zorbquill", 5);

            // Assert: something was logged, and no logged value holds the text or the title.
            List<String> loggedValues = collectLoggedValues();
            assertThat(loggedValues).isNotEmpty();
            for (String loggedValue : loggedValues) {
                assertThat(loggedValue).doesNotContain("zorbquill", "secret agreement");
            }
        }
    }

    @Nested
    @DisplayName("resolve the readable document targets")
    class ResolveReadable {

        @Test
        @DisplayName("Only requested documents resolve; unknown and foreign ids are left out")
        void member_resolvesOnlyRequestedDocuments() {
            // Arrange: a reader asks for one known, one unknown and one foreign id; the query answers the
            // known document and, wrongly, one that was not asked for.
            givenReader(OrganizationMemberRole.MEMBER);
            Document known = aDocument("Contract");
            Document notRequested = aDocument("Other");
            UUID unknownId = UUID.randomUUID();
            UUID foreignId = UUID.randomUUID();
            List<UUID> ids = List.of(known.getId(), unknownId, foreignId);
            when(documentQueryService.getEntitiesByIds(orgId, ids)).thenReturn(List.of(known, notRequested));

            // Act: the ids are resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId, ids);

            // Assert: only the known document resolves, with its title and page.
            assertThat(targets).containsOnlyKeys(known.getId());
            assertThat(targets.get(known.getId())).isEqualTo(new MentionTargetSummary(MentionEntityType.DOCUMENT,
                    known.getId(), "Contract", "/documents/" + known.getId()));
        }

        @Test
        @DisplayName("No ids read nothing")
        void emptyIds_readsNothing() {
            // Arrange: nothing to prepare.

            // Act: no id is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId, List.of());

            // Assert: nothing comes back and nothing was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(documentQueryService, organizationMemberQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("A member with Otak but without Aru access resolves neither a library nor a relation's document")
        void otakWithoutAru_resolvesNothing() {
            // Arrange: the user is an active member who may open Otak but not Aru.
            givenMemberWithAppAccess(false);

            // Act: a library document and a relation's document are resolved.
            Map<UUID, MentionTargetSummary> targets =
                    provider.resolveReadable(aUser(), orgId, List.of(UUID.randomUUID(), UUID.randomUUID()));

            // Assert: nothing comes back, no document was read and Otak was never asked about.
            assertThat(targets).isEmpty();
            verifyNoInteractions(documentQueryService, documentAccessHelper);
        }

        @Test
        @DisplayName("A member with Aru but without Otak access resolves the library document and not the relation's document")
        void aruWithoutOtak_resolvesOnlyTheDocumentWithoutAnOwner() {
            // Arrange: the user may open Aru but not Otak and asks for a library and a relation's document.
            givenMemberWithAppAccess(true);
            when(documentAccessHelper.isRelationDocumentReader(any(User.class), eq(orgId))).thenReturn(false);
            Document handbook = aDocument("Handbook");
            Document contract = aRelationDocument("Contract");
            List<UUID> ids = List.of(handbook.getId(), contract.getId());
            when(documentQueryService.getEntitiesByIds(orgId, ids)).thenReturn(List.of(handbook, contract));

            // Act: both ids are resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId, ids);

            // Assert: only the library document resolves.
            assertThat(targets).containsOnlyKeys(handbook.getId());
        }

        @Test
        @DisplayName("A member with Aru and Otak access resolves the library document and the relation's document")
        void aruAndOtak_resolvesBothDocuments() {
            // Arrange: the user may open Aru and Otak and asks for a library and a relation's document.
            givenReader(OrganizationMemberRole.MEMBER);
            Document handbook = aDocument("Handbook");
            Document contract = aRelationDocument("Contract");
            List<UUID> ids = List.of(handbook.getId(), contract.getId());
            when(documentQueryService.getEntitiesByIds(orgId, ids)).thenReturn(List.of(handbook, contract));

            // Act: both ids are resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId, ids);

            // Assert: both documents resolve.
            assertThat(targets).containsOnlyKeys(handbook.getId(), contract.getId());
        }
    }

    @Nested
    @DisplayName("filter the readers of a document mention")
    class FilterReaders {

        @Test
        @DisplayName("A foreign or unknown document has no readers and costs no access lookup")
        void unknownDocument_returnsEmptyWithoutAccessLookups() {
            // Arrange: the organization has no such document.
            UUID documentId = UUID.randomUUID();
            when(documentQueryService.getEntitiesByIds(orgId, List.of(documentId))).thenReturn(List.of());

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, documentId, List.of(UUID.randomUUID()));

            // Assert: nobody stays and neither members nor app access were read.
            assertThat(readers).isEmpty();
            verifyNoInteractions(organizationMemberQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("For a library document, a member with Otak but without Aru is dropped and one with Aru only stays")
        void libraryDocument_keepsAruOnlyAndDropsOtakOnly() {
            // Arrange: two active members of a library document, the first with Otak only, the second with Aru only.
            UUID withoutAccess = UUID.randomUUID();
            UUID withAccess = UUID.randomUUID();
            UUID documentId = UUID.randomUUID();
            List<UUID> userIds = List.of(withoutAccess, withAccess);
            givenDocumentExists(documentId);
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.ARU, userIds))
                    .thenReturn(Set.of(withAccess));
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId, READER_ROLES))
                    .thenReturn(Set.of(withoutAccess, withAccess));

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, documentId, userIds);

            // Assert: only the member with Aru stays, and Otak was never asked about.
            assertThat(readers).containsExactly(withAccess);
            verify(appAccessQueryService, never()).findUserIdsWithAppAccess(eq(orgId), eq(App.OTAK), any());
        }

        @Test
        @DisplayName("A user without an active account is dropped")
        void userWithoutActiveAccount_isDropped() {
            // Arrange: two users with Aru access, only the second with an active account and membership.
            UUID inactive = UUID.randomUUID();
            UUID active = UUID.randomUUID();
            UUID documentId = UUID.randomUUID();
            List<UUID> userIds = List.of(inactive, active);
            givenDocumentExists(documentId);
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.ARU, userIds))
                    .thenReturn(new LinkedHashSet<UUID>(userIds));
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId, READER_ROLES))
                    .thenReturn(Set.of(active));

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, documentId, userIds);

            // Assert: only the active user stays.
            assertThat(readers).containsExactly(active);
        }

        @Test
        @DisplayName("Readers come back in the given order")
        void readers_keepTheGivenOrder() {
            // Arrange: three readers given in a fixed order.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            UUID third = UUID.randomUUID();
            UUID documentId = UUID.randomUUID();
            List<UUID> userIds = List.of(third, first, second);
            givenDocumentExists(documentId);
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.ARU, userIds))
                    .thenReturn(Set.of(first, second, third));
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId, READER_ROLES))
                    .thenReturn(Set.of(second, third, first));

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, documentId, userIds);

            // Assert: the readers keep the given order.
            assertThat(new ArrayList<UUID>(readers)).containsExactly(third, first, second);
        }

        @Test
        @DisplayName("No users to check read nothing")
        void emptyUserIds_readsNothing() {
            // Arrange: nothing to prepare.

            // Act: no user is filtered.
            Set<UUID> readers = provider.filterReaders(orgId, UUID.randomUUID(), List.of());

            // Assert: nobody stays and nothing was read.
            assertThat(readers).isEmpty();
            verifyNoInteractions(documentQueryService, organizationMemberQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("An active guest is dropped even when the access lookup returns the guest, as guests never read")
        @SuppressWarnings("unchecked")
        void activeGuest_isDroppedEvenWithAccessLookupReturningIt() {
            // Arrange: the access lookup answers the guest, while the reader roles answer only real members.
            UUID guest = UUID.randomUUID();
            UUID documentId = UUID.randomUUID();
            List<UUID> userIds = List.of(guest);
            givenDocumentExists(documentId);
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.ARU, userIds)).thenReturn(Set.of(guest));
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId, READER_ROLES)).thenReturn(Set.of());
            ArgumentCaptor<Set<OrganizationMemberRole>> rolesCaptor = ArgumentCaptor.forClass(Set.class);

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, documentId, userIds);

            // Assert: the guest is dropped, and the asked reader roles leave the guest role out.
            assertThat(readers).isEmpty();
            verify(organizationMemberQueryService).findActiveUserIdsByRoles(eq(orgId), rolesCaptor.capture());
            assertThat(rolesCaptor.getValue()).containsExactlyInAnyOrderElementsOf(READER_ROLES)
                    .doesNotContain(OrganizationMemberRole.GUEST);
        }

        @Test
        @DisplayName("For a relation's document, only a member with Aru and Otak stays; Aru only and Otak only are dropped")
        void relationDocument_keepsOnlyMembersWithAruAndOtak() {
            // Arrange: a relation's document and three active members: Aru only, Otak only, and both.
            UUID aruOnly = UUID.randomUUID();
            UUID otakOnly = UUID.randomUUID();
            UUID both = UUID.randomUUID();
            UUID documentId = UUID.randomUUID();
            List<UUID> userIds = List.of(aruOnly, otakOnly, both);
            when(documentQueryService.getEntitiesByIds(orgId, List.of(documentId)))
                    .thenReturn(List.of(aRelationDocument("Contract")));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.ARU, userIds)).thenReturn(Set.of(aruOnly, both));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.OTAK, userIds)).thenReturn(Set.of(otakOnly, both));
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId, READER_ROLES))
                    .thenReturn(Set.of(aruOnly, otakOnly, both));

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, documentId, userIds);

            // Assert: only the member with both apps stays.
            assertThat(readers).containsExactly(both);
        }
    }

    private User aUser() {
        return User.builder().id(userId).build();
    }

    // A FILE document of the library, which has no owner.
    private Document aDocument(String title) {
        return Document.builder().id(UUID.randomUUID()).organizationId(orgId).title(title).kind(DocumentKind.FILE)
                .build();
    }

    // An HTML document owned by a relation.
    private Document aRelationDocument(String title) {
        return Document.builder().id(UUID.randomUUID()).organizationId(orgId).title(title).kind(DocumentKind.HTML)
                .entityType(DocumentEntityType.RELATION).entityId(UUID.randomUUID()).build();
    }

    private OrganizationMember aMembership(OrganizationMemberRole role) {
        return OrganizationMember.builder().role(role).status(OrganizationMemberStatus.ACTIVE).build();
    }

    // Makes the user an active member of the given role who may open Aru and Otak.
    private void givenReader(OrganizationMemberRole role) {
        when(organizationMemberQueryService.findMember(orgId, userId)).thenReturn(Optional.of(aMembership(role)));
        when(appAccessQueryService.hasAppAccess(orgId, userId, App.ARU)).thenReturn(true);
        when(documentAccessHelper.isRelationDocumentReader(any(User.class), eq(orgId))).thenReturn(true);
    }

    // Makes the user an active member who may or may not open Aru.
    private void givenMemberWithAppAccess(boolean aruAccess) {
        when(organizationMemberQueryService.findMember(orgId, userId))
                .thenReturn(Optional.of(aMembership(OrganizationMemberRole.MEMBER)));
        when(appAccessQueryService.hasAppAccess(orgId, userId, App.ARU)).thenReturn(aruAccess);
    }

    // Makes the organization hold the document with this id.
    private void givenDocumentExists(UUID documentId) {
        when(documentQueryService.getEntitiesByIds(orgId, List.of(documentId))).thenReturn(List.of(aDocument("Contract")));
    }

    private List<String> collectLoggedValues() {
        List<String> loggedValues = new ArrayList<>();
        for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
            for (Object argument : invocation.getArguments()) {
                loggedValues.add(String.valueOf(argument).toLowerCase());
            }
        }
        return loggedValues;
    }
}
