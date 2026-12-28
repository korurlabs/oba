package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Purpose:
 * The active rules of one branch.
 *
 * Bigger picture:
 * GitHub gives no total, so a full page is the only sign that rules may be missing.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 * @param rules    the rules read, in GitHub's order; never null, empty when the branch has none
 * @param complete false when the read returned a full page, so further rules may be missing
 */
public record GithubBranchRuleListPayload(
        List<GithubBranchRulePayload> rules,
        boolean complete
) {
}
