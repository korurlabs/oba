package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.skills.agentsfile.enums.AgentsFilePlacement;
import com.korur.oba.apps.skills.render.constant.GeminiCliPathConstant;
import com.korur.oba.apps.skills.render.dto.embedded.PathMapping;
import com.korur.oba.apps.skills.render.dto.embedded.ProviderReadPath;
import com.korur.oba.apps.skills.render.enums.AgentProvider;
import com.korur.oba.apps.skills.render.enums.FileKind;
import com.korur.oba.apps.skills.render.enums.ProviderShortcutName;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The reads of Cursor and Gemini CLI against the delivery rows: only those two providers are listed, no
 * provider reads one path twice, every read ends at a delivered row, and Claude Code and Codex, whose
 * cells {@link ProviderComparisons} states itself, are refused.
 */
class ProviderReadPathsUnitTest {

    private static final List<AgentProvider> LISTED = List.of(AgentProvider.CURSOR, AgentProvider.GEMINI_CLI);

    @Test
    void pathsOf_claudeCodeAndCodex_throwsIllegalArgument() {
        assertThrows(IllegalArgumentException.class, () -> ProviderReadPaths.pathsOf(AgentProvider.CLAUDE_CODE));
        assertThrows(IllegalArgumentException.class, () -> ProviderReadPaths.pathsOf(AgentProvider.CODEX));
    }

    @Test
    void pathsOf_cursorAndGeminiCli_readEveryPathOnceAndOnlyRowsOfTheMapping() {
        for (AgentProvider provider : LISTED) {
            List<ProviderReadPath> paths = ProviderReadPaths.pathsOf(provider);
            assertFalse(paths.isEmpty(), provider.name());
            Set<String> readPaths = new HashSet<>();
            for (ProviderReadPath path : paths) {
                assertEquals(provider, path.provider());
                assertTrue(readPaths.add(path.readPath()), provider + " reads " + path.readPath() + " twice");
                assertTrue(DeliveryPaths.mappings().contains(path.source()), path.readPath());
                if (path.link() != null) {
                    assertEquals(FileKind.PROVIDER_SHORTCUT, path.link().kind(), path.readPath());
                }
            }
        }
    }

    @Test
    void pathsOf_cursorAndGeminiCli_readTheRootAgentsFileFirstThroughItsLink() {
        for (AgentProvider provider : LISTED) {
            ProviderReadPath first = ProviderReadPaths.pathsOf(provider).get(0);

            assertEquals("AGENTS.md", first.readPath(), provider.name());
            assertEquals(DeliveryPaths.mappingOf(FileKind.PROVIDER_SHORTCUT, null, null, ProviderShortcutName.ROOT_AGENTS_FILE), first.link(), provider.name());
            assertEquals(agents(AgentsFilePlacement.AGENTS_DIR), first.source(), provider.name());
        }
    }

    @Test
    void pathsOf_geminiCli_notesThatItNeedsASettingToReadAgentsFile() {
        assertEquals(GeminiCliPathConstant.PROVIDER_NOTE_GEMINI_AGENTS_FILE, ProviderReadPaths.pathsOf(AgentProvider.GEMINI_CLI).get(0).note());
        assertNull(ProviderReadPaths.pathsOf(AgentProvider.CURSOR).get(0).note());
    }

    @Test
    void pathsOf_cursorAndGeminiCli_readTheMountAgentsFileAndTheSkillsDirectly() {
        for (AgentProvider provider : LISTED) {
            ProviderReadPath mounted = read(provider, "<rootPath>/AGENTS.md");
            ProviderReadPath skills = read(provider, ".agents/skills/<name>/SKILL.md");

            assertNull(mounted.link(), provider.name());
            assertEquals(agents(AgentsFilePlacement.MOUNT_ROOT), mounted.source(), provider.name());
            assertNull(skills.link(), provider.name());
            assertEquals(FileKind.SKILL, skills.source().kind(), provider.name());
        }
    }

    @Test
    void pathsOf_cursorAndGeminiCli_readTheKindsAgentsFileNamesDirectly() {
        List<FileKind> expected = List.of(FileKind.RULE, FileKind.GUARDRAIL, FileKind.ROLE, FileKind.WORKFLOW,
                FileKind.TEMPLATE, FileKind.CONVENTION);
        for (AgentProvider provider : LISTED) {
            List<FileKind> named = new ArrayList<>();
            for (ProviderReadPath path : ProviderReadPaths.pathsOf(provider)) {
                if (path.link() == null && path.source().kind() != FileKind.AGENTS_FILE && path.source().kind() != FileKind.SKILL) {
                    named.add(path.source().kind());
                    assertEquals(path.source().pathPattern(), path.readPath(), provider.name());
                }
            }
            assertEquals(expected, named, provider.name());
        }
    }

    private static ProviderReadPath read(AgentProvider provider, String readPath) {
        for (ProviderReadPath path : ProviderReadPaths.pathsOf(provider)) {
            if (path.readPath().equals(readPath)) {
                return path;
            }
        }
        throw new AssertionError(provider + " has no read of " + readPath);
    }

    private static PathMapping agents(AgentsFilePlacement placement) {
        return DeliveryPaths.mappingOf(FileKind.AGENTS_FILE, null, placement, null);
    }
}
