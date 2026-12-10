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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.render.enums.FileEncoding;
import com.korur.oba.apps.kaya.render.enums.FileMode;
import com.korur.oba.apps.kaya.version.dto.request.ProposalFileRequest;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ExtendWith(MockitoExtension.class)
class DeliveryValidatorUnitTest {

    private static final String RULE = ".agents/rules/style.md";

    @Mock
    private LoggingService loggingService;

    private DeliveryValidator validator;
    private UUID organizationId;
    private Pack korur;
    private Pack oba;

    @BeforeEach
    void setUp() {
        validator = new DeliveryValidator(loggingService);
        organizationId = UUID.randomUUID();
        korur = Pack.builder().id(UUID.randomUUID()).organizationId(organizationId).name("korur").build();
        oba = Pack.builder().id(UUID.randomUUID()).organizationId(organizationId).name("oba").build();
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
