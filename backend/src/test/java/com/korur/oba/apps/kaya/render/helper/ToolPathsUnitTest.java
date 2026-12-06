package com.korur.oba.apps.kaya.render.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kaya.agentsfile.enums.AgentsFilePlacement;
import com.korur.oba.apps.kaya.render.constant.GeminiCliPathConstant;
import com.korur.oba.apps.kaya.render.dto.embedded.PathMapping;
import com.korur.oba.apps.kaya.render.dto.embedded.ToolPath;
import com.korur.oba.apps.kaya.render.enums.AgentTool;
import com.korur.oba.apps.kaya.render.enums.FileKind;
import com.korur.oba.apps.kaya.render.enums.ToolLinkName;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The reads of Cursor and Gemini CLI against the delivery rows: only those two tools are listed, no
 * tool reads one path twice, every read ends at a delivered row, and Claude Code and Codex, whose
 * cells {@link ToolComparisons} states itself, are refused.
 */
class ToolPathsUnitTest {

    private static final List<AgentTool> LISTED = List.of(AgentTool.CURSOR, AgentTool.GEMINI_CLI);

    @Test
    void pathsOf_claudeCodeAndCodex_throwsIllegalArgument() {
        assertThrows(IllegalArgumentException.class, () -> ToolPaths.pathsOf(AgentTool.CLAUDE_CODE));
        assertThrows(IllegalArgumentException.class, () -> ToolPaths.pathsOf(AgentTool.CODEX));
    }

    @Test
    void pathsOf_cursorAndGeminiCli_readEveryPathOnceAndOnlyRowsOfTheMapping() {
        for (AgentTool tool : LISTED) {
            List<ToolPath> paths = ToolPaths.pathsOf(tool);
            assertFalse(paths.isEmpty(), tool.name());
            Set<String> readPaths = new HashSet<>();
            for (ToolPath path : paths) {
                assertEquals(tool, path.tool());
                assertTrue(readPaths.add(path.readPath()), tool + " reads " + path.readPath() + " twice");
                assertTrue(DeliveryPaths.mappings().contains(path.source()), path.readPath());
                if (path.link() != null) {
                    assertEquals(FileKind.TOOL_LINK, path.link().kind(), path.readPath());
                }
            }
        }
    }

    @Test
    void pathsOf_cursorAndGeminiCli_readTheRootAgentsFileFirstThroughItsLink() {
        for (AgentTool tool : LISTED) {
            ToolPath first = ToolPaths.pathsOf(tool).get(0);

            assertEquals("AGENTS.md", first.readPath(), tool.name());
            assertEquals(DeliveryPaths.mappingOf(FileKind.TOOL_LINK, null, null, ToolLinkName.ROOT_AGENTS_FILE), first.link(), tool.name());
            assertEquals(agents(AgentsFilePlacement.AGENTS_DIR), first.source(), tool.name());
        }
    }

    @Test
    void pathsOf_geminiCli_notesThatItNeedsASettingToReadAgentsFile() {
        assertEquals(GeminiCliPathConstant.TOOL_NOTE_GEMINI_AGENTS_FILE, ToolPaths.pathsOf(AgentTool.GEMINI_CLI).get(0).note());
        assertNull(ToolPaths.pathsOf(AgentTool.CURSOR).get(0).note());
    }

    @Test
    void pathsOf_cursorAndGeminiCli_readTheMountAgentsFileAndTheSkillsDirectly() {
        for (AgentTool tool : LISTED) {
            ToolPath mounted = read(tool, "<rootPath>/AGENTS.md");
            ToolPath skills = read(tool, ".agents/skills/<name>/SKILL.md");

            assertNull(mounted.link(), tool.name());
            assertEquals(agents(AgentsFilePlacement.MOUNT_ROOT), mounted.source(), tool.name());
            assertNull(skills.link(), tool.name());
            assertEquals(FileKind.SKILL, skills.source().kind(), tool.name());
        }
    }

    @Test
    void pathsOf_cursorAndGeminiCli_readTheKindsAgentsFileNamesDirectly() {
        List<FileKind> expected = List.of(FileKind.RULE, FileKind.GUARDRAIL, FileKind.ROLE, FileKind.WORKFLOW,
                FileKind.TEMPLATE, FileKind.CONVENTION);
        for (AgentTool tool : LISTED) {
            List<FileKind> named = new ArrayList<>();
            for (ToolPath path : ToolPaths.pathsOf(tool)) {
                if (path.link() == null && path.source().kind() != FileKind.AGENTS_FILE && path.source().kind() != FileKind.SKILL) {
                    named.add(path.source().kind());
                    assertEquals(path.source().pathPattern(), path.readPath(), tool.name());
                }
            }
            assertEquals(expected, named, tool.name());
        }
    }

    private static ToolPath read(AgentTool tool, String readPath) {
        for (ToolPath path : ToolPaths.pathsOf(tool)) {
            if (path.readPath().equals(readPath)) {
                return path;
            }
        }
        throw new AssertionError(tool + " has no read of " + readPath);
    }

    private static PathMapping agents(AgentsFilePlacement placement) {
        return DeliveryPaths.mappingOf(FileKind.AGENTS_FILE, null, placement, null);
    }
}
