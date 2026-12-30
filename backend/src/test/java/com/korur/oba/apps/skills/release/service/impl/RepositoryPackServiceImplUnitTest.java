package com.korur.oba.apps.skills.release.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.pack.service.PackService;
import com.korur.oba.apps.skills.release.dto.internal.ComposedFileInternal;
import com.korur.oba.apps.skills.release.dto.internal.CompositionInternal;
import com.korur.oba.apps.skills.release.dto.internal.PackMountInternal;
import com.korur.oba.apps.skills.release.dto.request.PackRequiredRequest;
import com.korur.oba.apps.skills.release.dto.request.RepositoryPackItemRequest;
import com.korur.oba.apps.skills.release.dto.request.RepositoryPackUpdateRequest;
import com.korur.oba.apps.skills.release.dto.response.RepositoryPackEntryResponse;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.release.entity.RepositoryPack;
import com.korur.oba.apps.skills.release.helper.Composer;
import com.korur.oba.apps.skills.release.mapper.ReleaseMapper;
import com.korur.oba.apps.skills.release.repository.ReleaseRepository;
import com.korur.oba.apps.skills.release.repository.RepositoryPackRepository;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.release.service.ReleaseService;
import com.korur.oba.apps.skills.release.service.RepositoryPackQueryService;
import com.korur.oba.apps.skills.release.validator.ReleaseValidator;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.release.dto.embedded.PackVersionEntry;
import com.korur.oba.apps.skills.release.dto.response.RepositoryCreateResponse;
import com.korur.oba.apps.skills.repository.dto.request.RepositoryCreateRequest;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.repository.service.RepositoryService;
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.validation.enums.ViolationRule;
import com.korur.oba.apps.skills.validation.service.ValidationQueryService;
import com.korur.oba.apps.skills.version.entity.Version;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RepositoryPackServiceImplUnitTest {

    @Mock
    private RepositoryPackRepository repositoryPackRepository;
    @Mock
    private ReleaseRepository releaseRepository;
    @Mock
    private Composer composer;
    @Mock
    private ReleaseService releaseService;
    @Mock
    private ValidationQueryService validationQueryService;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private PackQueryService packQueryService;
    @Mock
    private PackService packService;
    @Mock
    private ReleaseQueryService releaseQueryService;
    @Mock
    private RepositoryPackQueryService repositoryPackQueryService;
    @Mock
    private RepositoryService repositoryService;
    @Mock
    private ReleaseMapper releaseMapper;
    @Mock
    private ReleaseValidator releaseValidator;
    @Mock
    private LoggingService loggingService;

    private RepositoryPackServiceImpl service;
    private UUID organizationId;
    private UUID repositoryId;
    private User actor;
    private Pack low;
    private Pack high;

    @BeforeEach
    void setUp() {
        service = new RepositoryPackServiceImpl(repositoryPackRepository, releaseRepository, composer, releaseService,
                releaseQueryService, repositoryPackQueryService, validationQueryService, repositoryQueryService,
                repositoryService, packQueryService, packService, releaseMapper, releaseValidator, loggingService);
        organizationId = UUID.randomUUID();
        repositoryId = UUID.randomUUID();
        actor = User.builder().id(UUID.randomUUID()).build();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID lowId = first.compareTo(second) < 0 ? first : second;
        UUID highId = lowId == first ? second : first;
        low = Pack.builder().id(lowId).organizationId(organizationId).name("low").currentVersionId(UUID.randomUUID()).build();
        high = Pack.builder().id(highId).organizationId(organizationId).name("high").currentVersionId(UUID.randomUUID()).build();
        lenient().doThrow(new ValidationException(ExceptionValidationError.VALIDATION))
                .when(validationQueryService).requireValid(argThat(violations -> violations != null && !violations.isEmpty()));
        lenient().when(packQueryService.getEntitiesByIds(eq(organizationId), any())).thenReturn(List.of(low, high));
        // Without required packs the composed order is the listed order.
        lenient().when(repositoryPackQueryService.getComposedPacks(eq(organizationId), any())).thenAnswer(invocation -> {
            List<PackMountInternal> packsChosenByOwner = invocation.getArgument(1);
            return packsChosenByOwner.stream().map(chosenPack -> entry(chosenPack.packId().equals(low.getId()) ? low : high, chosenPack.rootPath())).toList();
        });
    }

    private void storedOrder(Pack... packs) {
        List<RepositoryPack> rows = new ArrayList<>();
        for (int position = 0; position < packs.length; position++) {
            rows.add(RepositoryPack.builder().repositoryId(repositoryId).packId(packs[position].getId()).position(position).build());
        }
        when(repositoryPackRepository.findByRepositoryIdOrderByPositionAsc(repositoryId)).thenReturn(rows);
    }

    private static RepositoryPackEntryResponse entry(Pack pack, String rootPath) {
        return new RepositoryPackEntryResponse(pack.getId(), pack.getName(), null, pack.getCurrentVersionId(), false, rootPath, null, null);
    }

    private static RepositoryPackUpdateRequest request(UUID... packIds) {
        return new RepositoryPackUpdateRequest(Arrays.stream(packIds).map(id -> new RepositoryPackItemRequest(id, null)).toList());
    }

    private static List<PackMountInternal> atRoot(UUID... packIds) {
        return Arrays.stream(packIds).map(PackMountInternal::atRoot).toList();
    }

    private CompositionInternal composition(List<Version> versions) {
        return new CompositionInternal(repositoryId, List.of(), List.of(), versions, null, List.of(), List.of(), List.of(), Map.of());
    }

    @Test
    void replacePacks_unchangedOrder_releasesNothing() {
        storedOrder(high, low);

        service.replacePacks(actor, organizationId, repositoryId, request(high.getId(), low.getId()));

        verify(repositoryPackRepository, never()).deleteByRepositoryId(any());
        verify(releaseService, never()).releaseRepository(any(), any(), any());
        verify(releaseMapper).toPackResponse(eq(repositoryId), eq(List.of(entry(high, null), entry(low, null))), any());
    }

    @Test
    void replacePacks_newOrder_locksTouchedPacksInIdOrderThenSavesAndReleasesWithTheFirstComposedVersion() {
        storedOrder(high);
        UUID rootVersionId = UUID.randomUUID();
        CompositionInternal after = composition(List.of(Version.builder().id(rootVersionId).build()));
        when(composer.compose(organizationId, repositoryId, atRoot(high.getId(), low.getId()), Map.of())).thenReturn(after);
        when(validationQueryService.validateComposition(after.toCandidate())).thenReturn(List.of());
        Release release = Release.builder().id(UUID.randomUUID()).build();
        when(releaseService.releaseRepository(organizationId, repositoryId, rootVersionId)).thenReturn(Optional.of(release));

        service.replacePacks(actor, organizationId, repositoryId, request(high.getId(), low.getId()));

        InOrder order = inOrder(releaseService, repositoryPackRepository);
        order.verify(releaseService).lockOwner(low.getId());
        order.verify(releaseService).lockOwner(high.getId());
        order.verify(releaseService).lockReleases(repositoryId);
        order.verify(repositoryPackRepository).deleteByRepositoryId(repositoryId);
        ArgumentCaptor<List<RepositoryPack>> rows = ArgumentCaptor.captor();
        order.verify(repositoryPackRepository).saveAll(rows.capture());
        order.verify(releaseService).releaseRepository(organizationId, repositoryId, rootVersionId);
        assertEquals(List.of(high.getId(), low.getId()), rows.getValue().stream().map(RepositoryPack::getPackId).toList());
        assertEquals(List.of(0, 1), rows.getValue().stream().map(RepositoryPack::getPosition).toList());
        verify(releaseMapper).toPackResponse(repositoryId, List.of(entry(high, null), entry(low, null)), release);
    }

    @Test
    void replacePacks_onePack_namesItsComposedVersion() {
        storedOrder();
        Version composed = Version.builder().id(UUID.randomUUID()).build();
        when(composer.compose(organizationId, repositoryId, atRoot(low.getId()), Map.of())).thenReturn(composition(List.of(composed)));
        when(validationQueryService.validateComposition(any())).thenReturn(List.of());

        service.replacePacks(actor, organizationId, repositoryId, request(low.getId()));

        verify(releaseService).releaseRepository(organizationId, repositoryId, composed.getId());
    }

    @Test
    void replacePacks_compositionViolation_savesNothing() {
        storedOrder();
        when(composer.compose(eq(organizationId), eq(repositoryId), anyList(), eq(Map.of()))).thenReturn(composition(List.of()));
        when(validationQueryService.validateComposition(any()))
                .thenReturn(List.of(Violation.ofRepository(repositoryId, "AGENTS.md", ViolationRule.SYMLINK_DANGLING, "dangling")));

        assertThrows(ValidationException.class, () -> service.replacePacks(actor, organizationId, repositoryId,
                request(low.getId())));

        verify(repositoryPackRepository, never()).deleteByRepositoryId(any());
        verify(releaseService, never()).releaseRepository(any(), any(), any());
    }

    @Test
    void replacePacks_unknownPack_throwsNotFoundException() {
        storedOrder();
        UUID unknown = UUID.randomUUID();

        assertThrows(NotFoundException.class, () -> service.replacePacks(actor, organizationId, repositoryId,
                request(low.getId(), unknown)));

        verify(repositoryPackRepository, never()).saveAll(any());
    }

    @Test
    void replacePacks_packListedTwice_throwsValidationException() {
        storedOrder();

        assertThrows(ValidationException.class, () -> service.replacePacks(actor, organizationId, repositoryId,
                request(low.getId(), low.getId())));

        verify(validationQueryService).requireValid(argThat(violations -> violations.size() == 1
                && violations.get(0).rule() == ViolationRule.PACK_DUPLICATE));
        verify(composer, never()).compose(any(), any(), anyList(), any());
    }

    private CompositionInternal withFile(UUID forRepository, String path) {
        return new CompositionInternal(forRepository, List.of(new ComposedFileInternal(path, FileMode.FILE, "sha", 10, null, true, low.getId(),
                low.getCurrentVersionId(), null, null)), List.of(), List.of(), null, List.of(), List.of(), List.of(), Map.of());
    }

    @Test
    void setPackRequired_unchangedFlag_writesAndReleasesNothing() {
        low.setRequired(true);
        when(packQueryService.getLiveEntityById(organizationId, low.getId())).thenReturn(low);

        service.setPackRequired(actor, organizationId, low.getId(), new PackRequiredRequest(true));

        verify(packService, never()).setRequired(any(), any(), anyBoolean());
        verify(releaseService, never()).releaseRepository(any(), any(), any());
        verify(releaseMapper).toPackRequiredResponse(low.getId(), true, 0);
    }

    @Test
    void setPackRequired_changedFlag_locksThenReleasesOnlyTheRepositoriesWhoseCompositionChanged() {
        UUID other = UUID.randomUUID();
        when(packQueryService.getLiveEntityById(organizationId, low.getId())).thenReturn(low);
        when(releaseQueryService.getActiveRepositoryIds(organizationId)).thenReturn(List.of(repositoryId, other));
        CompositionInternal before = composition(List.of());
        CompositionInternal after = withFile(repositoryId, ".agents/rules/guardrails/english.md");
        when(composer.compose(organizationId, repositoryId, Map.of())).thenReturn(before, after);
        when(composer.compose(organizationId, other, Map.of())).thenReturn(composition(List.of()), composition(List.of()));
        when(validationQueryService.validateComposition(after.toCandidate())).thenReturn(List.of());
        when(releaseService.releaseRepository(organizationId, repositoryId, low.getCurrentVersionId()))
                .thenReturn(Optional.of(Release.builder().id(UUID.randomUUID()).build()));

        service.setPackRequired(actor, organizationId, low.getId(), new PackRequiredRequest(true));

        InOrder order = inOrder(releaseService, packService);
        order.verify(releaseService).lockOwner(low.getId());
        order.verify(releaseService).lockReleases(repositoryId);
        order.verify(releaseService).lockReleases(other);
        order.verify(packService).setRequired(organizationId, low.getId(), true);
        order.verify(releaseService).releaseRepository(organizationId, repositoryId, low.getCurrentVersionId());
        verify(releaseService, never()).releaseRepository(organizationId, other, low.getCurrentVersionId());
        verify(releaseMapper).toPackRequiredResponse(low.getId(), true, 1);
    }

    @Test
    void setPackRequired_brokenComposition_throwsValidationExceptionAndReleasesNothing() {
        when(packQueryService.getLiveEntityById(organizationId, low.getId())).thenReturn(low);
        when(releaseQueryService.getActiveRepositoryIds(organizationId)).thenReturn(List.of(repositoryId));
        when(composer.compose(organizationId, repositoryId, Map.of()))
                .thenReturn(composition(List.of()), withFile(repositoryId, ".agents/rules/guardrails/no-secrets.md"));
        when(validationQueryService.validateComposition(any())).thenReturn(List.of(Violation.ofRepository(repositoryId,
                ".agents/rules/guardrails/no-secrets.md", ViolationRule.HOOK_SCRIPT_MISSING, "script missing")));

        assertThrows(ValidationException.class, () -> service.setPackRequired(actor, organizationId, low.getId(),
                new PackRequiredRequest(true)));

        verify(releaseService, never()).releaseRepository(any(), any(), any());
    }

    @Test
    void setPackRequired_descendantOverridesAnItem_throwsItemLockedAndWritesNothing() {
        when(packQueryService.getLiveEntityById(organizationId, low.getId())).thenReturn(low);
        List<Violation> overrides = List.of(new Violation(".agents/rules/core.md", ViolationRule.OVERRIDE_LOCKED, "locked", null,
                List.of(low.getId(), UUID.randomUUID())));
        when(releaseQueryService.getLockedOverrides(organizationId, low.getId())).thenReturn(overrides);
        ValidationException refusal = new ValidationException(ExceptionDomainSkillsError.ITEM_LOCKED, Map.of());
        doThrow(refusal).when(validationQueryService).requireValid(overrides);

        ValidationException exception = assertThrows(ValidationException.class, () -> service.setPackRequired(actor,
                organizationId, low.getId(), new PackRequiredRequest(true)));

        assertEquals(refusal, exception);
        verify(packService, never()).setRequired(any(), any(), anyBoolean());
        verify(releaseService, never()).releaseRepository(any(), any(), any());
    }

    private static final RepositoryCreateRequest CREATE = new RepositoryCreateRequest("https://github.com/o/r", null, null);

    /** The repository the connect adds: ACTIVE, under the test's repository id. */
    private RepositoryResponse aConnectedRepository() {
        return new RepositoryResponse(repositoryId, "r", "github.com/o/r", null, RepositoryStatus.ACTIVE, null, null);
    }

    /** The organization requires these packs and lists them in the reverse of id order. */
    private void anOrganizationWhoseRequiredPacksAre(Pack... requiredPacks) {
        List<UUID> requiredPacksInReverseIdOrder = new ArrayList<>();
        // Every required pack is listed.
        for (Pack requiredPack : requiredPacks) {
            requiredPacksInReverseIdOrder.add(requiredPack.getId());
        }
        // Listed in the reverse of id order, so a test proves the service sorts before locking.
        requiredPacksInReverseIdOrder.sort(Comparator.reverseOrder());
        when(packQueryService.getRequiredPackIds(organizationId)).thenReturn(requiredPacksInReverseIdOrder);
    }

    /** The connect adds the repository, which composes into the given composition, and that composition breaks no rule. */
    private void theNewRepositoryComposesInto(CompositionInternal composition) {
        when(repositoryService.createRepository(actor, organizationId, CREATE)).thenReturn(aConnectedRepository());
        when(composer.compose(organizationId, repositoryId, List.of(), Map.of())).thenReturn(composition);
        when(validationQueryService.validateComposition(composition.toCandidate())).thenReturn(List.of());
    }

    /** A connect request for the remote that chooses these packs, each at the root, in this order. */
    private RepositoryCreateRequest aConnectChoosing(UUID... packIds) {
        List<RepositoryPackItemRequest> chosenPacks = new ArrayList<>();
        // Every chosen pack goes at the root.
        for (UUID packId : packIds) {
            chosenPacks.add(new RepositoryPackItemRequest(packId, null));
        }
        return new RepositoryCreateRequest("https://github.com/o/r", null, chosenPacks);
    }

    /** The connect adds the repository, which composes the given chosen packs into the given composition, and that composition breaks no rule. */
    private void newRepositoryIsComposedFromChosenPacks(RepositoryCreateRequest request, List<PackMountInternal> packsChosenByOwner,
            CompositionInternal composition) {
        when(repositoryService.createRepository(actor, organizationId, request)).thenReturn(aConnectedRepository());
        when(composer.compose(organizationId, repositoryId, packsChosenByOwner, Map.of())).thenReturn(composition);
        when(validationQueryService.validateComposition(composition.toCandidate())).thenReturn(List.of());
    }

    @Nested
    @DisplayName("Connecting a repository with its first release")
    class CreateRepository {

        @Test
        @DisplayName("The required packs are locked in id order before the repository is added, so a concurrent approval sees it whole")
        void requiredPacks_areLockedInIdOrderBeforeTheRepositoryIsAdded() {
            // Arrange
            // The organization requires two approved packs, listed in the reverse of id order.
            anOrganizationWhoseRequiredPacksAre(low, high);
            // The new repository composes into one approved version, which its first release names.
            UUID firstComposedVersion = UUID.randomUUID();
            theNewRepositoryComposesInto(composition(List.of(Version.builder().id(firstComposedVersion).build())));
            when(releaseService.releaseRepository(organizationId, repositoryId, firstComposedVersion))
                    .thenReturn(Optional.of(Release.builder().id(UUID.randomUUID()).number(1).build()));

            // Act: the owner connects the repository.
            service.createRepository(actor, organizationId, CREATE);

            // Assert: both required packs are locked, lowest id first, before the repository is added; its releases are locked before its first release is written.
            InOrder lockOrder = inOrder(releaseService, repositoryService);
            lockOrder.verify(releaseService).lockOwner(low.getId());
            lockOrder.verify(releaseService).lockOwner(high.getId());
            lockOrder.verify(repositoryService).createRepository(actor, organizationId, CREATE);
            lockOrder.verify(releaseService).lockReleases(repositoryId);
            lockOrder.verify(releaseService).releaseRepository(organizationId, repositoryId, firstComposedVersion);
        }

        @Test
        @DisplayName("The first release names the approved version of the deepest required pack as its cause")
        void firstRelease_namesTheDeepestApprovedRootVersionAsItsCause() {
            // Arrange
            // The organization requires two approved packs.
            anOrganizationWhoseRequiredPacksAre(low, high);
            // Both sit at the root of the new repository, the second one deeper than the first.
            UUID shallowerApprovedVersion = UUID.randomUUID();
            UUID deepestApprovedVersion = UUID.randomUUID();
            CompositionInternal composition = new CompositionInternal(repositoryId, List.of(), List.of(),
                    List.of(Version.builder().id(UUID.randomUUID()).build()), null, List.of(), List.of(),
                    List.of(new PackVersionEntry(low.getId(), shallowerApprovedVersion, null),
                            new PackVersionEntry(high.getId(), deepestApprovedVersion, null)),
                    Map.of());
            theNewRepositoryComposesInto(composition);
            // Release 1 is written when it names the deepest approved version.
            Release firstRelease = Release.builder().id(UUID.randomUUID()).number(1).build();
            when(releaseService.releaseRepository(organizationId, repositoryId, deepestApprovedVersion)).thenReturn(Optional.of(firstRelease));
            RepositoryCreateResponse expectedAnswer = new RepositoryCreateResponse(aConnectedRepository(), null);
            when(releaseMapper.toCreateResponse(aConnectedRepository(), firstRelease)).thenReturn(expectedAnswer);

            // Act: the owner connects the repository.
            RepositoryCreateResponse connectedRepository = service.createRepository(actor, organizationId, CREATE);

            // Assert: the owner gets the repository with release 1, which names the deepest approved version.
            assertEquals(expectedAnswer, connectedRepository);
            verify(releaseService).releaseRepository(organizationId, repositoryId, deepestApprovedVersion);
        }

        @Test
        @DisplayName("Without an approved version at the root, the first release names the first composed version as its cause")
        void noApprovedRootVersion_firstReleaseNamesTheFirstComposedVersion() {
            // Arrange
            // The organization requires one approved pack.
            anOrganizationWhoseRequiredPacksAre(low);
            // The composition names no version at the root, only a composed one.
            UUID firstComposedVersion = UUID.randomUUID();
            theNewRepositoryComposesInto(composition(List.of(Version.builder().id(firstComposedVersion).build())));
            when(releaseService.releaseRepository(organizationId, repositoryId, firstComposedVersion))
                    .thenReturn(Optional.of(Release.builder().id(UUID.randomUUID()).build()));

            // Act: the owner connects the repository.
            service.createRepository(actor, organizationId, CREATE);

            // Assert: the first release names the first composed version.
            verify(releaseService).releaseRepository(organizationId, repositoryId, firstComposedVersion);
        }

        @Test
        @DisplayName("When nothing is approved, the connect is refused after the composed packs are locked, and nothing is added")
        void nothingApproved_isRefusedAfterTheLocksAndNothingIsAdded() {
            // Arrange
            // The organization requires two packs.
            anOrganizationWhoseRequiredPacksAre(low, high);
            // Neither they nor their ancestors have an approved version, so the connect is refused.
            ConflictException nothingApproved = new ConflictException(ExceptionDomainSkillsError.RELEASE_NOTHING_APPROVED);
            doThrow(nothingApproved).when(releaseValidator)
                    .ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId, Set.of(low.getId(), high.getId()));

            // Act: the owner connects the repository.
            ConflictException refusal = assertThrows(ConflictException.class, () -> service.createRepository(actor, organizationId, CREATE));

            // Assert: the owner gets the refusal after both packs were locked, and no repository or release is written.
            assertSame(nothingApproved, refusal);
            InOrder refusalOrder = inOrder(releaseService, releaseValidator);
            refusalOrder.verify(releaseService).lockOwner(low.getId());
            refusalOrder.verify(releaseService).lockOwner(high.getId());
            refusalOrder.verify(releaseValidator).ensureAtLeastOnePackOfFirstReleaseIsApproved(any(), any(), any());
            verify(repositoryService, never()).createRepository(any(), any(), any());
            verify(releaseService, never()).lockReleases(any());
            verify(releaseService, never()).releaseRepository(any(), any(), any());
        }

        @Test
        @DisplayName("A composition that breaks a rule is refused and no release is written")
        void compositionThatBreaksARule_isRefusedWithoutARelease() {
            // Arrange
            // The organization requires one approved pack, and the connect adds the repository.
            anOrganizationWhoseRequiredPacksAre(low);
            when(repositoryService.createRepository(actor, organizationId, CREATE)).thenReturn(aConnectedRepository());
            when(composer.compose(organizationId, repositoryId, List.of(), Map.of())).thenReturn(composition(List.of()));
            // Its composition holds a dangling link.
            when(validationQueryService.validateComposition(any()))
                    .thenReturn(List.of(Violation.ofRepository(repositoryId, "AGENTS.md", ViolationRule.SYMLINK_DANGLING, "dangling")));

            // Act: the owner connects the repository.
            assertThrows(ValidationException.class, () -> service.createRepository(actor, organizationId, CREATE));

            // Assert: no release is written.
            verify(releaseService, never()).releaseRepository(any(), any(), any());
        }

        @Test
        @DisplayName("When no release is written despite an approved version, the connect fails as an unexpected error")
        void releaseNotWritten_failsAsAnUnexpectedError() {
            // Arrange
            // The organization requires one approved pack, and the new repository composes into an approved version.
            anOrganizationWhoseRequiredPacksAre(low);
            UUID firstComposedVersion = UUID.randomUUID();
            theNewRepositoryComposesInto(composition(List.of(Version.builder().id(firstComposedVersion).build())));
            // Yet no release is written for it.
            when(releaseService.releaseRepository(organizationId, repositoryId, firstComposedVersion)).thenReturn(Optional.empty());

            // Act: the owner connects the repository.
            InternalServerErrorException failure = assertThrows(InternalServerErrorException.class, () -> service.createRepository(actor, organizationId, CREATE));

            // Assert: the connect fails as an unexpected error, which rolls the repository back.
            assertEquals(ExceptionInternalError.UNEXPECTED.getCode(), failure.getErrorCode());
        }

        @Test
        @DisplayName("The required and the chosen packs are locked together in id order before the repository is added")
        void requiredAndChosenPacks_areLockedTogetherInIdOrderBeforeTheRepositoryIsAdded() {
            // Arrange
            // The organization requires the pack with the higher id, and the owner chooses the one with the lower id.
            anOrganizationWhoseRequiredPacksAre(high);
            RepositoryCreateRequest request = aConnectChoosing(low.getId());
            UUID firstComposedVersion = UUID.randomUUID();
            newRepositoryIsComposedFromChosenPacks(request, atRoot(low.getId()),
                    composition(List.of(Version.builder().id(firstComposedVersion).build())));
            when(releaseService.releaseRepository(organizationId, repositoryId, firstComposedVersion))
                    .thenReturn(Optional.of(Release.builder().id(UUID.randomUUID()).number(1).build()));

            // Act: the owner connects the repository with the chosen pack.
            service.createRepository(actor, organizationId, request);

            // Assert: the lower id is locked first, both before the repository is added, and the approved check sees both.
            InOrder lockOrder = inOrder(releaseService, releaseValidator, repositoryService);
            lockOrder.verify(releaseService).lockOwner(low.getId());
            lockOrder.verify(releaseService).lockOwner(high.getId());
            lockOrder.verify(releaseValidator).ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId, Set.of(low.getId(), high.getId()));
            lockOrder.verify(repositoryService).createRepository(actor, organizationId, request);
        }

        @Test
        @DisplayName("A pack that is both required and chosen is locked once")
        void packBothRequiredAndChosen_isLockedOnce() {
            // Arrange: the organization requires a pack that the owner also chooses.
            anOrganizationWhoseRequiredPacksAre(low);
            RepositoryCreateRequest request = aConnectChoosing(low.getId());
            UUID firstComposedVersion = UUID.randomUUID();
            newRepositoryIsComposedFromChosenPacks(request, atRoot(low.getId()),
                    composition(List.of(Version.builder().id(firstComposedVersion).build())));
            when(releaseService.releaseRepository(organizationId, repositoryId, firstComposedVersion))
                    .thenReturn(Optional.of(Release.builder().id(UUID.randomUUID()).number(1).build()));

            // Act: the owner connects the repository.
            service.createRepository(actor, organizationId, request);

            // Assert: the pack is locked once and the approved check sees it once.
            verify(releaseService, times(1)).lockOwner(low.getId());
            verify(releaseValidator).ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId, Set.of(low.getId()));
        }

        @Test
        @DisplayName("The chosen packs are saved in request order and composed in that order")
        void chosenPacks_areSavedInRequestOrderAndComposedInThatOrder() {
            // Arrange
            // The owner chooses the higher-id pack at the root and the lower-id pack in a folder.
            RepositoryCreateRequest request = new RepositoryCreateRequest("https://github.com/o/r", null,
                    List.of(new RepositoryPackItemRequest(high.getId(), null), new RepositoryPackItemRequest(low.getId(), "services/api")));
            List<PackMountInternal> packsChosenByOwner = List.of(PackMountInternal.atRoot(high.getId()), new PackMountInternal(low.getId(), "services/api"));
            UUID firstComposedVersion = UUID.randomUUID();
            newRepositoryIsComposedFromChosenPacks(request, packsChosenByOwner, composition(List.of(Version.builder().id(firstComposedVersion).build())));
            when(releaseService.releaseRepository(organizationId, repositoryId, firstComposedVersion))
                    .thenReturn(Optional.of(Release.builder().id(UUID.randomUUID()).number(1).build()));

            // Act: the owner connects the repository.
            service.createRepository(actor, organizationId, request);

            // Assert: the rows are written after the repository, in request order with their folders, and compose receives the same chosen packs.
            InOrder writeOrder = inOrder(repositoryService, releaseService, repositoryPackRepository, composer);
            writeOrder.verify(repositoryService).createRepository(actor, organizationId, request);
            writeOrder.verify(releaseService).lockReleases(repositoryId);
            writeOrder.verify(repositoryPackRepository).deleteByRepositoryId(repositoryId);
            ArgumentCaptor<List<RepositoryPack>> rows = ArgumentCaptor.captor();
            writeOrder.verify(repositoryPackRepository).saveAll(rows.capture());
            writeOrder.verify(composer).compose(organizationId, repositoryId, packsChosenByOwner, Map.of());
            assertEquals(List.of(high.getId(), low.getId()), rows.getValue().stream().map(RepositoryPack::getPackId).toList());
            assertEquals(List.of(0, 1), rows.getValue().stream().map(RepositoryPack::getPosition).toList());
            assertEquals(Arrays.asList(null, "services/api"), rows.getValue().stream().map(RepositoryPack::getRootPath).toList());
        }

        @Test
        @DisplayName("A chosen pack the organization does not have is refused as not found before anything is checked or written")
        void unknownChosenPack_isRefusedAsNotFoundAndNoRepositoryIsAdded() {
            // Arrange: the owner chooses a pack id the organization does not have.
            RepositoryCreateRequest request = aConnectChoosing(UUID.randomUUID());

            // Act: the owner connects the repository.
            assertThrows(NotFoundException.class, () -> service.createRepository(actor, organizationId, request));

            // Assert: the refusal comes before the approved check, and no repository or pack row is written.
            verify(releaseValidator, never()).ensureAtLeastOnePackOfFirstReleaseIsApproved(any(), any(), any());
            verify(repositoryService, never()).createRepository(any(), any(), any());
            verify(repositoryPackRepository, never()).saveAll(any());
        }

        @Test
        @DisplayName("A deleted chosen pack is refused as not found")
        void deletedChosenPack_isRefusedAsNotFound() {
            // Arrange: the owner chooses a pack that was deleted.
            low.setDeletedAt(Instant.now());
            RepositoryCreateRequest request = aConnectChoosing(low.getId());

            // Act: the owner connects the repository.
            assertThrows(NotFoundException.class, () -> service.createRepository(actor, organizationId, request));

            // Assert: no repository is added.
            verify(repositoryService, never()).createRepository(any(), any(), any());
        }

        @Test
        @DisplayName("A pack chosen twice is refused as a duplicate and no repository is added")
        void packChosenTwice_isRefusedAsADuplicateAndNoRepositoryIsAdded() {
            // Arrange: the owner chooses the same pack twice.
            RepositoryCreateRequest request = aConnectChoosing(low.getId(), low.getId());

            // Act: the owner connects the repository.
            assertThrows(ValidationException.class, () -> service.createRepository(actor, organizationId, request));

            // Assert: the refusal names the duplicate rule, and no repository is added.
            verify(validationQueryService).requireValid(argThat(violations -> violations.size() == 1
                    && violations.get(0).rule() == ViolationRule.PACK_DUPLICATE));
            verify(repositoryService, never()).createRepository(any(), any(), any());
        }

        @Test
        @DisplayName("A chosen pack in a folder of the delivered config is refused, which rolls the repository back before any pack row is written")
        void chosenPackInAReservedFolder_isRefusedBeforeAnyRowIsWritten() {
            // Arrange: the owner chooses a pack mounted in a reserved folder, and the repository would be added.
            RepositoryCreateRequest request = new RepositoryCreateRequest("https://github.com/o/r", null,
                    List.of(new RepositoryPackItemRequest(low.getId(), ".agents/x")));
            when(repositoryService.createRepository(actor, organizationId, request)).thenReturn(aConnectedRepository());

            // Act: the owner connects the repository.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> service.createRepository(actor, organizationId, request));

            // Assert: the folder is refused, and no pack row, composition or release follows.
            assertEquals(ExceptionDomainSkillsError.PACK_MOUNT_INVALID.getCode(), refusal.getErrorCode());
            verify(repositoryPackRepository, never()).saveAll(any());
            verify(composer, never()).compose(any(), any(), anyList(), any());
            verify(releaseService, never()).releaseRepository(any(), any(), any());
        }

        @Test
        @DisplayName("A connect with an empty pack list reads and writes no pack list, as a connect without one does")
        void emptyPackList_readsAndWritesNoPackList() {
            // Arrange
            // The organization requires one approved pack, and the owner sends an empty list.
            anOrganizationWhoseRequiredPacksAre(low);
            RepositoryCreateRequest request = new RepositoryCreateRequest("https://github.com/o/r", null, List.of());
            UUID firstComposedVersion = UUID.randomUUID();
            newRepositoryIsComposedFromChosenPacks(request, List.of(), composition(List.of(Version.builder().id(firstComposedVersion).build())));
            when(releaseService.releaseRepository(organizationId, repositoryId, firstComposedVersion))
                    .thenReturn(Optional.of(Release.builder().id(UUID.randomUUID()).number(1).build()));

            // Act: the owner connects the repository.
            service.createRepository(actor, organizationId, request);

            // Assert: no chosen pack is resolved and no pack row is written, and the required pack alone is composed.
            verify(packQueryService, never()).getEntitiesByIds(any(), any());
            verify(repositoryPackRepository, never()).deleteByRepositoryId(any());
            verify(repositoryPackRepository, never()).saveAll(any());
            verify(composer).compose(organizationId, repositoryId, List.of(), Map.of());
            verify(releaseValidator).ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId, Set.of(low.getId()));
        }
    }
}
