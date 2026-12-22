package com.korur.oba.shrine.mention.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.mention.dto.internal.MentionSyncCommand;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.entity.EntityMention;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.event.MentionsAddedEvent;
import com.korur.oba.shrine.mention.helper.MentionParser;
import com.korur.oba.shrine.mention.helper.MentionProviderRegistry;
import com.korur.oba.shrine.mention.mapper.EntityMentionMapper;
import com.korur.oba.shrine.mention.provider.MentionProvider;
import com.korur.oba.shrine.mention.repository.EntityMentionRepository;

import static com.korur.oba.shrine.mention.mock_data.MentionMocks.entityToken;
import static com.korur.oba.shrine.mention.mock_data.MentionMocks.userToken;

/**
 * Purpose:
 * Pins which mentions a saved source ends up with: whom it may mention, in what order, how many, and whether a
 * person was mentioned directly or only reached by a broadcast.
 *
 * Bigger picture:
 * Stored mentions decide who is told about a source and where it is listed, so a target the author may not read
 * must never be stored, and neither the text nor a target's label may reach a log.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Storing the mentions of a saved source")
class MentionServiceImplUnitTest {

    // The organization the source belongs to.
    private final UUID organizationId = UUID.randomUUID();

    // The ticket whose text is saved in most tests.
    private final UUID sourceId = UUID.randomUUID();

    // The person who saves the source.
    private final User actor = User.builder().id(UUID.randomUUID()).build();

    @Mock
    private EntityMentionRepository entityMentionRepository;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private MentionProviderRegistry mentionProviderRegistry;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    // Shared by the service, the parser and the mapper, so one check covers the logs of all three.
    @Mock
    private LoggingService loggingService;

    @Captor
    private ArgumentCaptor<Iterable<EntityMention>> addedMentions;

    // The service under test.
    private MentionServiceImpl service;

    @BeforeEach
    void setUp() {
        // Lenient, because one test saves as a person who does not exist.
        lenient().when(userQueryService.getUserEntityById(actor.getId())).thenReturn(actor);
        service = new MentionServiceImpl(entityMentionRepository, userQueryService, new MentionParser(loggingService),
                mentionProviderRegistry, appAccessQueryService, new EntityMentionMapper(loggingService),
                applicationEventPublisher, loggingService);
    }

    @Nested
    @DisplayName("Syncing the mentions of a source")
    class SyncMentions {

        @Test
        @DisplayName("A source never mentions itself, whether by a token, as an extra user or through a broadcast")
        void mentionOfTheSourceItself_isDropped() {
            // Arrange
            // The source and a colleague are both readable, so only the self mention can leave the source out.
            UUID colleague = UUID.randomUUID();
            aProviderReading(MentionEntityType.USER, sourceId, colleague);
            String colleagueToken = userToken(colleague);
            // A ticket names itself, and a person as source is named in each of the three ways.
            List<MentionSyncCommand> selfMentions = List.of(
                    aSaveOf(MentionEntityType.TICKET, entityToken(MentionEntityType.TICKET, sourceId) + colleagueToken,
                            List.of(), Set.of()),
                    aSaveOf(MentionEntityType.USER, userToken(sourceId) + colleagueToken, List.of(), Set.of()),
                    aSaveOf(MentionEntityType.USER, colleagueToken, List.of(sourceId), Set.of()),
                    aSaveOf(MentionEntityType.USER, colleagueToken, List.of(), Set.of(sourceId)));

            // Act: each source is saved.
            for (MentionSyncCommand selfMention : selfMentions) {
                service.syncMentions(selfMention);
            }

            // Assert: every save stored the colleague only.
            verify(entityMentionRepository, times(selfMentions.size())).saveAll(addedMentions.capture());
            for (Iterable<EntityMention> storedMentions : addedMentions.getAllValues()) {
                assertThat(storedMentions).extracting(EntityMention::getTargetId).containsExactly(colleague);
            }
            // Access to Kazan was never asked, so the ticket was left out as the source and not as a closed app.
            verifyNoInteractions(appAccessQueryService);
        }

        @Test
        @DisplayName("A target the actor may not read is not stored, however it was given")
        void unreadableTargets_areDropped() {
            // Arrange
            // The actor may read one person and one ticket.
            UUID person = UUID.randomUUID();
            UUID ticket = UUID.randomUUID();
            aProviderReading(MentionEntityType.USER, person);
            aProviderReading(MentionEntityType.TICKET, ticket);
            when(appAccessQueryService.hasAppAccess(organizationId, actor.getId(), App.KAZAN)).thenReturn(true);
            // The text also names a stranger and a hidden ticket; two more strangers are given beside it.
            String text = userToken(UUID.randomUUID()) + userToken(person)
                    + entityToken(MentionEntityType.TICKET, UUID.randomUUID())
                    + entityToken(MentionEntityType.TICKET, ticket);

            // Act: the ticket is saved.
            service.syncMentions(aSaveOf(MentionEntityType.TICKET, text, List.of(UUID.randomUUID()),
                    Set.of(UUID.randomUUID())));

            // Assert: only the two readable targets are stored.
            verify(entityMentionRepository).saveAll(addedMentions.capture());
            assertThat(addedMentions.getValue()).extracting(EntityMention::getTargetId).containsExactly(person, ticket);
        }

        @Test
        @DisplayName("Targets in an app closed to the actor are dropped without asking for them")
        void appClosedToTheActor_dropsItsTargetsWithoutAskingTheProvider() {
            // Arrange
            // Kazan is closed to the actor and Otak is open.
            UUID relation = UUID.randomUUID();
            when(appAccessQueryService.hasAppAccess(organizationId, actor.getId(), App.KAZAN)).thenReturn(false);
            when(appAccessQueryService.hasAppAccess(organizationId, actor.getId(), App.OTAK)).thenReturn(true);
            aProviderReading(MentionEntityType.RELATION, relation);
            String text = entityToken(MentionEntityType.TICKET, UUID.randomUUID())
                    + entityToken(MentionEntityType.RELATION, relation);

            // Act: a text naming a ticket and a relation is saved.
            service.syncMentions(aSaveOf(MentionEntityType.TICKET, text, List.of(), Set.of()));

            // Assert: only the relation is stored, and no ticket was looked up.
            verify(entityMentionRepository).saveAll(addedMentions.capture());
            assertThat(addedMentions.getValue()).extracting(EntityMention::getTargetId).containsExactly(relation);
            verify(mentionProviderRegistry, never()).findProvider(MentionEntityType.TICKET);
        }

        @Test
        @DisplayName("A user has one mention, which is a broadcast only when nothing names them directly")
        void extraAndBroadcastUsers_areStoredOnceWithTheRightFlag() {
            // Arrange
            // One user is named in the text, one is given beside it, and a broadcast reaches both and a third.
            UUID named = UUID.randomUUID();
            UUID extra = UUID.randomUUID();
            UUID reached = UUID.randomUUID();
            MentionProvider userProvider = aProviderReading(MentionEntityType.USER, named, extra, reached);

            // Act: the ticket is saved.
            service.syncMentions(aSaveOf(MentionEntityType.TICKET, "<@everyone> " + userToken(named),
                    List.of(extra, named, extra), new LinkedHashSet<>(List.of(reached, extra, named))));

            // Assert: each user is stored once, and only the third is marked as reached by the broadcast.
            verify(entityMentionRepository).saveAll(addedMentions.capture());
            assertThat(addedMentions.getValue())
                    .extracting(EntityMention::getTargetId, EntityMention::isViaBroadcast)
                    .containsExactly(tuple(named, false), tuple(extra, false), tuple(reached, true));
            // The three were looked up together, and people belong to no app.
            verify(userProvider, times(1)).resolveReadable(actor, organizationId, Set.of(named, extra, reached));
            verifyNoInteractions(appAccessQueryService);
        }

        @Test
        @DisplayName("A user named past the limit and reached by the broadcast is stored as mentioned directly")
        void namedUserPastTheLimitInTheBroadcast_isStoredAsDirect() {
            // Arrange
            // The text fills the limit of 500 and then names two more people, of whom the broadcast reaches one.
            List<UUID> crowd = aCrowdOf(500);
            UUID namedLate = UUID.randomUUID();
            UUID leftOut = UUID.randomUUID();
            UUID reached = UUID.randomUUID();
            List<UUID> everyone = new ArrayList<>(crowd);
            everyone.addAll(List.of(namedLate, leftOut, reached));
            aProviderReading(MentionEntityType.USER, everyone.toArray(new UUID[0]));
            String text = tokensOf(crowd) + userToken(namedLate) + userToken(leftOut);

            // Act: the ticket is saved with a broadcast.
            service.syncMentions(aSaveOf(MentionEntityType.TICKET, text, List.of(),
                    new LinkedHashSet<>(List.of(reached, namedLate))));

            // Assert: the late user is stored at their place in the broadcast, but as direct.
            verify(entityMentionRepository).saveAll(addedMentions.capture());
            assertThat(addedMentions.getValue()).hasSize(502)
                    .extracting(EntityMention::getTargetId, EntityMention::isViaBroadcast)
                    .endsWith(tuple(reached, true), tuple(namedLate, false))
                    .doesNotContain(tuple(leftOut, false), tuple(leftOut, true));
        }

        @Test
        @DisplayName("Neither the text nor the label or path of a target reaches a log argument")
        void privateValues_areNeverLogged() {
            // Arrange
            // The text has distinctive words and more people than the limit, so the limit is logged too.
            List<UUID> crowd = aCrowdOf(501);
            String text = "Zorb quarrel " + tokensOf(crowd) + " wibble";
            // One mention is new, one is kept and one is removed; labels and paths are distinctive too.
            UUID added = crowd.get(0);
            UUID kept = crowd.get(1);
            aProviderReading(MentionEntityType.USER, added, kept);
            givenStoredMentions(aStoredMention(kept, "Quillfeather"), aStoredMention(UUID.randomUUID(), "Xylograph"));

            // Act: the ticket is saved.
            service.syncMentions(aSaveOf(MentionEntityType.TICKET, text, List.of(), Set.of()));

            // Assert: the logger was called, and no value it received holds a private word.
            List<String> loggedValues = collectLoggedValues();
            assertThat(loggedValues).isNotEmpty();
            for (String loggedValue : loggedValues) {
                assertThat(loggedValue).doesNotContain("zorb", "quarrel", "wibble", "quillfeather", "marzipan",
                        "xylograph", "frobnitz");
            }
        }

        @Test
        @DisplayName("Past 500 targets in the text, people are kept first; users given beside the text come on top")
        void moreThanTheLimit_storesUsersFirst() {
            // Arrange
            // The text names the source and two tickets before 499 people.
            List<UUID> crowd = aCrowdOf(499);
            UUID firstTicket = UUID.randomUUID();
            UUID secondTicket = UUID.randomUUID();
            UUID extra = UUID.randomUUID();
            UUID reached = UUID.randomUUID();
            String text = entityToken(MentionEntityType.TICKET, sourceId)
                    + entityToken(MentionEntityType.TICKET, firstTicket)
                    + entityToken(MentionEntityType.TICKET, secondTicket) + tokensOf(crowd);
            // Everything is readable, so only the limit can leave a target out.
            List<UUID> everyone = new ArrayList<>(crowd);
            everyone.addAll(List.of(extra, reached));
            aProviderReading(MentionEntityType.USER, everyone.toArray(new UUID[0]));
            aProviderReading(MentionEntityType.TICKET, sourceId, firstTicket, secondTicket);
            when(appAccessQueryService.hasAppAccess(organizationId, actor.getId(), App.KAZAN)).thenReturn(true);

            // Act: the ticket is saved with an extra user and a broadcast.
            service.syncMentions(aSaveOf(MentionEntityType.TICKET, text, List.of(extra), Set.of(reached)));

            // Assert: all people and the first ticket fill the limit, and the extra and broadcast users follow.
            List<UUID> expectedTargets = new ArrayList<>(crowd);
            expectedTargets.addAll(List.of(firstTicket, extra, reached));
            verify(entityMentionRepository).saveAll(addedMentions.capture());
            assertThat(addedMentions.getValue()).extracting(EntityMention::getTargetId)
                    .containsExactlyElementsOf(expectedTargets);
        }

        @Test
        @DisplayName("Positions count from zero for each type and skip no number for a dropped target")
        void positions_countFromZeroPerTypeWithoutGaps() {
            // Arrange
            // People and tickets are mixed in the text, with an unreadable one of each between readable ones.
            UUID firstUser = UUID.randomUUID();
            UUID secondUser = UUID.randomUUID();
            UUID firstTicket = UUID.randomUUID();
            UUID secondTicket = UUID.randomUUID();
            aProviderReading(MentionEntityType.USER, firstUser, secondUser);
            aProviderReading(MentionEntityType.TICKET, firstTicket, secondTicket);
            when(appAccessQueryService.hasAppAccess(organizationId, actor.getId(), App.KAZAN)).thenReturn(true);
            String text = entityToken(MentionEntityType.TICKET, firstTicket) + userToken(firstUser)
                    + entityToken(MentionEntityType.TICKET, UUID.randomUUID()) + userToken(UUID.randomUUID())
                    + entityToken(MentionEntityType.TICKET, secondTicket) + userToken(secondUser);

            // Act: the ticket is saved.
            service.syncMentions(aSaveOf(MentionEntityType.TICKET, text, List.of(), Set.of()));

            // Assert: both types are numbered 0 and 1, in text order.
            verify(entityMentionRepository).saveAll(addedMentions.capture());
            assertThat(addedMentions.getValue())
                    .extracting(EntityMention::getTargetId, EntityMention::getPosition)
                    .containsExactly(tuple(firstUser, 0), tuple(secondUser, 1),
                            tuple(firstTicket, 0), tuple(secondTicket, 1));
        }

        @Test
        @DisplayName("The source is locked before the actor, the targets or the stored mentions are read")
        void sourceIsLocked_beforeAnythingIsRead() {
            // Arrange: the text names one readable ticket.
            UUID ticket = UUID.randomUUID();
            MentionProvider ticketProvider = aProviderReading(MentionEntityType.TICKET, ticket);
            when(appAccessQueryService.hasAppAccess(organizationId, actor.getId(), App.KAZAN)).thenReturn(true);

            // Act: the source is saved.
            service.syncMentions(aSaveOf(MentionEntityType.TICKET, entityToken(MentionEntityType.TICKET, ticket),
                    List.of(), Set.of()));

            // Assert: the lock names exactly this source, and every read comes after it.
            InOrder order = inOrder(entityMentionRepository, userQueryService, appAccessQueryService, ticketProvider);
            order.verify(entityMentionRepository)
                    .lockSource("entity-mentions:" + organizationId + ":TICKET:" + sourceId);
            order.verify(userQueryService).getUserEntityById(actor.getId());
            order.verify(appAccessQueryService).hasAppAccess(organizationId, actor.getId(), App.KAZAN);
            order.verify(ticketProvider).resolveReadable(actor, organizationId, Set.of(ticket));
            order.verify(entityMentionRepository).findByOrganizationIdAndSourceTypeAndSourceId(organizationId,
                    MentionEntityType.TICKET, sourceId);
        }

        @Test
        @DisplayName("An unknown actor fails the save, and no mention is read or changed")
        void unknownActor_failsTheSave() {
            // Arrange: the person who saves does not exist.
            UUID unknownActor = UUID.randomUUID();
            NotFoundException notFound = new NotFoundException();
            when(userQueryService.getUserEntityById(unknownActor)).thenThrow(notFound);
            MentionSyncCommand command = new MentionSyncCommand(organizationId, MentionEntityType.TICKET, sourceId,
                    unknownActor, userToken(UUID.randomUUID()), List.of(), Set.of());

            // Act and assert: the caller gets the failure itself.
            assertThatThrownBy(() -> service.syncMentions(command)).isSameAs(notFound);
            // Apart from the lock, the stored mentions were left alone.
            verify(entityMentionRepository).lockSource("entity-mentions:" + organizationId + ":TICKET:" + sourceId);
            verifyNoMoreInteractions(entityMentionRepository);
            verifyNoInteractions(mentionProviderRegistry);
        }

        @Test
        @DisplayName("A mention that stays is updated in place; only new ones are added and only unwanted ones removed")
        void mentionThatStays_isUpdatedInPlace() {
            // Arrange
            // The source has a mention that stays, once made by a broadcast, and one that is no longer wanted.
            UUID added = UUID.randomUUID();
            UUID kept = UUID.randomUUID();
            EntityMention keptMention = aStoredMention(kept, "Old label");
            EntityMention unwantedMention = aStoredMention(UUID.randomUUID(), "Unwanted");
            UUID firstAuthor = keptMention.getCreatedById();
            givenStoredMentions(keptMention, unwantedMention);
            aProviderReading(MentionEntityType.USER, added, kept);

            // Act: the new text names a new user and then the one who stays.
            service.syncMentions(aSaveOf(MentionEntityType.TICKET, userToken(added) + userToken(kept), List.of(),
                    Set.of()));

            // Assert: the stored mention itself has the new label, position and flag, and its first author.
            assertThat(keptMention)
                    .extracting(EntityMention::getTargetLabel, EntityMention::getPosition,
                            EntityMention::isViaBroadcast, EntityMention::getCreatedById)
                    .containsExactly("Marzipan " + kept, 1, false, firstAuthor);
            // It is neither stored again nor removed.
            verify(entityMentionRepository).saveAll(addedMentions.capture());
            assertThat(addedMentions.getValue()).extracting(EntityMention::getTargetId).containsExactly(added);
            verify(entityMentionRepository).deleteAll(List.of(unwantedMention));
            // Only the new user is announced, not the one who stays.
            verify(applicationEventPublisher).publishEvent(new MentionsAddedEvent(organizationId,
                    MentionEntityType.TICKET, sourceId, actor.getId(), List.of(added)));
        }

        @Test
        @DisplayName("Users named for the first time are announced together, in order, after their mentions are stored")
        void newlyNamedUsers_areAnnouncedOnceInOrder() {
            // Arrange
            // The text names two people and a ticket, one person is given beside it, and a broadcast reaches another.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            UUID extra = UUID.randomUUID();
            UUID reached = UUID.randomUUID();
            UUID ticket = UUID.randomUUID();
            aProviderReading(MentionEntityType.USER, first, second, extra, reached);
            aProviderReading(MentionEntityType.TICKET, ticket);
            when(appAccessQueryService.hasAppAccess(organizationId, actor.getId(), App.KAZAN)).thenReturn(true);
            String text = userToken(first) + entityToken(MentionEntityType.TICKET, ticket) + userToken(second);

            // Act: the ticket is saved.
            service.syncMentions(aSaveOf(MentionEntityType.TICKET, text, List.of(extra), Set.of(reached)));

            // Assert: one announcement follows the storing and lists only the people who were named.
            InOrder order = inOrder(entityMentionRepository, applicationEventPublisher);
            order.verify(entityMentionRepository).saveAll(anyCollection());
            order.verify(applicationEventPublisher).publishEvent(new MentionsAddedEvent(organizationId,
                    MentionEntityType.TICKET, sourceId, actor.getId(), List.of(first, second, extra)));
            verifyNoMoreInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A save that adds only broadcast users and other kinds of targets announces nobody")
        void onlyBroadcastUsersAndOtherTargets_areNotAnnounced() {
            // Arrange: a broadcast reaches one person, and the text names one ticket.
            UUID reached = UUID.randomUUID();
            UUID ticket = UUID.randomUUID();
            aProviderReading(MentionEntityType.USER, reached);
            aProviderReading(MentionEntityType.TICKET, ticket);
            when(appAccessQueryService.hasAppAccess(organizationId, actor.getId(), App.KAZAN)).thenReturn(true);

            // Act: the ticket is saved.
            service.syncMentions(aSaveOf(MentionEntityType.TICKET, entityToken(MentionEntityType.TICKET, ticket),
                    List.of(), Set.of(reached)));

            // Assert: both mentions are stored, and nobody is announced.
            verify(entityMentionRepository).saveAll(addedMentions.capture());
            assertThat(addedMentions.getValue()).extracting(EntityMention::getTargetId)
                    .containsExactly(ticket, reached);
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("Someone already mentioned is not announced again, also when a broadcast had reached them before")
        void userAlreadyMentioned_isNotAnnouncedAgain() {
            // Arrange
            // An earlier broadcast stored a mention of the person whom the text now names.
            UUID kept = UUID.randomUUID();
            givenStoredMentions(aStoredMention(kept, "Old label"));
            aProviderReading(MentionEntityType.USER, kept);
            MentionSyncCommand save = aSaveOf(MentionEntityType.TICKET, userToken(kept), List.of(), Set.of());

            // Act: the ticket is saved, and then saved again without a change.
            service.syncMentions(save);
            service.syncMentions(save);

            // Assert: neither the changed nor the identical save announces anyone.
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    /** A save of the source by the actor, with this text and these users given beside it. */
    private MentionSyncCommand aSaveOf(MentionEntityType sourceType, String text, List<UUID> extraUsers,
                                       Set<UUID> broadcastUsers) {
        return new MentionSyncCommand(organizationId, sourceType, sourceId, actor.getId(), text, extraUsers,
                broadcastUsers);
    }

    /** The provider of the type, through which the actor may read only these targets. */
    private MentionProvider aProviderReading(MentionEntityType type, UUID... readableTargets) {
        Map<UUID, MentionTargetSummary> summaries = new HashMap<>();
        for (UUID target : readableTargets) {
            summaries.put(target, new MentionTargetSummary(type, target, "Marzipan " + target, "/frobnitz"));
        }
        MentionProvider provider = mock(MentionProvider.class);
        when(mentionProviderRegistry.findProvider(type)).thenReturn(provider);
        when(provider.resolveReadable(same(actor), eq(organizationId), anyCollection())).thenReturn(summaries);
        return provider;
    }

    /** A mention of a user that an earlier author's broadcast stored for the ticket. */
    private EntityMention aStoredMention(UUID userId, String label) {
        return EntityMention.builder().id(UUID.randomUUID()).organizationId(organizationId)
                .sourceType(MentionEntityType.TICKET).sourceId(sourceId)
                .targetType(MentionEntityType.USER).targetId(userId)
                .createdById(UUID.randomUUID()).targetLabel(label).position(7).viaBroadcast(true).build();
    }

    private void givenStoredMentions(EntityMention... mentions) {
        when(entityMentionRepository.findByOrganizationIdAndSourceTypeAndSourceId(organizationId,
                MentionEntityType.TICKET, sourceId)).thenReturn(List.of(mentions));
    }

    private static List<UUID> aCrowdOf(int size) {
        List<UUID> crowd = new ArrayList<>();
        for (int person = 0; person < size; person++) {
            crowd.add(UUID.randomUUID());
        }
        return crowd;
    }

    private static String tokensOf(List<UUID> users) {
        StringBuilder tokens = new StringBuilder();
        for (UUID user : users) {
            tokens.append(userToken(user));
        }
        return tokens.toString();
    }

    private List<String> collectLoggedValues() {
        List<String> loggedValues = new ArrayList<>();
        for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
            for (Object argument : invocation.getArguments()) {
                loggedValues.add(String.valueOf(argument).toLowerCase(Locale.ROOT));
            }
        }
        return loggedValues;
    }
}
