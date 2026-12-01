package com.korur.oba.apps.kaya.agentwork.helper;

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

    @ParameterizedTest
    @ValueSource(strings = {
            ".github/workflows/ci.yml",
            ".github/CODEOWNERS",
            ".agents/rules/core.md",
            "apps/web/.agents/skills/x/SKILL.md",
            ".claude/settings.json",
            "backend/.claude/agents/reviewer.md",
            ".kaya/config.json",
            "tools/.kaya/hooks/record.sh",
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
            ".kaya",
            "docs/.agents",
            "tools/.Claude"
    })
    void isAgentConfigPath_agentConfiguration_returnsTrue(String path) {
        // Act and Assert
        assertThat(matcher.isAgentConfigPath(path)).isTrue();
    }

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
            "mcp.json",
            ".agentsrc"
    })
    void isAgentConfigPath_otherPath_returnsFalse(String path) {
        // Act and Assert
        assertThat(matcher.isAgentConfigPath(path)).isFalse();
    }

    @Test
    void isAgentConfigPath_nullOrEmpty_returnsFalse() {
        // Act and Assert
        assertThat(matcher.isAgentConfigPath(null)).isFalse();
        assertThat(matcher.isAgentConfigPath("")).isFalse();
    }

    @Test
    void findAgentConfigPaths_mixedFiles_listsTheMatchesOnceInGithubOrder() {
        // Arrange
        List<GithubPullRequestFilePayload> files = List.of(
                new GithubPullRequestFilePayload("src/App.java", null, "modified", null),
                new GithubPullRequestFilePayload(".claude/settings.json", null, "modified", null),
                new GithubPullRequestFilePayload("AGENTS.md", null, "added", null),
                new GithubPullRequestFilePayload(".claude/settings.json", null, "modified", null));

        // Act
        List<String> result = matcher.findAgentConfigPaths(files);

        // Assert
        assertThat(result).containsExactly(".claude/settings.json", "AGENTS.md");
    }

    @Test
    void findAgentConfigPaths_renameAwayFromConfig_listsThePreviousPath() {
        // Arrange
        List<GithubPullRequestFilePayload> files = List.of(
                new GithubPullRequestFilePayload("docs/old-rules.md", "CLAUDE.md", "renamed", null));

        // Act
        List<String> result = matcher.findAgentConfigPaths(files);

        // Assert
        assertThat(result).containsExactly("CLAUDE.md");
    }

    @Test
    void findAgentConfigPaths_renameToOrFromAConfigDirectoryEntry_listsThatPath() {
        // Arrange: a link named .claude renamed away, and another link renamed to tools/.kaya
        List<GithubPullRequestFilePayload> files = List.of(
                new GithubPullRequestFilePayload("notes", ".claude", "renamed", null),
                new GithubPullRequestFilePayload("tools/.kaya", "tools/kaya-old", "renamed", null));

        // Act
        List<String> result = matcher.findAgentConfigPaths(files);

        // Assert
        assertThat(result).containsExactly(".claude", "tools/.kaya");
    }

    @Test
    void findAgentConfigPaths_noConfigChanged_returnsEmpty() {
        // Arrange
        List<GithubPullRequestFilePayload> files = List.of(
                new GithubPullRequestFilePayload("src/App.java", null, "modified", null));

        // Act and Assert
        assertThat(matcher.findAgentConfigPaths(files)).isEmpty();
    }
}
