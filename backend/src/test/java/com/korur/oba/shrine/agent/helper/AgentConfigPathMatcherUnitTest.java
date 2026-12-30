package com.korur.oba.shrine.agent.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;

class AgentConfigPathMatcherUnitTest {

    private final AgentConfigPathMatcher matcher = new AgentConfigPathMatcher();

    /**
     * Paths that steer an agent count as agent configuration: the top-level .github directory and anything under it, a
     * .agents, .claude, .codex or .skills directory at any depth and any file inside it, and AGENTS.md, CLAUDE.md,
     * CLAUDE.local.md or .mcp.json in any directory, with names compared ignoring case.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            ".github/workflows/ci.yml",
            ".github/CODEOWNERS",
            ".agents/rules/core.md",
            "apps/web/.agents/skills/x/SKILL.md",
            ".claude/settings.json",
            "backend/.claude/agents/reviewer.md",
            ".Codex/hooks.json",
            "tools/.codex/x",
            ".skills/config.json",
            "tools/.skills/hooks/record.sh",
            "AGENTS.md",
            "backend/AGENTS.md",
            "CLAUDE.md",
            "frontend/apps/web/CLAUDE.md",
            "CLAUDE.local.md",
            ".mcp.json",
            "services/api/.mcp.json",
            "claude.md",
            ".Claude/settings.json",
            ".github",
            ".claude",
            ".codex",
            ".skills",
            "docs/.agents",
            "tools/.Claude"
    })
    void isAgentConfigPath_agentConfiguration_returnsTrue(String path) {
        // Act and Assert
        assertThat(matcher.isAgentConfigPath(path)).isTrue();
    }

    /**
     * Paths that only resemble agent configuration do not count: a .github directory below the root, a name that merely
     * contains github or claude, a configuration file name with an extra suffix, a configuration directory name with an
     * extra prefix or suffix, and mcp.json without its leading dot.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "README.md",
            "docs/github/setup.md",
            "backend/.github/workflows/ci.yml",
            "src/claude.ts",
            "agents/AGENTS.md.bak",
            "docs/CLAUDE.md.txt",
            "docs/.github",
            ".claude-old",
            ".codex-old",
            "mcp.json",
            ".agentsrc"
    })
    void isAgentConfigPath_otherPath_returnsFalse(String path) {
        // Act and Assert
        assertThat(matcher.isAgentConfigPath(path)).isFalse();
    }

    /**
     * A null or empty path is not agent configuration.
     */
    @Test
    void isAgentConfigPath_nullOrEmpty_returnsFalse() {
        // Act and Assert
        assertThat(matcher.isAgentConfigPath(null)).isFalse();
        assertThat(matcher.isAgentConfigPath("")).isFalse();
    }

    /**
     * Of changed files that mix code and agent configuration, with one configuration file listed twice, only the
     * configuration paths are listed, each once and in the order GitHub listed them.
     */
    @Test
    void findAgentConfigPaths_mixedFiles_listsTheMatchesOnceInGithubOrder() {
        // Arrange
        List<GithubPullRequestFilePayload> files = List.of(
                new GithubPullRequestFilePayload("src/App.java", null, "modified"),
                new GithubPullRequestFilePayload(".claude/settings.json", null, "modified"),
                new GithubPullRequestFilePayload("AGENTS.md", null, "added"),
                new GithubPullRequestFilePayload(".claude/settings.json", null, "modified"));

        // Act
        List<String> result = matcher.findAgentConfigPaths(files);

        // Assert
        assertThat(result).containsExactly(".claude/settings.json", "AGENTS.md");
    }

    /**
     * A rename of CLAUDE.md to an ordinary file lists the previous path, because moving the file away also changes what
     * an agent reads.
     */
    @Test
    void findAgentConfigPaths_renameAwayFromConfig_listsThePreviousPath() {
        // Arrange
        List<GithubPullRequestFilePayload> files = List.of(
                new GithubPullRequestFilePayload("docs/old-rules.md", "CLAUDE.md", "renamed"));

        // Act
        List<String> result = matcher.findAgentConfigPaths(files);

        // Assert
        assertThat(result).containsExactly("CLAUDE.md");
    }

    /**
     * A rename that moves a path named .claude away and one that moves a path to tools/.skills each list their
     * configuration path. GitHub lists a symbolic link or a submodule as one path, and a link named like a
     * configuration directory makes the files it points at agent configuration.
     */
    @Test
    void findAgentConfigPaths_renameToOrFromAConfigDirectoryEntry_listsThatPath() {
        // Arrange: a link named .claude renamed away, and another link renamed to tools/.skills
        List<GithubPullRequestFilePayload> files = List.of(
                new GithubPullRequestFilePayload("notes", ".claude", "renamed"),
                new GithubPullRequestFilePayload("tools/.skills", "tools/skills-old", "renamed"));

        // Act
        List<String> result = matcher.findAgentConfigPaths(files);

        // Assert
        assertThat(result).containsExactly(".claude", "tools/.skills");
    }

    /**
     * Changed files without agent configuration give an empty list.
     */
    @Test
    void findAgentConfigPaths_noConfigChanged_returnsEmpty() {
        // Arrange
        List<GithubPullRequestFilePayload> files = List.of(
                new GithubPullRequestFilePayload("src/App.java", null, "modified"));

        // Act and Assert
        assertThat(matcher.findAgentConfigPaths(files)).isEmpty();
    }
}
