package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.skills.agentsfile.enums.AgentsFilePlacement;
import com.korur.oba.apps.skills.render.constant.RenderConstant;
import com.korur.oba.apps.skills.render.dto.embedded.PathMapping;
import com.korur.oba.apps.skills.render.dto.embedded.ProviderComparison;
import com.korur.oba.apps.skills.render.dto.embedded.ProviderComparisonCell;
import com.korur.oba.apps.skills.render.dto.embedded.ProviderComparisonCount;
import com.korur.oba.apps.skills.render.dto.embedded.ProviderReadPath;
import com.korur.oba.apps.skills.render.enums.AgentProvider;
import com.korur.oba.apps.skills.render.enums.FileKind;
import com.korur.oba.apps.skills.render.enums.ProviderDeliveryMethod;
import com.korur.oba.apps.skills.render.enums.SourceKind;
import com.korur.oba.apps.skills.skill.enums.SkillPartKind;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rows of the path mapping page: a cell for every provider in enum order, the Cursor and Gemini CLI
 * cells taken from their reads, and the count of a row, which is null without a version and for a row
 * that is only part of a file.
 */
class ProviderComparisonsUnitTest {

    private static final List<SourceKind> PART_OF_A_FILE = List.of(SourceKind.SKILL_EXTRA, SourceKind.SETTINGS);

    @Test
    void rows_everyRow_hasOneCellPerProviderInEnumOrder() {
        for (ProviderComparison row : ProviderComparisons.rows()) {
            List<AgentProvider> providers = new ArrayList<>();
            for (ProviderComparisonCell cell : row.providers()) {
                providers.add(cell.provider());
            }
            assertEquals(List.of(AgentProvider.values()), providers, row.source());
        }
    }

    @Test
    void rows_notReadCell_hasNoPathAndANote_otherCellsHaveAPath() {
        for (ProviderComparison row : ProviderComparisons.rows()) {
            for (ProviderComparisonCell cell : row.providers()) {
                if (cell.delivery() == ProviderDeliveryMethod.NOT_READ) {
                    assertNull(cell.path(), row.source() + " " + cell.provider());
                    assertNotNull(cell.note(), row.source() + " " + cell.provider());
                } else {
                    assertNotNull(cell.path(), row.source() + " " + cell.provider());
                }
            }
        }
    }

    @Test
    void rows_cursorAndGeminiCli_takeTheirCellsFromTheirReads() {
        for (AgentProvider provider : List.of(AgentProvider.CURSOR, AgentProvider.GEMINI_CLI)) {
            ProviderComparison agents = rowOfKind(SourceKind.AGENTS_FILE);
            ProviderComparisonCell shortcut = cellOf(agents, provider);
            ProviderReadPath read = ProviderReadPaths.pathsOf(provider).get(0);
            assertEquals(ProviderDeliveryMethod.SHORTCUT, shortcut.delivery(), provider.name());
            assertEquals(read.readPath(), shortcut.path(), provider.name());
            assertEquals(read.note(), shortcut.note(), provider.name());

            ProviderComparisonCell skill = cellOf(rowOfKind(SourceKind.SKILL), provider);
            assertEquals(ProviderDeliveryMethod.READS_ITSELF, skill.delivery(), provider.name());
            assertEquals(".agents/skills/<name>/SKILL.md", skill.path(), provider.name());

            ProviderComparisonCell settings = cellOf(rowOfKind(SourceKind.SETTINGS), provider);
            assertEquals(ProviderDeliveryMethod.NOT_READ, settings.delivery(), provider.name());
            assertEquals(RenderConstant.COMPARE_NOTE_NOT_CHECKED, settings.note(), provider.name());
        }
    }

    @Test
    void count_partOfAFileRows_haveNoCountEvenWithCounts() {
        Map<PathMapping, Integer> counts = new HashMap<>();
        for (PathMapping mapping : DeliveryPaths.mappings()) {
            counts.put(mapping, 5);
        }
        int checked = 0;
        for (ProviderComparison row : ProviderComparisons.rows()) {
            if (row.kind() == SourceKind.SETTINGS || (row.kind() == SourceKind.SKILL_EXTRA && row.counted().isEmpty())) {
                assertTrue(row.counted().isEmpty(), row.source());
                assertNull(ProviderComparisons.count(row, counts).count(), row.source());
                checked++;
            }
        }
        // The other-settings-keys row and the three SKILL.md key rows.
        assertEquals(4, checked);
    }

    @Test
    void count_openaiYamlRow_countsTheToolParameterPartOfSkills() {
        ProviderComparison openai = null;
        for (ProviderComparison row : ProviderComparisons.rows()) {
            if (row.kind() == SourceKind.SKILL_EXTRA && !row.counted().isEmpty()) {
                openai = row;
            }
        }
        assertNotNull(openai);
        PathMapping toolParameter = DeliveryPaths.mappingOf(FileKind.SKILL, SkillPartKind.TOOL_PARAMETER, null, null);
        assertEquals(List.of(toolParameter), openai.counted());

        assertEquals(3, ProviderComparisons.count(openai, Map.of(toolParameter, 3)).count());
    }

    @Test
    void count_noCounts_leavesEveryCountNull() {
        for (ProviderComparison row : ProviderComparisons.rows()) {
            ProviderComparisonCount count = ProviderComparisons.count(row, null);

            assertEquals(row, count.comparison());
            assertNull(count.count(), row.source());
        }
    }

    @Test
    void count_rowOfSeveralFolders_sumsThemAndAMissingRowCountsZero() {
        ProviderComparison referenced = rowOfKind(SourceKind.REFERENCED);
        Map<PathMapping, Integer> counts = new HashMap<>();
        counts.put(referenced.counted().get(0), 2);
        counts.put(referenced.counted().get(2), 5);

        assertEquals(3, referenced.counted().size());
        assertEquals(7, ProviderComparisons.count(referenced, counts).count());
        assertEquals(0, ProviderComparisons.count(referenced, Map.of()).count());
    }

    @Test
    void count_rulesRow_countsTheRuleFilesOnly() {
        ProviderComparison rules = rowOfKind(SourceKind.RULE);
        PathMapping rule = DeliveryPaths.mappingOf(FileKind.RULE, null, null, null);
        PathMapping agents = DeliveryPaths.mappingOf(FileKind.AGENTS_FILE, null, AgentsFilePlacement.AGENTS_DIR, null);

        assertEquals(4, ProviderComparisons.count(rules, Map.of(rule, 4, agents, 9)).count());
    }

    private static ProviderComparison rowOfKind(SourceKind kind) {
        for (ProviderComparison row : ProviderComparisons.rows()) {
            if (row.kind() == kind) {
                return row;
            }
        }
        throw new AssertionError(kind);
    }

    private static ProviderComparisonCell cellOf(ProviderComparison row, AgentProvider provider) {
        for (ProviderComparisonCell cell : row.providers()) {
            if (cell.provider() == provider) {
                return cell;
            }
        }
        throw new AssertionError(provider);
    }
}
