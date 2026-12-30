package com.korur.oba.apps.skills.render.service.impl;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.render.dto.embedded.FileRefusal;
import com.korur.oba.apps.skills.render.dto.embedded.ProviderComparison;
import com.korur.oba.apps.skills.render.dto.embedded.ProviderComparisonCount;
import com.korur.oba.apps.skills.render.dto.embedded.SourceFile;
import com.korur.oba.apps.skills.render.enums.FileKind;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.render.enums.SourceKind;
import com.korur.oba.apps.skills.render.helper.DeliveryPaths;
import com.korur.oba.apps.skills.render.helper.ProviderComparisons;
import com.korur.oba.apps.skills.render.mock_data.RenderStore;
import com.korur.oba.apps.skills.render.mock_data.RenderTrees;
import com.korur.oba.apps.skills.skill.enums.SkillPartKind;

import static com.korur.oba.apps.skills.render.mock_data.RenderStore.utf8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RenderQueryServiceImpl#getProviderComparison}: one entry per row of {@link ProviderComparisons} in
 * its order, counts from the version's stored files, a shared skill part counted once per skill, nothing
 * for another organization, null counts without a version; and the screen's refusal of the files and
 * links Skills writes itself.
 */
class RenderQueryServiceProviderComparisonUnitTest {

    private RenderStore store;

    @BeforeEach
    void setUp() {
        store = new RenderStore();
    }

    @Test
    void getProviderComparison_versionWithEveryKind_countsTheFilesOfEachSource() {
        // Arrange
        store.renderService.parse(store.organizationId, store.versionId, everyKind());

        // Act
        List<ProviderComparisonCount> rows = store.renderQueryService.getProviderComparison(store.organizationId, List.of(store.versionId));

        // Assert
        assertEquals(ProviderComparisons.rows().size(), rows.size());
        assertEquals(1, countOf(rows, SourceKind.AGENTS_FILE));
        assertEquals(2, countOf(rows, SourceKind.RULE));
        assertEquals(1, countOf(rows, SourceKind.GUARDRAIL));
        assertEquals(1, countOf(rows, SourceKind.SKILL));
        assertEquals(1, countOf(rows, SourceKind.SUBAGENT));
        assertEquals(2, countOf(rows, SourceKind.HOOK));
        // Roles, workflows and templates are one row: two roles, the base and the added workflow, one template.
        assertEquals(5, countOf(rows, SourceKind.REFERENCED));
    }

    @Test
    void getProviderComparison_rowsThatArePartOfAFile_haveNullCounts() {
        // Arrange
        store.renderService.parse(store.organizationId, store.versionId, everyKind());

        // Act
        List<ProviderComparisonCount> rows = store.renderQueryService.getProviderComparison(store.organizationId, List.of(store.versionId));

        // Assert
        int nullCounts = 0;
        for (ProviderComparisonCount row : rows) {
            if (row.comparison().counted().isEmpty()) {
                assertNull(row.count(), row.comparison().source());
                nullCounts++;
            } else {
                assertNotNull(row.count(), row.comparison().source());
            }
        }
        assertEquals(4, nullCounts);
    }

    @Test
    void getProviderComparison_partSharedByTwoSkills_countsOncePerSkill() {
        // Arrange
        byte[] shared = utf8("interface:\n  display_name: Shared\n");
        store.renderService.parse(store.organizationId, store.versionId, List.of(
                skillFile("alpha"), SourceFile.of(".agents/skills/alpha/agents/openai.yml", FileMode.FILE, shared),
                skillFile("beta"), SourceFile.of(".agents/skills/beta/agents/openai.yml", FileMode.FILE, shared)));

        // Act
        List<ProviderComparisonCount> rows = store.renderQueryService.getProviderComparison(store.organizationId, List.of(store.versionId));

        // Assert
        assertEquals(1, store.toolParameters.size());
        assertEquals(2, countOf(rows, SourceKind.SKILL));
        Integer openai = null;
        for (ProviderComparisonCount row : rows) {
            if (row.comparison().counted().contains(
                    DeliveryPaths.mappingOf(FileKind.SKILL,
                            SkillPartKind.TOOL_PARAMETER, null, null))) {
                openai = row.count();
            }
        }
        assertEquals(2, openai);
    }

    @Test
    void getProviderComparison_versionOfAnotherOrganization_countsZero() {
        // Arrange
        store.renderService.parse(store.organizationId, store.versionId, everyKind());

        // Act
        List<ProviderComparisonCount> rows = store.renderQueryService.getProviderComparison(UUID.randomUUID(), List.of(store.versionId));

        // Assert
        for (ProviderComparisonCount row : rows) {
            if (!row.comparison().counted().isEmpty()) {
                assertEquals(0, row.count(), row.comparison().source());
            }
        }
    }

    @Test
    void getProviderComparison_noVersion_returnsEveryRowWithNullCounts() {
        List<ProviderComparisonCount> rows = store.renderQueryService.getProviderComparison(store.organizationId, List.of());

        assertEquals(ProviderComparisons.rows(), rows.stream().map(ProviderComparisonCount::comparison).toList());
        for (ProviderComparisonCount row : rows) {
            assertNull(row.count());
        }
    }

    @Test
    void screen_codexFilesAndProviderShortcuts_areRefusedAsGeneratedOrDerived() {
        // Act
        List<FileRefusal> refusals = store.renderQueryService.screen(List.of(
                SourceFile.of(".codex/hooks.json", FileMode.FILE, utf8("{}\n")),
                SourceFile.of(".codex/rules/permissions.rules", FileMode.FILE, utf8("# x\n")),
                new SourceFile(".claude/rules", FileMode.SYMLINK, "../.agents/rules", null, null),
                new SourceFile(".claude/templates", FileMode.SYMLINK, "../.agents/templates", null, null)));

        // Assert
        assertEquals(List.of(".codex/hooks.json", ".codex/rules/permissions.rules", ".claude/rules", ".claude/templates"),
                refusals.stream().map(FileRefusal::path).toList());
        for (FileRefusal refusal : refusals) {
            assertEquals("SKL_CFG_028", refusal.errorCode(), refusal.path());
        }
        assertTrue(refusals.get(0).reason().contains("generates .codex/hooks.json from .agents/rules/guardrails/"), refusals.get(0).reason());
        assertTrue(refusals.get(2).reason().contains("adds the link .claude/rules"), refusals.get(2).reason());
    }

    private static int countOf(List<ProviderComparisonCount> rows, SourceKind kind) {
        for (ProviderComparisonCount row : rows) {
            ProviderComparison comparison = row.comparison();
            if (comparison.kind() == kind && !comparison.counted().isEmpty()) {
                return row.count();
            }
        }
        throw new AssertionError(kind);
    }

    private static List<SourceFile> everyKind() {
        List<SourceFile> tree = new ArrayList<>(RenderTrees.base());
        tree.add(SourceFile.of(".agents/workflows/ship.md", FileMode.FILE, utf8("# Ship\n")));
        tree.add(SourceFile.of(".agents/rules/guardrails/protect-secrets.md", FileMode.FILE, utf8("---\ntype: PERMISSION\ncategory: SECURITY\n"
                + "description: Keep secrets out of sessions\nguardType: FILE\ndecision: DENY\npatterns:\n  - ./.env\n---\nNever read secret files.\n")));
        return tree;
    }

    private static SourceFile skillFile(String name) {
        return SourceFile.of(".agents/skills/" + name + "/SKILL.md", FileMode.FILE,
                utf8("---\nname: " + name + "\ndescription: The " + name + " skill\n---\n\n# " + name + "\n"));
    }
}
