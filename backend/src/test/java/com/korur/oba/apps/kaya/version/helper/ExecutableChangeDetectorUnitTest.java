package com.korur.oba.apps.kaya.version.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 2. Third-party
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kaya.render.dto.embedded.RenderedFile;
import com.korur.oba.apps.kaya.render.enums.FileMode;
import com.korur.oba.apps.kaya.settings.helper.SettingsParser;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExecutableChangeDetectorUnitTest {

    private final ExecutableChangeDetector detector =
            new ExecutableChangeDetector(new SettingsParser(new ObjectMapper()));

    private static RenderedFile file(String path, String sha256) {
        return new RenderedFile(path, FileMode.FILE, null, null, sha256, null, null);
    }

    private static RenderedFile link(String path, String target) {
        return new RenderedFile(path, FileMode.SYMLINK, target, null, null, null, null);
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void markdownChange_isNotExecutable() {
        assertFalse(detector.isExecutableChange(List.of(file(".agents/rules/core.md", "a")),
                List.of(file(".agents/rules/core.md", "b"), file(".claude/skills/p/SKILL.md", "c")), null, null));
    }

    @Test
    void guardrailAddedChangedOrRemoved_isExecutable() {
        String path = ".agents/rules/guardrails/english.md";
        assertTrue(detector.isExecutableChange(List.of(), List.of(file(path, "a")), null, null));
        assertTrue(detector.isExecutableChange(List.of(file(path, "a")), List.of(file(path, "b")), null, null));
        assertTrue(detector.isExecutableChange(List.of(file(path, "a")), List.of(), null, null));
        assertFalse(detector.isExecutableChange(List.of(file(path, "a")), List.of(file(path, "a")), null, null));
    }

    @Test
    void hookScriptChange_isExecutable() {
        assertTrue(detector.isExecutableChange(List.of(), List.of(file(".agents/hooks/dispatch.sh", "a")), null, null));
        assertTrue(detector.isExecutableChange(List.of(file(".agents/hooks/x.md", "a")), List.of(), null, null));
    }

    @Test
    void executableModeChange_isExecutable() {
        RenderedFile executable = new RenderedFile(".agents/skills/x/run.sh", FileMode.EXECUTABLE, null, null, "a", null, null);
        assertTrue(detector.isExecutableChange(List.of(file(".agents/skills/x/run.sh", "a")), List.of(executable), null, null));
        assertFalse(detector.isExecutableChange(List.of(executable), List.of(executable), null, null));
    }

    @Test
    void pluginCodeUnderClaudeSkills_isExecutable() {
        assertTrue(detector.isExecutableChange(List.of(), List.of(file(".claude/skills/p/index.js", "a")), null, null));
    }

    @Test
    void settingsChange_isExecutableOnlyForHooksOrPermissions() {
        byte[] before = bytes("{\"model\":\"opus\",\"permissions\":{\"allow\":[\"Bash(ls)\"]}}");
        byte[] modelOnly = bytes("{\"model\":\"sonnet\",\"permissions\":{\"allow\":[\"Bash(ls)\"]}}");
        byte[] permission = bytes("{\"model\":\"opus\",\"permissions\":{\"allow\":[\"Bash(ls)\",\"Bash(rm:*)\"]}}");
        List<RenderedFile> old = List.of(file(".claude/settings.json", "a"));
        List<RenderedFile> next = List.of(file(".claude/settings.json", "b"));
        assertFalse(detector.isExecutableChange(old, next, before, modelOnly));
        assertTrue(detector.isExecutableChange(old, next, before, permission));
        assertTrue(detector.isExecutableChange(List.of(), next, null, permission));
    }

    @Test
    void linkUnderClaudeSkillsRetargeted_isExecutable() {
        RenderedFile before = link(".claude/skills/p", "../../.agents/skills/p");
        RenderedFile after = link(".claude/skills/p", "../../.agents/skills/q");
        assertTrue(detector.isExecutableChange(List.of(before), List.of(after), null, null));
        assertTrue(detector.isExecutableChange(List.of(), List.of(link(".claude/skills/p/run.md", "../../../.agents/skills/p/run.sh")),
                null, null));
        assertFalse(detector.isExecutableChange(List.of(before), List.of(before), null, null));
    }

    @Test
    void linkElsewhereToHookCode_isExecutable() {
        assertTrue(detector.isExecutableChange(List.of(),
                List.of(link(".agents/skills/x/run", "../../hooks/dispatch.sh")), null, null));
        List<RenderedFile> chain = List.of(link(".agents/skills/x/run", "alias"),
                link(".agents/skills/x/alias", "../../hooks/dispatch.sh"));
        assertTrue(detector.isExecutableChange(List.of(), chain, null, null));
    }

    @Test
    void linkElsewhereToDocumentation_isNotExecutable() {
        assertFalse(detector.isExecutableChange(List.of(),
                List.of(link(".agents/skills/x/guide.md", "../kazan/SKILL.md")), null, null));
    }

    @Test
    void scriptExposedByAPluginLink_isExecutable() {
        RenderedFile mirror = link(".claude/skills/x", "../../.agents/skills/x");
        List<RenderedFile> before = List.of(mirror, file(".agents/skills/x/run.sh", "a"));
        List<RenderedFile> after = List.of(mirror, file(".agents/skills/x/run.sh", "b"));
        assertTrue(detector.isExecutableChange(before, after, null, null));
        assertTrue(detector.isExecutableChange(List.of(mirror), List.of(mirror, file(".agents/skills/x/lib/index.js", "a")),
                null, null));
    }

    @Test
    void scriptExposedThroughALinkChain_isExecutable() {
        RenderedFile alias = link(".agents/skills/alias", "x");
        RenderedFile mirror = link(".claude/skills/x", "../../.agents/skills/alias");
        assertTrue(detector.isExecutableChange(List.of(alias, mirror),
                List.of(alias, mirror, file(".agents/skills/x/run.sh", "a")), null, null));
    }

    @Test
    void markdownExposedByAPluginLink_isNotExecutable() {
        RenderedFile mirror = link(".claude/skills/x", "../../.agents/skills/x");
        List<RenderedFile> before = List.of(mirror, file(".agents/skills/x/SKILL.md", "a"));
        List<RenderedFile> after = List.of(mirror, file(".agents/skills/x/SKILL.md", "b"),
                file(".agents/skills/x/reference.md", "c"));
        assertFalse(detector.isExecutableChange(before, after, null, null));
    }

    @Test
    void scriptWithoutAPluginLink_isNotExecutable() {
        RenderedFile mirror = link(".claude/skills/x", "../../.agents/skills/x");
        assertFalse(detector.isExecutableChange(List.of(file(".agents/skills/y/run.sh", "a")),
                List.of(file(".agents/skills/y/run.sh", "b")), null, null));
        assertFalse(detector.isExecutableChange(List.of(mirror, file(".agents/skills/xy/run.sh", "a")),
                List.of(mirror, file(".agents/skills/xy/run.sh", "b")), null, null));
    }

    @Nested
    @DisplayName("isExecutableChange: frontmatter that widens what a session may run")
    class IsExecutableChange {

        private static final String SUBAGENT = ".claude/agents/reviewer.md";
        private static final String SKILL = ".agents/skills/kazan/SKILL.md";
        private static final String PLUGIN_SKILL = ".claude/skills/kazan/SKILL.md";

        @ParameterizedTest
        @ValueSource(strings = {"tools", "permissionMode", "hooks", "mcpServers"})
        @DisplayName("A subagent that gains a key granting tools, a permission mode, hooks or MCP servers is executable")
        void subagentGrantKeyAdded_isExecutable(String key) {
            // Arrange
            List<RenderedFile> before = List.of(markdown(SUBAGENT, withFrontmatter("", "Review the change.")));
            List<RenderedFile> after = List.of(markdown(SUBAGENT, withFrontmatter(key + ": first\n", "Review the change.")));

            // Act
            boolean executable = detector.isExecutableChange(before, after, null, null);

            // Assert
            assertTrue(executable);
        }

        @ParameterizedTest
        @ValueSource(strings = {"tools", "permissionMode", "hooks", "mcpServers"})
        @DisplayName("A subagent whose grant key changes its value is executable")
        void subagentGrantKeyChanged_isExecutable(String key) {
            // Arrange
            List<RenderedFile> before = List.of(markdown(SUBAGENT, withFrontmatter(key + ": first\n", "Review the change.")));
            List<RenderedFile> after = List.of(markdown(SUBAGENT, withFrontmatter(key + ": second\n", "Review the change.")));

            // Act
            boolean executable = detector.isExecutableChange(before, after, null, null);

            // Assert
            assertTrue(executable);
        }

        @ParameterizedTest
        @ValueSource(strings = {"tools", "permissionMode", "hooks", "mcpServers"})
        @DisplayName("A subagent that loses a grant key is executable, since an absent tools list grants every tool")
        void subagentGrantKeyRemoved_isExecutable(String key) {
            // Arrange
            List<RenderedFile> before = List.of(markdown(SUBAGENT, withFrontmatter(key + ": first\n", "Review the change.")));
            List<RenderedFile> after = List.of(markdown(SUBAGENT, withFrontmatter("", "Review the change.")));

            // Act
            boolean executable = detector.isExecutableChange(before, after, null, null);

            // Assert
            assertTrue(executable);
        }

        @ParameterizedTest
        @ValueSource(strings = {SKILL, PLUGIN_SKILL})
        @DisplayName("A skill that gains, changes or loses its hooks is executable, in .agents and in .claude")
        void skillHooksAddedChangedOrRemoved_isExecutable(String path) {
            // Arrange
            RenderedFile none = markdown(path, withFrontmatter("", "Use the board."));
            RenderedFile first = markdown(path, withFrontmatter("hooks: first\n", "Use the board."));
            RenderedFile second = markdown(path, withFrontmatter("hooks: second\n", "Use the board."));

            // Act
            boolean added = detector.isExecutableChange(List.of(none), List.of(first), null, null);
            boolean changed = detector.isExecutableChange(List.of(first), List.of(second), null, null);
            boolean removed = detector.isExecutableChange(List.of(first), List.of(none), null, null);

            // Assert
            assertTrue(added);
            assertTrue(changed);
            assertTrue(removed);
        }

        @ParameterizedTest
        @ValueSource(strings = {SKILL, PLUGIN_SKILL})
        @DisplayName("A skill that gains, changes or loses its allowed tools is executable, in .agents and in .claude")
        void skillAllowedToolsAddedChangedOrRemoved_isExecutable(String path) {
            // Arrange
            RenderedFile none = markdown(path, withFrontmatter("", "Use the board."));
            RenderedFile first = markdown(path, withFrontmatter("allowed-tools: Bash(kazan:*)\n", "Use the board."));
            RenderedFile second = markdown(path, withFrontmatter("allowed-tools: Bash(*)\n", "Use the board."));

            // Act
            boolean added = detector.isExecutableChange(List.of(none), List.of(first), null, null);
            boolean changed = detector.isExecutableChange(List.of(first), List.of(second), null, null);
            boolean removed = detector.isExecutableChange(List.of(first), List.of(none), null, null);

            // Assert
            assertTrue(added);
            assertTrue(changed);
            assertTrue(removed);
        }

        @Test
        @DisplayName("A subagent whose body or description changes while its grant keys stay is not executable")
        void subagentBodyOnlyEdit_isNotExecutable() {
            // Arrange
            String keys = "tools: Read, Grep\npermissionMode: plan\n";
            List<RenderedFile> before = List.of(markdown(SUBAGENT, withFrontmatter(keys, "Review the change.")));
            List<RenderedFile> after = List.of(markdown(SUBAGENT,
                    withFrontmatter(keys, "Review the change and name the convention it breaks.")));

            // Act
            boolean executable = detector.isExecutableChange(before, after, null, null);

            // Assert
            assertFalse(executable);
        }

        @Test
        @DisplayName("A skill whose body changes while its hooks and allowed tools stay is not executable")
        void skillBodyOnlyEdit_isNotExecutable() {
            // Arrange
            String keys = "allowed-tools: Bash(kazan:*)\n";
            List<RenderedFile> before = List.of(markdown(SKILL, withFrontmatter(keys, "Use the board.")));
            List<RenderedFile> after = List.of(markdown(SKILL, withFrontmatter(keys, "Use the board, then post.")));

            // Act
            boolean executable = detector.isExecutableChange(before, after, null, null);

            // Assert
            assertFalse(executable);
        }

        @Test
        @DisplayName("A subagent added without any grant key is not executable")
        void subagentAddedWithoutGrantKeys_isNotExecutable() {
            // Arrange
            List<RenderedFile> after = List.of(markdown(SUBAGENT, withFrontmatter("model: sonnet\n", "Review the change.")));

            // Act
            boolean executable = detector.isExecutableChange(List.of(), after, null, null);

            // Assert
            assertFalse(executable);
        }

        @Test
        @DisplayName("A grant key in a rule file is text, not a grant, so it is not executable")
        void grantKeyOutsideSubagentsAndSkills_isNotExecutable() {
            // Arrange
            String rule = ".agents/rules/core.md";
            List<RenderedFile> before = List.of(markdown(rule, withFrontmatter("", "Be brief.")));
            List<RenderedFile> after = List.of(markdown(rule, withFrontmatter("tools: Bash\n", "Be brief.")));

            // Act
            boolean executable = detector.isExecutableChange(before, after, null, null);

            // Assert
            assertFalse(executable);
        }

        @Test
        @DisplayName("A subagent whose frontmatter cannot be read is executable, so it is never approved as harmless")
        void subagentFrontmatterUnreadable_isExecutable() {
            // Arrange
            List<RenderedFile> before = List.of(markdown(SUBAGENT, withFrontmatter("", "Review the change.")));
            List<RenderedFile> after = List.of(markdown(SUBAGENT, "---\nname: reviewer\ntools: [Read\n---\nReview the change.\n"));

            // Act
            boolean executable = detector.isExecutableChange(before, after, null, null);

            // Assert
            assertTrue(executable);
        }

        @ParameterizedTest
        @ValueSource(strings = {SUBAGENT, SKILL})
        @DisplayName("A subagent or SKILL.md added as a link is executable, since its grants live in the file it points at")
        void grantFileLinkAdded_isExecutable(String path) {
            // Arrange
            List<RenderedFile> after = List.of(link(path, "../shared/target.md"));

            // Act
            boolean executable = detector.isExecutableChange(List.of(), after, null, null);

            // Assert
            assertTrue(executable);
        }

        @ParameterizedTest
        @ValueSource(strings = {SUBAGENT, SKILL})
        @DisplayName("A subagent or SKILL.md link pointed at another file is executable, since the new file may grant tools")
        void grantFileLinkRetargeted_isExecutable(String path) {
            // Arrange
            List<RenderedFile> before = List.of(link(path, "../shared/target.md"));
            List<RenderedFile> after = List.of(link(path, "../shared/other.md"));

            // Act
            boolean executable = detector.isExecutableChange(before, after, null, null);

            // Assert
            assertTrue(executable);
        }

        @ParameterizedTest
        @ValueSource(strings = {SUBAGENT, SKILL})
        @DisplayName("A subagent or SKILL.md link that is removed is executable, since the grants it carried are unknown")
        void grantFileLinkRemoved_isExecutable(String path) {
            // Arrange
            List<RenderedFile> before = List.of(link(path, "../shared/target.md"));

            // Act
            boolean executable = detector.isExecutableChange(before, List.of(), null, null);

            // Assert
            assertTrue(executable);
        }

        @ParameterizedTest
        @ValueSource(strings = {SUBAGENT, SKILL})
        @DisplayName("A subagent or SKILL.md replaced by a link is executable, even when the old file granted nothing")
        void grantFileSwappedForALink_isExecutable(String path) {
            // Arrange
            List<RenderedFile> before = List.of(markdown(path, withFrontmatter("", "Review the change.")));
            List<RenderedFile> after = List.of(link(path, "../shared/target.md"));

            // Act
            boolean executable = detector.isExecutableChange(before, after, null, null);

            // Assert
            assertTrue(executable);
        }

        @Test
        @DisplayName("A link elsewhere that is pointed at another rule stays not executable")
        void linkOutsideSubagentsAndSkills_isNotExecutable() {
            // Arrange
            List<RenderedFile> before = List.of(link(".agents/rules/alias.md", "core.md"));
            List<RenderedFile> after = List.of(link(".agents/rules/alias.md", "other.md"));

            // Act
            boolean executable = detector.isExecutableChange(before, after, null, null);

            // Assert
            assertFalse(executable);
        }

        private static RenderedFile markdown(String path, String text) {
            return new RenderedFile(path, FileMode.FILE, null, bytes(text), Integer.toHexString(text.hashCode()), null, null);
        }

        private static String withFrontmatter(String grantLines, String body) {
            return "---\nname: reviewer\ndescription: Reviews a change\n" + grantLines + "---\n" + body + "\n";
        }
    }
}
