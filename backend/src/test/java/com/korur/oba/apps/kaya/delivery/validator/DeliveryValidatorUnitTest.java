package com.korur.oba.apps.kaya.delivery.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.release.dto.embedded.PackVersionEntry;
import com.korur.oba.apps.kaya.release.entity.Release;
import com.korur.oba.apps.kaya.render.enums.FileEncoding;
import com.korur.oba.apps.kaya.render.enums.FileMode;
import com.korur.oba.apps.kaya.version.dto.request.ProposalFileRequest;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeliveryValidatorUnitTest {

    private static final String RULE = ".agents/rules/style.md";

    @Mock
    private PackQueryService packQueryService;
    @Mock
    private LoggingService loggingService;

    private DeliveryValidator validator;
    private UUID organizationId;
    private Pack korur;
    private Pack oba;

    @BeforeEach
    void setUp() {
        validator = new DeliveryValidator(packQueryService, loggingService);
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

    private static Map<String, UUID> pathOwnedBy(String path, UUID owner) {
        Map<String, UUID> owners = new LinkedHashMap<>();
        owners.put(path, owner);
        return owners;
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
    @DisplayName("Refusing a proposal into a pack that cannot hold its paths")
    class EnsureTargetPackHoldsPaths {

        @Test
        @DisplayName("Without a named pack there is nothing to check")
        void noTargetPack_passesWithoutReadingAPack() {
            // Arrange: a release that composes korur, and a rule korur delivered.
            Release release = releaseComposing(korur.getId());

            // Act and Assert: a proposal that names no pack passes without a lookup.
            assertDoesNotThrow(() -> validator.ensureTargetPackHoldsPaths(organizationId, null, release,
                    pathOwnedBy(RULE, korur.getId())));
            verifyNoInteractions(packQueryService);
        }

        @Test
        @DisplayName("A pack the release does not compose is refused for every path, an unknown pack too")
        void targetNotComposed_isRefused() {
            // Arrange: the release composes only korur; oba is a child of korur but not composed.
            Release release = releaseComposing(korur.getId());

            // Act: a member proposes korur's rule into oba.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensureTargetPackHoldsPaths(organizationId, oba.getId(), release,
                            pathOwnedBy(RULE, korur.getId())));

            // Assert: the refusal names the target and the path under its delivering pack.
            assertEquals("KAY_CFG_040", refusal.getErrorCode());
            assertEquals(oba.getId().toString(), refusal.getErrorValues().get("targetPackId"));
            assertEquals(Map.of(korur.getId().toString(), List.of(RULE)), refusal.getErrorValues().get("owners"));
            // Assert: the pack's chain is never read, so a pack the organization lacks is no 404.
            verify(packQueryService, never()).getChain(any(), any());
        }

        @Test
        @DisplayName("A pack that is not below the delivering pack cannot take its file")
        void targetNotADescendant_isRefused() {
            // Arrange: the release composes korur and kagi side by side; kagi delivered the rule.
            Pack kagi = Pack.builder().id(UUID.randomUUID()).organizationId(organizationId).name("kagi").build();
            Release release = releaseComposing(korur.getId(), kagi.getId());
            when(packQueryService.getChain(organizationId, korur.getId())).thenReturn(List.of(korur));

            // Act: a member proposes kagi's rule into korur.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensureTargetPackHoldsPaths(organizationId, korur.getId(), release,
                            pathOwnedBy(RULE, kagi.getId())));

            // Assert: the rule is refused under kagi, the pack that holds it.
            assertEquals("KAY_CFG_040", refusal.getErrorCode());
            assertEquals(Map.of(kagi.getId().toString(), List.of(RULE)), refusal.getErrorValues().get("owners"));
        }

        @Test
        @DisplayName("The delivering pack itself may be named")
        void targetIsTheDeliveringPack_passes() {
            // Arrange: the release composes korur, which delivered the rule.
            Release release = releaseComposing(korur.getId());
            when(packQueryService.getChain(organizationId, korur.getId())).thenReturn(List.of(korur));

            // Act and Assert: proposing the rule into korur passes.
            assertDoesNotThrow(() -> validator.ensureTargetPackHoldsPaths(organizationId, korur.getId(), release,
                    pathOwnedBy(RULE, korur.getId())));
        }

        @Test
        @DisplayName("A child of the delivering pack may override its file")
        void targetIsAChildOfTheDeliveringPack_passes() {
            // Arrange: the release composes korur and its child oba; korur delivered the rule.
            Release release = releaseComposing(korur.getId(), oba.getId());
            when(packQueryService.getChain(organizationId, oba.getId())).thenReturn(List.of(oba, korur));

            // Act and Assert: proposing korur's rule into oba passes.
            assertDoesNotThrow(() -> validator.ensureTargetPackHoldsPaths(organizationId, oba.getId(), release,
                    pathOwnedBy(RULE, korur.getId())));
        }

        @Test
        @DisplayName("A mounted pack cannot take a new path that belongs at the repository root")
        void mountedTargetForANewRootPath_isRefused() {
            // Arrange: oba is mounted at projects/oba; the new rule lies in no mounted namespace.
            Release release = Release.builder().id(UUID.randomUUID()).manifest(List.of())
                    .packVersions(List.of(new PackVersionEntry(oba.getId(), UUID.randomUUID(), "projects/oba"))).build();
            when(packQueryService.getChain(organizationId, oba.getId())).thenReturn(List.of(oba));
            when(packQueryService.getEntityById(organizationId, oba.getId())).thenReturn(oba);

            // Act: a member proposes the new rule into the mounted pack.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensureTargetPackHoldsPaths(organizationId, oba.getId(), release,
                            pathOwnedBy(".agents/rules/new.md", null)));

            // Assert: the path is refused as one that belongs at the root.
            assertEquals(Map.of("root", List.of(".agents/rules/new.md")), refusal.getErrorValues().get("owners"));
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

            // Assert: the refusal is KAY_CFG_019 with both packs as candidates, in release order.
            assertEquals("KAY_CFG_019", refusal.getErrorCode());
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

            // Assert: the refusal is KAY_CFG_019 and lists each pack's file.
            assertEquals("KAY_CFG_019", refusal.getErrorCode());
            assertEquals(Map.of(korur.getId().toString(), List.of(RULE), oba.getId().toString(),
                    List.of(".agents/rules/other.md")), refusal.getErrorValues().get("owners"));
        }
    }
}
