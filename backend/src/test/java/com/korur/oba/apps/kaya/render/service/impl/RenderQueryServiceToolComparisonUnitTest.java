package com.korur.oba.apps.kaya.render.service.impl;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.render.dto.embedded.FileRefusal;
import com.korur.oba.apps.kaya.render.dto.embedded.SourceFile;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolComparison;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolComparisonCount;
import com.korur.oba.apps.kaya.render.enums.FileKind;
import com.korur.oba.apps.kaya.render.enums.FileMode;
import com.korur.oba.apps.kaya.render.enums.SourceKind;
import com.korur.oba.apps.kaya.render.helper.DeliveryPaths;
import com.korur.oba.apps.kaya.render.helper.ToolComparisons;
import com.korur.oba.apps.kaya.render.mock_data.RenderStore;
import com.korur.oba.apps.kaya.render.mock_data.RenderTrees;
import com.korur.oba.apps.kaya.skill.enums.SkillPartKind;

import static com.korur.oba.apps.kaya.render.mock_data.RenderStore.utf8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RenderQueryServiceImpl#getToolComparison}: one entry per row of {@link ToolComparisons} in
 * its order, counts from the version's stored files, a shared skill part counted once per skill, nothing
 * for another organization, null counts without a version; and the screen's refusal of the files and
 * links Kaya writes itself.
 */
class RenderQueryServiceToolComparisonUnitTest {

    private RenderStore store;

    @BeforeEach
    void setUp() {
        store = new RenderStore();
    }

    @Test
    void getToolComparison_versionWithEveryKind_countsTheFilesOfEachSource() {
        // Arrange
        store.renderService.parse(store.organizationId, store.versionId, everyKind());

        // Act
        List<ToolComparisonCount> rows = store.renderQueryService.getToolComparison(store.organizationId, List.of(store.versionId));

        // Assert
        assertEquals(ToolComparisons.rows().size(), rows.size());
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
    void getToolComparison_rowsThatArePartOfAFile_haveNullCounts() {
        // Arrange
        store.renderService.parse(store.organizationId, store.versionId, everyKind());

        // Act
        List<ToolComparisonCount> rows = store.renderQueryService.getToolComparison(store.organizationId, List.of(store.versionId));

        // Assert
        int nullCounts = 0;
        for (ToolComparisonCount row : rows) {
            if (row.comparison().counted().isEmpty()) {
                assertNull(row.count(), row.comparison().source());
                nullCounts++;
            } else {
                assertNotNull(row.count(), row.comparison().source());
            }
        }
        assertEquals(6, nullCounts);
    }

    @Test
    void getToolComparison_partSharedByTwoSkills_countsOncePerSkill() {
        // Arrange
        byte[] shared = utf8("interface:\n  display_name: Shared\n");
        store.renderService.parse(store.organizationId, store.versionId, List.of(
                skillFile("alpha"), SourceFile.of(".agents/skills/alpha/agents/openai.yml", FileMode.FILE, shared),
                skillFile("beta"), SourceFile.of(".agents/skills/beta/agents/openai.yml", FileMode.FILE, shared)));

        // Act
        List<ToolComparisonCount> rows = store.renderQueryService.getToolComparison(store.organizationId, List.of(store.versionId));

        // Assert
        assertEquals(1, store.toolParameters.size());
        assertEquals(2, countOf(rows, SourceKind.SKILL));
        Integer openai = null;
        for (ToolComparisonCount row : rows) {
            if (row.comparison().counted().contains(
                    DeliveryPaths.mappingOf(FileKind.SKILL,
                            SkillPartKind.TOOL_PARAMETER, null, null))) {
                openai = row.count();
            }
        }
        assertEquals(2, openai);
    }

    @Test
    void getToolComparison_versionOfAnotherOrganization_countsZero() {
        // Arrange
        store.renderService.parse(store.organizationId, store.versionId, everyKind());

        // Act
        List<ToolComparisonCount> rows = store.renderQueryService.getToolComparison(UUID.randomUUID(), List.of(store.versionId));

        // Assert
        for (ToolComparisonCount row : rows) {
            if (!row.comparison().counted().isEmpty()) {
                assertEquals(0, row.count(), row.comparison().source());
            }
        }
    }

    @Test
    void getToolComparison_noVersion_returnsEveryRowWithNullCounts() {
        List<ToolComparisonCount> rows = store.renderQueryService.getToolComparison(store.organizationId, List.of());

        assertEquals(ToolComparisons.rows(), rows.stream().map(ToolComparisonCount::comparison).toList());
        for (ToolComparisonCount row : rows) {
            assertNull(row.count());
        }
    }

    @Test
    void screen_codexFilesAndToolLinks_areRefusedAsGeneratedOrDerived() {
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
            assertEquals("KAY_CFG_028", refusal.errorCode(), refusal.path());
        }
        assertTrue(refusals.get(0).reason().contains("generates .codex/hooks.json from .claude/settings.json"), refusals.get(0).reason());
        assertTrue(refusals.get(2).reason().contains("adds the link .claude/rules"), refusals.get(2).reason());
    }

    private static int countOf(List<ToolComparisonCount> rows, SourceKind kind) {
        for (ToolComparisonCount row : rows) {
            ToolComparison comparison = row.comparison();
            if (comparison.kind() == kind && !comparison.counted().isEmpty()) {
                return row.count();
            }
        }
        throw new AssertionError(kind);
    }

    private static List<SourceFile> everyKind() {
        List<SourceFile> tree = new ArrayList<>(RenderTrees.base());
        tree.add(SourceFile.of(".agents/workflows/ship.md", FileMode.FILE, utf8("# Ship\n")));
        tree.add(SourceFile.of(".agents/rules/guardrails/protect-secrets.md", FileMode.FILE, utf8("---\ncategory: SECURITY\n"
                + "description: Keep secrets out of sessions\ndeny:\n  - Read(./.env)\n---\nNever read secret files.\n")));
        return tree;
    }

    private static SourceFile skillFile(String name) {
        return SourceFile.of(".agents/skills/" + name + "/SKILL.md", FileMode.FILE,
                utf8("---\nname: " + name + "\ndescription: The " + name + " skill\n---\n\n# " + name + "\n"));
    }
}
