package com.korur.oba.apps.kaya.render.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kaya.agentsfile.enums.AgentsFilePlacement;
import com.korur.oba.apps.kaya.render.constant.RenderConstant;
import com.korur.oba.apps.kaya.render.dto.embedded.PathMapping;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolComparison;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolComparisonCell;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolComparisonCount;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolPath;
import com.korur.oba.apps.kaya.render.enums.AgentTool;
import com.korur.oba.apps.kaya.render.enums.FileKind;
import com.korur.oba.apps.kaya.render.enums.SourceKind;
import com.korur.oba.apps.kaya.render.enums.ToolDelivery;
import com.korur.oba.apps.kaya.skill.enums.SkillPartKind;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rows of the path mapping page: a cell for every tool in enum order, the Cursor and Gemini CLI
 * cells taken from their reads, and the count of a row, which is null without a version and for a row
 * that is only part of a file.
 */
class ToolComparisonsUnitTest {

    private static final List<SourceKind> PART_OF_A_FILE = List.of(SourceKind.SKILL_EXTRA, SourceKind.SETTINGS);

    @Test
    void rows_everyRow_hasOneCellPerToolInEnumOrder() {
        for (ToolComparison row : ToolComparisons.rows()) {
            List<AgentTool> tools = new ArrayList<>();
            for (ToolComparisonCell cell : row.tools()) {
                tools.add(cell.tool());
            }
            assertEquals(List.of(AgentTool.values()), tools, row.source());
        }
    }

    @Test
    void rows_notReadCell_hasNoPathAndANote_otherCellsHaveAPath() {
        for (ToolComparison row : ToolComparisons.rows()) {
            for (ToolComparisonCell cell : row.tools()) {
                if (cell.delivery() == ToolDelivery.NOT_READ) {
                    assertNull(cell.path(), row.source() + " " + cell.tool());
                    assertNotNull(cell.note(), row.source() + " " + cell.tool());
                } else {
                    assertNotNull(cell.path(), row.source() + " " + cell.tool());
                }
            }
        }
    }

    @Test
    void rows_cursorAndGeminiCli_takeTheirCellsFromTheirReads() {
        for (AgentTool tool : List.of(AgentTool.CURSOR, AgentTool.GEMINI_CLI)) {
            ToolComparison agents = rowOfKind(SourceKind.AGENTS_FILE);
            ToolComparisonCell shortcut = cellOf(agents, tool);
            ToolPath read = ToolPaths.pathsOf(tool).get(0);
            assertEquals(ToolDelivery.SHORTCUT, shortcut.delivery(), tool.name());
            assertEquals(read.readPath(), shortcut.path(), tool.name());
            assertEquals(read.note(), shortcut.note(), tool.name());

            ToolComparisonCell skill = cellOf(rowOfKind(SourceKind.SKILL), tool);
            assertEquals(ToolDelivery.READS_ITSELF, skill.delivery(), tool.name());
            assertEquals(".agents/skills/<name>/SKILL.md", skill.path(), tool.name());

            ToolComparisonCell settings = cellOf(rowOfKind(SourceKind.SETTINGS), tool);
            assertEquals(ToolDelivery.NOT_READ, settings.delivery(), tool.name());
            assertEquals(RenderConstant.COMPARE_NOTE_NOT_CHECKED, settings.note(), tool.name());
        }
    }

    @Test
    void count_partOfAFileRows_haveNoCountEvenWithCounts() {
        Map<PathMapping, Integer> counts = new HashMap<>();
        for (PathMapping mapping : DeliveryPaths.mappings()) {
            counts.put(mapping, 5);
        }
        int checked = 0;
        for (ToolComparison row : ToolComparisons.rows()) {
            if (row.kind() == SourceKind.SETTINGS || (row.kind() == SourceKind.SKILL_EXTRA && row.counted().isEmpty())) {
                assertTrue(row.counted().isEmpty(), row.source());
                assertNull(ToolComparisons.count(row, counts).count(), row.source());
                checked++;
            }
        }
        // Three settings rows and the three SKILL.md key rows.
        assertEquals(6, checked);
    }

    @Test
    void count_openaiYamlRow_countsTheToolParameterPartOfSkills() {
        ToolComparison openai = null;
        for (ToolComparison row : ToolComparisons.rows()) {
            if (row.kind() == SourceKind.SKILL_EXTRA && !row.counted().isEmpty()) {
                openai = row;
            }
        }
        assertNotNull(openai);
        PathMapping toolParameter = DeliveryPaths.mappingOf(FileKind.SKILL, SkillPartKind.TOOL_PARAMETER, null, null);
        assertEquals(List.of(toolParameter), openai.counted());

        assertEquals(3, ToolComparisons.count(openai, Map.of(toolParameter, 3)).count());
    }

    @Test
    void count_noCounts_leavesEveryCountNull() {
        for (ToolComparison row : ToolComparisons.rows()) {
            ToolComparisonCount count = ToolComparisons.count(row, null);

            assertEquals(row, count.comparison());
            assertNull(count.count(), row.source());
        }
    }

    @Test
    void count_rowOfSeveralFolders_sumsThemAndAMissingRowCountsZero() {
        ToolComparison referenced = rowOfKind(SourceKind.REFERENCED);
        Map<PathMapping, Integer> counts = new HashMap<>();
        counts.put(referenced.counted().get(0), 2);
        counts.put(referenced.counted().get(2), 5);

        assertEquals(3, referenced.counted().size());
        assertEquals(7, ToolComparisons.count(referenced, counts).count());
        assertEquals(0, ToolComparisons.count(referenced, Map.of()).count());
    }

    @Test
    void count_rulesRow_countsTheRuleFilesOnly() {
        ToolComparison rules = rowOfKind(SourceKind.RULE);
        PathMapping rule = DeliveryPaths.mappingOf(FileKind.RULE, null, null, null);
        PathMapping agents = DeliveryPaths.mappingOf(FileKind.AGENTS_FILE, null, AgentsFilePlacement.AGENTS_DIR, null);

        assertEquals(4, ToolComparisons.count(rules, Map.of(rule, 4, agents, 9)).count());
    }

    private static ToolComparison rowOfKind(SourceKind kind) {
        for (ToolComparison row : ToolComparisons.rows()) {
            if (row.kind() == kind) {
                return row;
            }
        }
        throw new AssertionError(kind);
    }

    private static ToolComparisonCell cellOf(ToolComparison row, AgentTool tool) {
        for (ToolComparisonCell cell : row.tools()) {
            if (cell.tool() == tool) {
                return cell;
            }
        }
        throw new AssertionError(tool);
    }
}
