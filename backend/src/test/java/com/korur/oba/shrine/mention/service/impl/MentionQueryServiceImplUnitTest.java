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
import java.util.HashMap;
import java.util.HashSet;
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
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.dto.request.MentionedInQueryRequest;
import com.korur.oba.shrine.mention.dto.response.MentionSourceResponse;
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
 * unreadable target before any mention row is read.
 *
 * Bigger picture:
 * Readability is decided by the provider of each type, scoped to the caller's organization, so a source of
 * another organization or a deleted source never shows in the list.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Listing where an object is mentioned")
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
    private TestUserProvider provider;

    // Serves the compliance policy type, which belongs to an app; it must stay unasked for a closed app.
    private TestCompliancePolicyProvider compliancePolicyProvider;

    // The acting user.
    private User user;

    // The service under test.
    private MentionQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        user = User.builder().build();
        provider = new TestUserProvider();
        provider.makeReadable(organizationId, targetId);
        compliancePolicyProvider = new TestCompliancePolicyProvider();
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
     * Serves the USER type from a readable set per organization that a test can change, and records the
     * organization and ids of every call.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private static final class TestUserProvider implements MentionProvider {

        private final Map<UUID, Set<UUID>> readableByOrganization = new HashMap<>();
        private final List<UUID> recordedOrganizations = new ArrayList<>();
        private final List<List<UUID>> recordedIds = new ArrayList<>();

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
            return MentionEntityType.USER;
        }

        @Override
        public List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount) {
            return List.of();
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
                    result.put(id, new MentionTargetSummary(MentionEntityType.USER, id, "User " + id, ""));
                }
            }
            return result;
        }

        @Override
        public Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds) {
            return Set.of();
        }
    }

    /**
     * Serves the COMPLIANCE_POLICY type with nothing readable, and records the ids of every call so a case can
     * show that USER mentions never reach it.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private static final class TestCompliancePolicyProvider implements MentionProvider {

        private final List<List<UUID>> recordedIds = new ArrayList<>();

        @Override
        public MentionEntityType type() {
            return MentionEntityType.COMPLIANCE_POLICY;
        }

        @Override
        public List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount) {
            return List.of();
        }

        @Override
        public Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids) {
            recordedIds.add(new ArrayList<>(ids));
            return new HashMap<>();
        }

        @Override
        public Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds) {
            return Set.of();
        }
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
