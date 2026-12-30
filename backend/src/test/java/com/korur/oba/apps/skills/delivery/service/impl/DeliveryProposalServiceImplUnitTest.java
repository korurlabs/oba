package com.korur.oba.apps.skills.delivery.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.delivery.dto.request.DeliveryProposalRequest;
import com.korur.oba.apps.skills.delivery.mapper.DeliveryMapper;
import com.korur.oba.apps.skills.delivery.service.DeliveryQueryService;
import com.korur.oba.apps.skills.delivery.validator.DeliveryValidator;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.release.dto.embedded.PackVersionEntry;
import com.korur.oba.apps.skills.release.dto.embedded.ReleaseEntry;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.render.dto.embedded.RenderedFile;
import com.korur.oba.apps.skills.render.enums.FileEncoding;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.validation.service.ValidationQueryService;
import com.korur.oba.apps.skills.version.dto.embedded.DeliveredFile;
import com.korur.oba.apps.skills.version.dto.request.ProposalFileRequest;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.service.VersionQueryService;
import com.korur.oba.apps.skills.version.service.VersionService;
import com.korur.oba.shrine.agent.validator.AgentValidator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeliveryProposalServiceImplUnitTest {

    private static final String REMOTE_URL = "git@github.com:acme/app.git";
    private static final String REASON = "Allow the board CLI";
    private static final int RELEASE_NUMBER = 4;

    @Mock
    private DeliveryQueryService deliveryQueryService;
    @Mock
    private ReleaseQueryService releaseQueryService;
    @Mock
    private PackQueryService packQueryService;
    @Mock
    private VersionService versionService;

    @Mock
    private VersionQueryService versionQueryService;

    @Mock
    private ValidationQueryService validationQueryService;
    @Mock
    private DeliveryMapper deliveryMapper;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;
    @Mock
    private AgentValidator agentValidator;
    @Mock
    private DeliveryValidator deliveryValidator;
    @Mock
    private LoggingService loggingService;

    private DeliveryProposalServiceImpl service;
    private UUID organizationId;
    private UUID userId;
    private UUID repositoryId;
    private MachinePrincipal principal;

    @BeforeEach
    void setUp() {
        service = new DeliveryProposalServiceImpl(deliveryQueryService, releaseQueryService, packQueryService,
                versionService, versionQueryService, validationQueryService, deliveryMapper,
                new DeliveryProposalProperties("https://skills.test/"), skillsUserQueryService, agentValidator,
                deliveryValidator, loggingService);
        organizationId = UUID.randomUUID();
        userId = UUID.randomUUID();
        repositoryId = UUID.randomUUID();
        principal = new MachinePrincipal(organizationId, userId, UUID.randomUUID(), UUID.randomUUID(), "laptop");

        when(deliveryQueryService.getRepository(organizationId, REMOTE_URL)).thenReturn(new RepositoryResponse(
                repositoryId, "app", REMOTE_URL, null, null, null, null));
    }

    private void releaseDelivering(ReleaseEntry... entries) {
        Release release = Release.builder().id(UUID.randomUUID()).repositoryId(repositoryId).number(RELEASE_NUMBER)
                .manifest(List.of(entries)).build();
        when(releaseQueryService.getEntityByNumber(organizationId, repositoryId, RELEASE_NUMBER)).thenReturn(release);
    }

    /** A release that delivered nothing yet and composes the packs at the repository root. */
    private void releaseComposing(UUID... packIds) {
        Release release = Release.builder().id(UUID.randomUUID()).repositoryId(repositoryId).number(RELEASE_NUMBER)
                .manifest(List.of())
                .packVersions(List.of(packIds).stream().map(packId -> new PackVersionEntry(packId, UUID.randomUUID(), null)).toList())
                .build();
        when(releaseQueryService.getEntityByNumber(organizationId, repositoryId, RELEASE_NUMBER)).thenReturn(release);
    }

    private static ReleaseEntry entry(String path, UUID ownerId) {
        return new ReleaseEntry(path, "a".repeat(64), FileMode.FILE, null, 10, true, ownerId, UUID.randomUUID(), null,
                null, null);
    }

    private static ProposalFileRequest file(String path) {
        return new ProposalFileRequest(path, FileMode.FILE, FileEncoding.UTF_8, "# Rule\n", null, null);
    }

    private static DeliveryProposalRequest request(String... paths) {
        return new DeliveryProposalRequest(REMOTE_URL, RELEASE_NUMBER, REASON,
                List.of(paths).stream().map(DeliveryProposalServiceImplUnitTest::file).toList(), null);
    }

    /** A proposal of one path into a named pack. */
    private static DeliveryProposalRequest requestInto(UUID targetPackId, String path) {
        return new DeliveryProposalRequest(REMOTE_URL, RELEASE_NUMBER, REASON, List.of(file(path)), targetPackId);
    }

    private VersionResponse version() {
        VersionResponse version = mock(VersionResponse.class);
        when(version.id()).thenReturn(UUID.randomUUID());
        return version;
    }

    /** The validator finds that the proposal changes this one pack only. */
    private void aProposalThatChangesOnly(UUID packId) {
        when(deliveryValidator.ensureProposalChangesOnlyOnePack(eq(principal.machineId()), any(), any()))
                .thenReturn(packId);
    }

    @Nested
    @DisplayName("Proposing files to the pack that delivered them")
    class Propose {

        @Test
        @DisplayName("A file a pack delivered goes to that pack, with the review page of the new version")
        void fileAPackDelivered_goesToThatPack() {
            // Arrange: pack shared delivered the rule.
            UUID packId = UUID.randomUUID();
            releaseDelivering(entry(".agents/rules/backend.md", packId));
            when(deliveryValidator.ensureProposalChangesOnlyOnePack(eq(principal.machineId()), any(),
                    eq(Map.of(".agents/rules/backend.md", packId)))).thenReturn(packId);
            when(packQueryService.getEntityById(organizationId, packId)).thenReturn(
                    Pack.builder().id(packId).organizationId(organizationId).name("shared").build());
            VersionResponse version = version();
            when(versionService.propose(eq(userId), eq(organizationId), eq(packId), anyMap(), anyList(),
                    eq(REASON))).thenReturn(version);
            String reviewUrl = "https://skills.test/changes/" + version.id();

            // Act: the member proposes the rule.
            service.propose(principal, request(".agents/rules/backend.md"));

            // Assert: the proposal names pack shared and links to its review page.
            verify(deliveryMapper).toProposalResponse(eq(version), eq("shared"), eq(RELEASE_NUMBER), eq(reviewUrl));
        }

        @Test
        @DisplayName("A new file at the repository root hands every deepest root pack to the validator as a candidate")
        void newFileWithTwoRootPacksOfTheSameDepth_handsBothToTheValidator() {
            // Arrange: two sibling packs at the root, each with a chain of one pack.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            releaseComposing(first, second);
            when(packQueryService.getChain(eq(organizationId), any())).thenReturn(List.of(Pack.builder().build()));
            // The validator refuses two candidates.
            when(deliveryValidator.ensureOnlyOneRootPackReceivesNewFilesAtTheRepositoryRoot(organizationId,
                    repositoryId, true, List.of(first, second))).thenThrow(new ValidationException(
                    ExceptionDomainSkillsError.DELIVERY_PROPOSAL_SPANS_OWNERS, Map.of()));

            // Act: the member proposes a new rule at the root.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> service.propose(principal, request(".agents/rules/new.md")));

            // Assert: the refusal is SKL_CFG_019, and nothing goes to review.
            assertEquals("SKL_CFG_019", refusal.getErrorCode());
            verify(versionService, never()).propose(any(), any(), any(), anyMap(), anyList(), any());
        }

        @Test
        @DisplayName("A new file at the repository root goes to the deepest root pack")
        void newFileAtTheRoot_goesToTheDeepestRootPack() {
            // Arrange: child sits below parent, both at the root.
            UUID parent = UUID.randomUUID();
            UUID child = UUID.randomUUID();
            releaseComposing(parent, child);
            when(packQueryService.getChain(organizationId, parent)).thenReturn(List.of(Pack.builder().id(parent).build()));
            when(packQueryService.getChain(organizationId, child)).thenReturn(List.of(Pack.builder().id(parent).build(),
                    Pack.builder().id(child).build()));
            when(deliveryValidator.ensureOnlyOneRootPackReceivesNewFilesAtTheRepositoryRoot(organizationId,
                    repositoryId, true, List.of(child))).thenReturn(child);
            when(deliveryValidator.ensureProposalChangesOnlyOnePack(eq(principal.machineId()), any(),
                    eq(Map.of(".agents/rules/new.md", child)))).thenReturn(child);
            when(packQueryService.getEntityById(organizationId, child)).thenReturn(
                    Pack.builder().id(child).organizationId(organizationId).name("child").build());
            VersionResponse version = version();
            when(versionService.propose(eq(userId), eq(organizationId), eq(child), anyMap(), anyList(),
                    eq(REASON))).thenReturn(version);

            // Act: the member proposes a new rule at the root.
            service.propose(principal, request(".agents/rules/new.md"));

            // Assert: the draft goes to the child, the deeper pack.
            verify(versionService).propose(eq(userId), eq(organizationId), eq(child), anyMap(), anyList(), eq(REASON));
        }

        @Test
        @DisplayName("Without a new file at the repository root, no root pack is looked up")
        void noNewFileAtTheRoot_looksUpNoRootPack() {
            // Arrange: pack shared delivered the rule.
            UUID packId = UUID.randomUUID();
            releaseDelivering(entry(".agents/rules/backend.md", packId));
            aProposalThatChangesOnly(packId);
            when(packQueryService.getEntityById(organizationId, packId)).thenReturn(
                    Pack.builder().id(packId).organizationId(organizationId).name("shared").build());
            VersionResponse version = version();
            when(versionService.propose(eq(userId), eq(organizationId), eq(packId), anyMap(), anyList(),
                    eq(REASON))).thenReturn(version);

            // Act: the member proposes the rule.
            service.propose(principal, request(".agents/rules/backend.md"));

            // Assert: no pack chain was read, and the validator was told no root pack is needed.
            verify(packQueryService, never()).getChain(any(), any());
            verify(deliveryValidator).ensureOnlyOneRootPackReceivesNewFilesAtTheRepositoryRoot(organizationId,
                    repositoryId, false, List.of());
        }

        @Test
        @DisplayName("Files of two packs are handed to the validator, which refuses a proposal for several packs")
        void filesOfTwoPacks_areRefusedBeforeAnythingGoesToReview() {
            // Arrange: two packs delivered one rule each.
            UUID packA = UUID.randomUUID();
            UUID packB = UUID.randomUUID();
            releaseDelivering(entry(".agents/rules/a.md", packA), entry(".agents/rules/b.md", packB));
            when(deliveryValidator.ensureProposalChangesOnlyOnePack(eq(principal.machineId()), any(),
                    eq(Map.of(".agents/rules/a.md", packA, ".agents/rules/b.md", packB)))).thenThrow(
                    new ValidationException(ExceptionDomainSkillsError.DELIVERY_PROPOSAL_SPANS_OWNERS, Map.of()));

            // Act: the member proposes both rules.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> service.propose(principal, request(".agents/rules/a.md", ".agents/rules/b.md")));

            // Assert: the refusal is SKL_CFG_019, and nothing goes to review.
            assertEquals("SKL_CFG_019", refusal.getErrorCode());
            verify(versionService, never()).propose(any(), any(), any(), anyMap(), anyList(), any());
        }
    }

    @Nested
    @DisplayName("Proposing into a receiving pack")
    class ProposeIntoAReceivingPack {

        @Test
        @DisplayName("A parent pack's file proposed into a child goes to the child and is compared with no file there")
        @SuppressWarnings("unchecked")
        void parentPackFileIntoChild_goesToTheChildWithoutAnEarlierVersion() {
            // Arrange: korur delivered the rule; the member names its child oba to receive it.
            UUID korur = UUID.randomUUID();
            UUID oba = UUID.randomUUID();
            ReleaseEntry entry = entry(".agents/rules/backend.md", korur);
            releaseDelivering(entry);
            aProposalThatChangesOnly(oba);
            when(packQueryService.getEntityById(organizationId, oba)).thenReturn(
                    Pack.builder().id(oba).organizationId(organizationId).name("oba").build());
            VersionResponse version = version();
            ArgumentCaptor<Map<String, DeliveredFile>> delivered = ArgumentCaptor.forClass(Map.class);
            when(versionService.propose(eq(userId), eq(organizationId), eq(oba), delivered.capture(), anyList(),
                    eq(REASON))).thenReturn(version);

            // Act: the member proposes the rule into oba.
            service.propose(principal, requestInto(oba, ".agents/rules/backend.md"));

            // Assert: the validator saw korur as the pack that delivered the rule, and oba's earlier version
            // is no file, since oba stored none at the path in this release.
            verify(deliveryValidator).ensureReceivingPackIsDeliveredToThisRepository(eq(organizationId), eq(oba), any(),
                    eq(Map.of(".agents/rules/backend.md", korur)));
            assertTrue(delivered.getValue().isEmpty());
            verify(deliveryMapper, never()).toDeliveredFile(any(ReleaseEntry.class));
            // Assert: the validator checks korur's delivered rule for a newer korur change.
            verify(deliveryValidator).ensureParentPackHasNotChangedTheOverriddenFilesSinceTheRelease(eq(organizationId), eq(oba),
                    eq(Map.of(".agents/rules/backend.md", entry)), anyList());
        }

        @Test
        @DisplayName("Naming the pack that delivered the file keeps the delivered file as the earlier version")
        @SuppressWarnings("unchecked")
        void packThatDeliveredTheFileNamed_keepsTheDeliveredFile() {
            // Arrange: korur delivered the rule and is named to receive it.
            UUID korur = UUID.randomUUID();
            ReleaseEntry entry = entry(".agents/rules/backend.md", korur);
            releaseDelivering(entry);
            aProposalThatChangesOnly(korur);
            when(packQueryService.getEntityById(organizationId, korur)).thenReturn(
                    Pack.builder().id(korur).organizationId(organizationId).name("korur").build());
            DeliveredFile manifestState = new DeliveredFile("a".repeat(64), FileMode.FILE, null);
            when(deliveryMapper.toDeliveredFile(entry)).thenReturn(manifestState);
            VersionResponse version = version();
            ArgumentCaptor<Map<String, DeliveredFile>> delivered = ArgumentCaptor.forClass(Map.class);
            when(versionService.propose(eq(userId), eq(organizationId), eq(korur), delivered.capture(), anyList(),
                    eq(REASON))).thenReturn(version);

            // Act: the member proposes the rule into korur.
            service.propose(principal, requestInto(korur, ".agents/rules/backend.md"));

            // Assert: the earlier version is the delivered file, as without a receiving pack, and no parent
            // pack is checked.
            assertEquals(Map.of(".agents/rules/backend.md", manifestState), delivered.getValue());
            verify(deliveryValidator).ensureParentPackHasNotChangedTheOverriddenFilesSinceTheRelease(eq(organizationId), eq(korur), eq(Map.of()),
                    anyList());
        }
    }

    @Nested
    class BaseOfAProposedPath {

        private static final String SETTINGS = ".claude/settings.json";
        private static final String CODEX_HOOKS = ".codex/hooks.json";

        private UUID packId;
        private UUID versionId;

        @BeforeEach
        void setUp() {
            packId = UUID.randomUUID();
            versionId = UUID.randomUUID();
            aProposalThatChangesOnly(packId);
            when(packQueryService.getEntityById(organizationId, packId)).thenReturn(
                    Pack.builder().id(packId).organizationId(organizationId).name("shared").build());
        }

        private ReleaseEntry renderedEntry(String path) {
            return new ReleaseEntry(path, "a".repeat(64), FileMode.FILE, null, 10, false, packId, versionId, null,
                    null, null);
        }

        private RenderedFile storedSettings() {
            Version version = mock(Version.class);
            when(versionQueryService.getEntityById(eq(organizationId), any())).thenReturn(version);
            RenderedFile stored = new RenderedFile(SETTINGS, FileMode.FILE, null, "{}\n".getBytes(), "b".repeat(64),
                    null, null, null, null);
            when(versionQueryService.render(organizationId, version)).thenReturn(List.of(stored));
            return stored;
        }

        @SuppressWarnings("unchecked")
        private Map<String, DeliveredFile> proposedBases(String path) {
            VersionResponse version = version();
            ArgumentCaptor<Map<String, DeliveredFile>> delivered = ArgumentCaptor.forClass(Map.class);
            when(versionService.propose(eq(userId), eq(organizationId), eq(packId), delivered.capture(), anyList(),
                    eq(REASON))).thenReturn(version);

            service.propose(principal, request(path));

            return delivered.getValue();
        }

        @Test
        void settingsTheReleaseRendered_isBasedOnTheStoredSourceOfItsVersion() {
            releaseDelivering(renderedEntry(SETTINGS));
            RenderedFile stored = storedSettings();
            DeliveredFile storedState = new DeliveredFile("b".repeat(64), FileMode.FILE, null);
            when(deliveryMapper.toDeliveredFile(stored)).thenReturn(storedState);

            Map<String, DeliveredFile> bases = proposedBases(SETTINGS);

            assertEquals(Map.of(SETTINGS, storedState), bases);
            verify(deliveryMapper, never()).toDeliveredFile(any(ReleaseEntry.class));
        }

        @Test
        void generatedProviderFile_hasNoBaseBecauseNoVersionStoresIt() {
            releaseDelivering(renderedEntry(CODEX_HOOKS));
            storedSettings();

            Map<String, DeliveredFile> bases = proposedBases(CODEX_HOOKS);

            assertFalse(bases.containsKey(CODEX_HOOKS));
            verify(deliveryMapper, never()).toDeliveredFile(any(ReleaseEntry.class));
        }

        @Test
        void storedFile_isBasedOnTheManifestEntry() {
            ReleaseEntry entry = renderedEntry(".agents/rules/backend.md");
            releaseDelivering(entry);
            DeliveredFile manifestState = new DeliveredFile("a".repeat(64), FileMode.FILE, null);
            when(deliveryMapper.toDeliveredFile(entry)).thenReturn(manifestState);

            Map<String, DeliveredFile> bases = proposedBases(".agents/rules/backend.md");

            assertEquals(Map.of(".agents/rules/backend.md", manifestState), bases);
            verify(versionQueryService, never()).render(any(), any());
        }
    }
}
