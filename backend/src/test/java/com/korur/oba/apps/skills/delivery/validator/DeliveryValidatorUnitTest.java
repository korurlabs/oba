package com.korur.oba.apps.skills.delivery.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 2. Third-party
import org.mapstruct.factory.Mappers;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.delivery.mapper.DeliveryMapper;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.release.dto.embedded.PackVersionEntry;
import com.korur.oba.apps.skills.release.dto.embedded.ReleaseEntry;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.render.enums.FileEncoding;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.version.dto.embedded.ItemSource;
import com.korur.oba.apps.skills.version.dto.embedded.RebaseConflict;
import com.korur.oba.apps.skills.version.dto.request.ProposalFileRequest;
import com.korur.oba.apps.skills.version.enums.FileChange;
import com.korur.oba.apps.skills.version.service.ItemOverrideQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeliveryValidatorUnitTest {

    private static final String RULE = ".agents/rules/style.md";

    @Mock
    private PackQueryService packQueryService;
    @Mock
    private ItemOverrideQueryService itemOverrideQueryService;
    @Mock
    private LoggingService loggingService;

    private DeliveryValidator validator;
    private UUID organizationId;
    private Pack korur;
    private Pack oba;

    @BeforeEach
    void setUp() {
        validator = new DeliveryValidator(packQueryService, itemOverrideQueryService,
                Mappers.getMapper(DeliveryMapper.class), loggingService);
        organizationId = UUID.randomUUID();
        korur = Pack.builder().id(UUID.randomUUID()).organizationId(organizationId).name("korur").build();
        oba = Pack.builder().id(UUID.randomUUID()).organizationId(organizationId).name("oba").build();
    }

    /** A release that composes the packs at the repository root. */
    private static Release releaseComposing(UUID... packIds) {
        List<PackVersionEntry> packVersions = new ArrayList<>();
        for (UUID packId : packIds) {
            packVersions.add(new PackVersionEntry(packId, UUID.randomUUID(), null));
        }
        return Release.builder().id(UUID.randomUUID()).manifest(List.of()).packVersions(packVersions).build();
    }

    private static ReleaseEntry deliveredBy(UUID ownerId, UUID versionId) {
        return new ReleaseEntry(RULE, "a".repeat(64), FileMode.FILE, null, 10, true, ownerId, versionId, null,
                null, null);
    }

    private static List<ProposalFileRequest> proposedRule() {
        return List.of(new ProposalFileRequest(RULE, FileMode.FILE, FileEncoding.UTF_8, "# Style\n", null, null));
    }

    private static Map<String, UUID> pathOwnedBy(String path, UUID owner) {
        Map<String, UUID> owners = new LinkedHashMap<>();
        owners.put(path, owner);
        return owners;
    }

    /** Where the release delivers a pack: at the root, or in a mounted folder. */
    private static PackVersionEntry deliveredAt(Pack pack, String folder) {
        return new PackVersionEntry(pack.getId(), UUID.randomUUID(), folder);
    }

    private static ProposalFileRequest proposedFile(String path) {
        return new ProposalFileRequest(path, FileMode.FILE, FileEncoding.UTF_8, "# Rule\n", null, null);
    }

    @Nested
    @DisplayName("Refusing a file named twice")
    class EnsureEveryFileIsProposedOnlyOnce {

        @Test
        @DisplayName("A proposal that names every file once passes")
        void everyFileOnce_passes() {
            // Act and Assert: two different files pass.
            assertDoesNotThrow(() -> validator.ensureEveryFileIsProposedOnlyOnce(UUID.randomUUID(),
                    List.of(proposedFile(RULE), proposedFile(".agents/rules/other.md"))));
        }

        @Test
        @DisplayName("A file named twice is refused with the file named")
        void fileNamedTwice_isRefusedWithThePath() {
            // Act: the same rule is proposed twice.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensureEveryFileIsProposedOnlyOnce(UUID.randomUUID(),
                            List.of(proposedFile(RULE), proposedFile(RULE))));

            // Assert: the refusal is a validation error naming the rule once.
            assertEquals("GEN_VAL_001", refusal.getErrorCode());
            assertEquals(List.of(RULE), refusal.getErrorValues().get("paths"));
        }
    }

    @Nested
    @DisplayName("Refusing a receiving pack the release does not deliver")
    class EnsureReceivingPackIsDeliveredToThisRepository {

        @Test
        @DisplayName("Without a receiving pack there is nothing to check")
        void noReceivingPack_passesWithoutReadingAPack() {
            // Arrange: a release that delivers korur, and a rule korur delivered.
            Release release = releaseComposing(korur.getId());

            // Act: a proposal that names no receiving pack.
            PackVersionEntry receivingPackInTheRelease = validator.ensureReceivingPackIsDeliveredToThisRepository(
                    organizationId, null, release, pathOwnedBy(RULE, korur.getId()));

            // Assert: it passes with no receiving pack and without a lookup.
            assertNull(receivingPackInTheRelease);
            verifyNoInteractions(packQueryService);
        }

        @Test
        @DisplayName("A pack the release does not deliver is refused for every file, an unknown pack too")
        void receivingPackNotDelivered_isRefused() {
            // Arrange: the release delivers only korur; oba is a child of korur but not delivered.
            Release release = releaseComposing(korur.getId());

            // Act: a member proposes korur's rule into oba.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensureReceivingPackIsDeliveredToThisRepository(organizationId, oba.getId(),
                            release, pathOwnedBy(RULE, korur.getId())));

            // Assert: the refusal names the receiving pack and the file under the pack that delivered it.
            assertEquals("SKL_CFG_040", refusal.getErrorCode());
            assertEquals(oba.getId().toString(), refusal.getErrorValues().get("targetPackId"));
            assertEquals(Map.of(korur.getId().toString(), List.of(RULE)), refusal.getErrorValues().get("owners"));
            // Assert: no pack is read, so a pack the organization lacks is no 404.
            verifyNoInteractions(packQueryService);
        }

        @Test
        @DisplayName("A delivered receiving pack passes with where the release delivers it")
        void receivingPackDelivered_passesWithItsPlace() {
            // Arrange: the release delivers korur and its child oba.
            Release release = releaseComposing(korur.getId(), oba.getId());

            // Act: a member proposes korur's rule into oba.
            PackVersionEntry receivingPackInTheRelease = validator.ensureReceivingPackIsDeliveredToThisRepository(
                    organizationId, oba.getId(), release, pathOwnedBy(RULE, korur.getId()));

            // Assert: the answer is oba's place in the release.
            assertEquals(oba.getId(), receivingPackInTheRelease.packId());
        }
    }

    @Nested
    @DisplayName("Refusing a receiving pack that does not inherit the files it would override")
    class EnsureReceivingPackInheritsEveryFileItWouldOverride {

        @Test
        @DisplayName("Without a receiving pack there is nothing to check")
        void noReceivingPack_passesWithoutReadingAPack() {
            // Act and Assert: a proposal that names no receiving pack passes without a lookup.
            assertDoesNotThrow(() -> validator.ensureReceivingPackInheritsEveryFileItWouldOverride(organizationId,
                    null, releaseComposing(korur.getId()), pathOwnedBy(RULE, korur.getId())));
            verifyNoInteractions(packQueryService);
        }

        @Test
        @DisplayName("A pack that does not inherit from the pack that delivered the file cannot override it")
        void receivingPackNotBelowThePackThatDelivered_isRefused() {
            // Arrange: the release delivers korur and kagi side by side; kagi delivered the rule.
            Pack kagi = Pack.builder().id(UUID.randomUUID()).organizationId(organizationId).name("kagi").build();
            Release release = releaseComposing(korur.getId(), kagi.getId());
            when(packQueryService.getChain(organizationId, korur.getId())).thenReturn(List.of(korur));

            // Act: a member proposes kagi's rule into korur.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensureReceivingPackInheritsEveryFileItWouldOverride(organizationId,
                            deliveredAt(korur, null), release, pathOwnedBy(RULE, kagi.getId())));

            // Assert: the rule is refused under kagi, the pack that delivered it.
            assertEquals("SKL_CFG_040", refusal.getErrorCode());
            assertEquals(korur.getId().toString(), refusal.getErrorValues().get("targetPackId"));
            assertEquals(Map.of(kagi.getId().toString(), List.of(RULE)), refusal.getErrorValues().get("owners"));
        }

        @Test
        @DisplayName("The pack that delivered the file may receive it")
        void receivingPackDeliveredTheFile_passes() {
            // Arrange: korur delivered the rule.
            when(packQueryService.getChain(organizationId, korur.getId())).thenReturn(List.of(korur));

            // Act and Assert: proposing the rule into korur passes.
            assertDoesNotThrow(() -> validator.ensureReceivingPackInheritsEveryFileItWouldOverride(organizationId,
                    deliveredAt(korur, null), releaseComposing(korur.getId()), pathOwnedBy(RULE, korur.getId())));
        }

        @Test
        @DisplayName("A child of the pack that delivered the file may override it")
        void receivingPackIsAChildOfThePackThatDelivered_passes() {
            // Arrange: oba inherits from korur, which delivered the rule.
            when(packQueryService.getChain(organizationId, oba.getId())).thenReturn(List.of(oba, korur));

            // Act and Assert: proposing korur's rule into oba passes.
            assertDoesNotThrow(() -> validator.ensureReceivingPackInheritsEveryFileItWouldOverride(organizationId,
                    deliveredAt(oba, null), releaseComposing(korur.getId(), oba.getId()),
                    pathOwnedBy(RULE, korur.getId())));
        }
    }

    @Nested
    @DisplayName("Refusing files outside a mounted receiving pack's folder")
    class EnsureNewFilesLieInsideTheReceivingPacksFolder {

        @Test
        @DisplayName("A receiving pack at the repository root takes a new file at the root")
        void receivingPackAtTheRoot_takesANewFileAtTheRoot() {
            // Act and Assert: a new rule at the root goes to korur at the root without a lookup.
            assertDoesNotThrow(() -> validator.ensureNewFilesLieInsideTheReceivingPacksFolder(organizationId,
                    deliveredAt(korur, null), releaseComposing(korur.getId()),
                    pathOwnedBy(".agents/rules/new.md", null)));
            verifyNoInteractions(packQueryService);
        }

        @Test
        @DisplayName("A mounted receiving pack cannot take a new file that belongs at the repository root")
        void mountedReceivingPackForANewFileAtTheRoot_isRefused() {
            // Arrange: oba is mounted at projects/oba; the new rule lies outside its folder.
            when(packQueryService.getEntityById(organizationId, oba.getId())).thenReturn(oba);

            // Act: a member proposes the new rule into the mounted pack.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensureNewFilesLieInsideTheReceivingPacksFolder(organizationId,
                            deliveredAt(oba, "projects/oba"), releaseComposing(oba.getId()),
                            pathOwnedBy(".agents/rules/new.md", null)));

            // Assert: the file is refused as one that belongs at the root.
            assertEquals("SKL_CFG_040", refusal.getErrorCode());
            assertEquals(Map.of("root", List.of(".agents/rules/new.md")), refusal.getErrorValues().get("owners"));
        }

        @Test
        @DisplayName("A mounted receiving pack takes a file inside its own folder")
        void mountedReceivingPackForAFileInsideItsFolder_passes() {
            // Arrange: oba is mounted at projects/oba and holds its folder's AGENTS.md.
            when(packQueryService.getEntityById(organizationId, oba.getId())).thenReturn(oba);

            // Act and Assert: proposing the folder's AGENTS.md into oba passes.
            assertDoesNotThrow(() -> validator.ensureNewFilesLieInsideTheReceivingPacksFolder(organizationId,
                    deliveredAt(oba, "projects/oba"), releaseComposing(oba.getId()),
                    pathOwnedBy("projects/oba/AGENTS.md", oba.getId())));
        }
    }

    @Nested
    @DisplayName("Finding the one root pack that receives new files at the repository root")
    class EnsureOnlyOneRootPackReceivesNewFilesAtTheRepositoryRoot {

        @Test
        @DisplayName("Without a new file at the root no root pack is needed")
        void noNewFileAtTheRoot_needsNoRootPack() {
            // Act: no new file needs the root pack, and no candidate was looked up.
            UUID rootPack = validator.ensureOnlyOneRootPackReceivesNewFilesAtTheRepositoryRoot(organizationId,
                    UUID.randomUUID(), false, List.of());

            // Assert: no pack receives new files.
            assertNull(rootPack);
        }

        @Test
        @DisplayName("The one deepest root pack receives the new files")
        void oneDeepestRootPack_receivesTheNewFiles() {
            // Act: oba is the only deepest pack at the root.
            UUID rootPack = validator.ensureOnlyOneRootPackReceivesNewFilesAtTheRepositoryRoot(organizationId,
                    UUID.randomUUID(), true, List.of(oba.getId()));

            // Assert: oba receives the new files.
            assertEquals(oba.getId(), rootPack);
        }

        @Test
        @DisplayName("Two root packs of the same depth are refused with both as candidates")
        void twoDeepestRootPacks_areRefusedWithBothAsCandidates() {
            // Act: korur and oba sit at the root at the same depth.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensureOnlyOneRootPackReceivesNewFilesAtTheRepositoryRoot(organizationId,
                            UUID.randomUUID(), true, List.of(korur.getId(), oba.getId())));

            // Assert: the refusal is SKL_CFG_019 with both packs as candidates, in release order.
            assertEquals("SKL_CFG_019", refusal.getErrorCode());
            assertEquals(List.of(korur.getId().toString(), oba.getId().toString()),
                    refusal.getErrorValues().get("candidates"));
        }
    }

    @Nested
    @DisplayName("Refusing a proposal that changes several packs")
    class EnsureProposalChangesOnlyOnePack {

        @Test
        @DisplayName("Files of one pack go to that pack")
        void filesOfOnePack_goToThatPack() {
            // Arrange: two rules of korur.
            Map<String, UUID> packThatReceivesEachFile = new LinkedHashMap<>();
            packThatReceivesEachFile.put(RULE, korur.getId());
            packThatReceivesEachFile.put(".agents/rules/other.md", korur.getId());

            // Act: the proposal is checked.
            UUID packThatReceivesTheProposal = validator.ensureProposalChangesOnlyOnePack(UUID.randomUUID(),
                    UUID.randomUUID(), packThatReceivesEachFile);

            // Assert: korur receives the proposal.
            assertEquals(korur.getId(), packThatReceivesTheProposal);
        }

        @Test
        @DisplayName("Files of two packs are refused with the files of each pack")
        void filesOfTwoPacks_areRefusedWithTheFilesOfEachPack() {
            // Arrange: one rule of korur and one of oba.
            Map<String, UUID> packThatReceivesEachFile = new LinkedHashMap<>();
            packThatReceivesEachFile.put(RULE, korur.getId());
            packThatReceivesEachFile.put(".agents/rules/other.md", oba.getId());

            // Act: the proposal is checked.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensureProposalChangesOnlyOnePack(UUID.randomUUID(), UUID.randomUUID(),
                            packThatReceivesEachFile));

            // Assert: the refusal is SKL_CFG_019 and lists each pack's file.
            assertEquals("SKL_CFG_019", refusal.getErrorCode());
            assertEquals(Map.of(korur.getId().toString(), List.of(RULE), oba.getId().toString(),
                    List.of(".agents/rules/other.md")), refusal.getErrorValues().get("owners"));
        }
    }

    @Nested
    @DisplayName("Refusing an override of a file the parent pack changed since the release")
    class EnsureParentPackHasNotChangedTheOverriddenFilesSinceTheRelease {

        @Test
        @DisplayName("A file that stays with the pack that delivered it is not compared with a parent pack")
        void noOverriddenFile_passesWithoutReadingAParentPack() {
            // Arrange: korur is named for its own rule, so no path is overridden.
            Map<String, ReleaseEntry> overridden = Map.of();

            // Act and Assert: the check passes without reading korur's ancestors.
            assertDoesNotThrow(() -> validator.ensureParentPackHasNotChangedTheOverriddenFilesSinceTheRelease(organizationId, korur.getId(),
                    overridden, proposedRule()));
            verifyNoInteractions(itemOverrideQueryService);
        }

        @Test
        @DisplayName("An override of a parent pack file unchanged since the release passes")
        void parentPackFileUnchanged_passes() {
            // Arrange: release 4 delivered korur's rule at version v4; korur is now at v5 with the same rule.
            UUID releasedVersionId = UUID.randomUUID();
            UUID currentVersionId = UUID.randomUUID();
            when(itemOverrideQueryService.getInheritedSources(organizationId, oba.getId()))
                    .thenReturn(Map.of(RULE, new ItemSource(korur.getId(), currentVersionId)));
            when(itemOverrideQueryService.isItemUnchanged(organizationId, releasedVersionId, currentVersionId, RULE))
                    .thenReturn(true);

            // Act and Assert: oba's override of the rule passes.
            assertDoesNotThrow(() -> validator.ensureParentPackHasNotChangedTheOverriddenFilesSinceTheRelease(organizationId, oba.getId(),
                    Map.of(RULE, deliveredBy(korur.getId(), releasedVersionId)), proposedRule()));
        }

        @Test
        @DisplayName("An override of a parent pack file changed since the release is refused as changed meanwhile")
        void parentPackChangedTheFile_isRefusedAsChangedMeanwhile() {
            // Arrange: korur approved a new rule after the release delivered v4.
            UUID releasedVersionId = UUID.randomUUID();
            UUID currentVersionId = UUID.randomUUID();
            when(itemOverrideQueryService.getInheritedSources(organizationId, oba.getId()))
                    .thenReturn(Map.of(RULE, new ItemSource(korur.getId(), currentVersionId)));
            when(itemOverrideQueryService.isItemUnchanged(organizationId, releasedVersionId, currentVersionId, RULE))
                    .thenReturn(false);

            // Act: oba overrides the rule from the old release.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensureParentPackHasNotChangedTheOverriddenFilesSinceTheRelease(organizationId, oba.getId(),
                            Map.of(RULE, deliveredBy(korur.getId(), releasedVersionId)), proposedRule()));

            // Assert: the refusal is the stale refusal, with the rule as a conflict both sides modified.
            assertEquals("SKL_CFG_002", refusal.getErrorCode());
            assertNull(refusal.getErrorValues().get("currentVersionId"));
            assertEquals(List.of(new RebaseConflict(RULE, FileChange.MODIFIED, FileChange.MODIFIED)),
                    refusal.getErrorValues().get("conflicts"));
        }

        @Test
        @DisplayName("An override of a file no parent pack delivers any more is refused as changed meanwhile")
        void parentPackRemovedTheFile_isRefusedAsChangedMeanwhile() {
            // Arrange: korur removed the rule after the release, so no ancestor delivers it.
            when(itemOverrideQueryService.getInheritedSources(organizationId, oba.getId())).thenReturn(Map.of());

            // Act: oba overrides the rule from the old release.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensureParentPackHasNotChangedTheOverriddenFilesSinceTheRelease(organizationId, oba.getId(),
                            Map.of(RULE, deliveredBy(korur.getId(), UUID.randomUUID())), proposedRule()));

            // Assert: the conflict says the parent deleted the rule.
            assertEquals(List.of(new RebaseConflict(RULE, FileChange.MODIFIED, FileChange.DELETED)),
                    refusal.getErrorValues().get("conflicts"));
        }
    }
}
