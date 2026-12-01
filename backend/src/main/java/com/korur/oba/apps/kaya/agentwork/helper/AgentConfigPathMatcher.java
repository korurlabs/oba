package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;

/**
 * Finds the changed paths of a pull request that steer an agent working in
 * the repository: the top-level .github directory and everything under it, a
 * .agents, .claude or .kaya directory at any depth and every file inside it,
 * and a file named AGENTS.md, CLAUDE.md, CLAUDE.local.md or .mcp.json in any
 * directory.
 *
 * One list serves both places that guard against a branch steering its own
 * next run: the pull request approval view lists the matching paths, so the
 * approver sees that the pull request changes what the next agent reads, and
 * a fix run that oba would fire by itself on such a pull request waits for a
 * person instead. Two lists could drift apart, and a path missing from the
 * hold would let a run follow the changed text before anyone looked.
 *
 * The directory itself counts, not only the files below it, because GitHub
 * lists a symbolic link or a submodule as one changed path: a link named
 * .claude that points at an ordinary directory makes every file there agent
 * configuration, while none of those files has a matching path.
 *
 * Names are compared ignoring case, because a checkout on a file system that
 * ignores case reads a differently cased file as the same one. A rename is
 * matched on both paths, because moving a file away also changes what an
 * agent reads.
 */
@Component
public class AgentConfigPathMatcher {

    /**
     * Lists the agent configuration paths among the changed files.
     *
     * @param files the changed files as GitHub lists them
     * @return the matching paths, each once, in GitHub's order; a rename adds both of its paths that match
     */
    public List<String> findAgentConfigPaths(List<GithubPullRequestFilePayload> files) {
        Set<String> found = new LinkedHashSet<>();
        for (GithubPullRequestFilePayload file : files) {
            if (isAgentConfigPath(file.filename())) {
                found.add(file.filename());
            }
            if (isAgentConfigPath(file.previousFilename())) {
                found.add(file.previousFilename());
            }
        }
        return new ArrayList<>(found);
    }

    /**
     * Tells whether one path is agent configuration.
     *
     * @param path a path relative to the repository root, nullable
     * @return true when the path is agent configuration; false for null
     */
    public boolean isAgentConfigPath(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        String[] segments = path.toLowerCase(Locale.ROOT).split(AgentRunConstant.PATH_SEPARATOR);
        if (AgentRunConstant.AGENT_CONFIG_ROOT_DIRECTORY.equals(segments[0])) {
            return true;
        }
        for (String segment : segments) {
            if (AgentRunConstant.AGENT_CONFIG_DIRECTORIES.contains(segment)) {
                return true;
            }
        }
        return AgentRunConstant.AGENT_CONFIG_FILE_NAMES.contains(segments[segments.length - 1]);
    }
}
