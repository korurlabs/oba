package com.korur.oba.apps.skills.validation.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.render.helper.FileCandidates;
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.validation.dto.internal.CompositionCandidateInternal;
import com.korur.oba.apps.skills.validation.dto.internal.FileCandidateInternal;
import com.korur.oba.apps.skills.validation.dto.internal.HookRegistrationInternal;
import com.korur.oba.apps.skills.validation.dto.internal.MountCandidateInternal;
import com.korur.oba.apps.skills.validation.dto.internal.PathCandidateInternal;
import com.korur.oba.apps.skills.validation.enums.ViolationRule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompositionRulesUnitTest {

    private static final UUID REPOSITORY = UUID.randomUUID();
    private static final UUID SET = UUID.randomUUID();

    private final CompositionRules rules = new CompositionRules();

    private static PathCandidateInternal file(String path, int size, boolean alwaysOn) {
        return new PathCandidateInternal(path, false, null, size, alwaysOn, SET);
    }

    private static PathCandidateInternal link(String path, String target) {
        return new PathCandidateInternal(path, true, target, null, false, SET);
    }

    private List<ViolationRule> rulesOf(List<PathCandidateInternal> files) {
        return rules.validate(composition(files, List.of())).stream().map(Violation::rule).toList();
    }

    private static CompositionCandidateInternal composition(List<PathCandidateInternal> files, List<HookRegistrationInternal> hooks) {
        return new CompositionCandidateInternal(REPOSITORY, files, List.of(), hooks, List.of(), List.of());
    }

    @Test
    void validate_hookScriptDeliveredAsExecutable_isFine() {
        List<HookRegistrationInternal> hooks = List.of(new HookRegistrationInternal(".agents/rules/guardrails/attribution.md",
                ".agents/hooks/pre-bash-attribution.sh", true));
        assertEquals(List.of(), rules.validate(composition(List.of(), hooks)));
    }

    @Test
    void validate_hookScriptNotDelivered_isHookScriptMissing() {
        List<HookRegistrationInternal> hooks = List.of(
                new HookRegistrationInternal(".agents/rules/guardrails/attribution.md", ".agents/hooks/pre-bash-attribution.sh", false),
                new HookRegistrationInternal(".agents/rules/guardrails/skill-log.md", ".agents/hooks/skill-log.sh", true));

        List<Violation> violations = rules.validate(composition(List.of(), hooks));

        assertEquals(List.of(ViolationRule.HOOK_SCRIPT_MISSING), violations.stream().map(Violation::rule).toList());
        assertEquals(".agents/rules/guardrails/attribution.md", violations.get(0).path());
        assertEquals(REPOSITORY, violations.get(0).repositoryId());
        assertTrue(violations.get(0).message().contains(".agents/hooks/pre-bash-attribution.sh"));
    }

    @Test
    void validate_symlinkToADeliveredDirectory_isFine() {
        List<PathCandidateInternal> files = List.of(file(".agents/skills/kazan/SKILL.md", 10, false),
                link(".claude/skills/kazan", "../../.agents/skills/kazan"));
        assertEquals(List.of(), rulesOf(files));
    }

    @Test
    void validate_providerShortcutsToDeliveredDirectories_areFine() {
        List<PathCandidateInternal> files = List.of(file(".agents/rules/core.md", 10, true), file(".agents/templates/HANDOFF.md", 10, false),
                link(".claude/rules", "../.agents/rules"), link(".claude/templates", "../.agents/templates"));
        assertEquals(List.of(), rulesOf(files));
    }

    @Test
    void validate_providerShortcutToADirectoryWithoutFiles_isDangling() {
        List<PathCandidateInternal> files = List.of(file(".agents/rules/core.md", 10, true), link(".claude/templates", "../.agents/templates"));
        assertEquals(List.of(ViolationRule.SYMLINK_DANGLING), rulesOf(files));
    }

    @Test
    void validate_linkToADirectorySkillsDoesNotDeliver_isRefused() {
        List<PathCandidateInternal> files = List.of(file(".agents/rules/core.md", 10, true), link(".claude/rules", "../.git"),
                link(".claude/templates", "../.agents"));
        assertEquals(List.of(ViolationRule.SYMLINK_TARGET_NOT_ALLOWED, ViolationRule.SYMLINK_TARGET_NOT_ALLOWED),
                rulesOf(files));
    }

    @Test
    void validateLinks_providerShortcutOfAVersion_isFine() {
        assertEquals(List.of(), linkRulesOf(List.of(candidateLink(".claude/rules", "../.agents/rules"))));
    }

    @Test
    void validate_symlinkToAnUndeliveredDeliveredPath_isDangling() {
        List<PathCandidateInternal> files = List.of(link(".claude/skills/kazan", "../../.agents/skills/kazan"));
        assertEquals(List.of(ViolationRule.SYMLINK_DANGLING), rulesOf(files));
    }

    @Test
    void validate_symlinkLoop_isDangling() {
        List<PathCandidateInternal> files = List.of(link(".agents/rules/a.md", "b.md"), link(".agents/rules/b.md", "a.md"));
        assertEquals(List.of(ViolationRule.SYMLINK_DANGLING, ViolationRule.SYMLINK_DANGLING),
                rulesOf(files));
    }

    @Test
    void validate_alwaysOnFilesOverFortyThousandBytes_isFine() {
        List<PathCandidateInternal> files = List.of(file("AGENTS.md", 30000, true), file(".agents/rules/core.md", 20000, true));
        assertEquals(List.of(), rulesOf(files));
    }

    @Test
    void validate_agentsLinkToTheDeliveredAgentsFile_isFine() {
        PathCandidateInternal agentsLink = new PathCandidateInternal("AGENTS.md", true, ".agents/AGENTS.md", null, true, SET);
        List<PathCandidateInternal> files = List.of(agentsLink, file(".agents/AGENTS.md", 1856, true));
        assertEquals(List.of(), rulesOf(files));
    }

    @Test
    void validate_ruleLinkToAFileThatIsNotAlwaysOn_isFine() {
        PathCandidateInternal ruleLink = new PathCandidateInternal(".agents/rules/big.md", true, "../skills/big/notes.md", null, true, SET);
        List<PathCandidateInternal> files = List.of(ruleLink, file(".agents/skills/big/notes.md", 4000, false),
                file(".agents/skills/big/SKILL.md", 10, false));
        assertEquals(List.of(), rulesOf(files));
    }

    @Test
    void validate_alwaysOnLinkToADirectory_isSymlinkContentRequired() {
        PathCandidateInternal ruleLink = new PathCandidateInternal(".agents/rules/big", true, "../skills/big", null, true, SET);
        List<PathCandidateInternal> files = List.of(ruleLink, file(".agents/skills/big/SKILL.md", 10, false));
        assertEquals(List.of(ViolationRule.SYMLINK_CONTENT_REQUIRED), rulesOf(files));
    }

    @Test
    void validate_fileBelowALinkOutOfTheAllowList_isRefused() {
        List<PathCandidateInternal> hooks = List.of(link(".agents/skills/x", "../../.git/hooks"),
                file(".agents/skills/x/pre-commit", 10, false));
        assertEquals(List.of(ViolationRule.SYMLINK_TARGET_NOT_ALLOWED, ViolationRule.PATH_THROUGH_SYMLINK),
                rulesOf(hooks));
        List<PathCandidateInternal> workflows = List.of(link(".agents/skills/x", "../../.github/workflows"),
                file(".agents/skills/x/deploy.yml", 10, false));
        assertEquals(List.of(ViolationRule.SYMLINK_TARGET_NOT_ALLOWED, ViolationRule.PATH_THROUGH_SYMLINK),
                rulesOf(workflows));
    }

    @Test
    void validate_fileBelowALinkInsideTheAllowList_isStillRefused() {
        UUID otherSet = UUID.randomUUID();
        PathCandidateInternal fromOtherSet = new PathCandidateInternal(".claude/skills/kazan/run.js", false, null, 10, false, otherSet);
        List<PathCandidateInternal> files = List.of(file(".agents/skills/kazan/SKILL.md", 10, false),
                link(".claude/skills/kazan", "../../.agents/skills/kazan"), fromOtherSet);
        assertEquals(List.of(ViolationRule.PATH_THROUGH_SYMLINK), rulesOf(files));
    }

    @Test
    void validate_chainThatLeavesTheRepository_isRefused() {
        List<PathCandidateInternal> files = List.of(file(".agents/skills/s/SKILL.md", 10, false),
                link(".agents/skills/s/d/a", "../../.."), link(".agents/skills/s/d/b", "a/../../../.."));
        assertEquals(List.of(ViolationRule.SYMLINK_TARGET_NOT_ALLOWED, ViolationRule.SYMLINK_OUTSIDE_REPOSITORY),
                rulesOf(files));
    }

    @Test
    void validate_linkToALinkToADeliveredDirectory_isFine() {
        List<PathCandidateInternal> files = List.of(file(".agents/skills/kazan/SKILL.md", 10, false),
                link(".agents/skills/alias", "kazan"), link(".claude/skills/kazan", "../../.agents/skills/alias"));
        assertEquals(List.of(), rulesOf(files));
    }

    private static FileCandidateInternal candidate(String path) {
        return FileCandidates.of(path, FileMode.FILE, null, "x".getBytes(StandardCharsets.UTF_8));
    }

    private static FileCandidateInternal candidateLink(String path, String target) {
        return FileCandidates.of(path, FileMode.SYMLINK, target, null);
    }

    private List<ViolationRule> linkRulesOf(List<FileCandidateInternal> files) {
        return rules.validateLinks(files).stream().map(Violation::rule).toList();
    }

    @Test
    void validateLinks_fileBelowALinkOfTheVersion_isRefused() {
        List<Violation> violations = rules.validateLinks(List.of(candidateLink(".agents/skills/x", "../../.git/hooks"),
                candidate(".agents/skills/x/pre-commit")));
        assertEquals(List.of(ViolationRule.SYMLINK_TARGET_NOT_ALLOWED, ViolationRule.PATH_THROUGH_SYMLINK),
                violations.stream().map(Violation::rule).toList());
        assertEquals(List.of(".agents/skills/x", ".agents/skills/x/pre-commit"),
                violations.stream().map(Violation::path).toList());
        assertEquals(null, violations.getFirst().repositoryId());
    }

    @Test
    void validateLinks_chainThatLeavesTheRepository_isRefused() {
        List<FileCandidateInternal> files = List.of(candidateLink(".agents/skills/s/d/a", "../../.."),
                candidateLink(".agents/skills/s/d/b", "a/../../../.."));
        assertEquals(List.of(ViolationRule.SYMLINK_TARGET_NOT_ALLOWED, ViolationRule.SYMLINK_OUTSIDE_REPOSITORY),
                linkRulesOf(files));
    }

    @Test
    void validateLinks_loop_isDangling() {
        List<FileCandidateInternal> files = List.of(candidateLink(".agents/skills/x/a", "b"), candidateLink(".agents/skills/x/b", "a"));
        assertEquals(List.of(ViolationRule.SYMLINK_DANGLING, ViolationRule.SYMLINK_DANGLING), linkRulesOf(files));
    }

    @Test
    void validateLinks_targetFromAnotherSet_isLeftToTheComposition() {
        assertEquals(List.of(), linkRulesOf(List.of(candidateLink(".claude/skills/kazan", "../../.agents/skills/kazan"))));
        assertEquals(List.of(), linkRulesOf(List.of(candidate(".agents/skills/kazan/SKILL.md"),
                candidateLink(".agents/skills/alias", "kazan"), candidateLink(".claude/skills/kazan", "../../.agents/skills/alias"))));
    }

    @Test
    void validateLinks_linkTheFileRulesRefuse_isNotReportedTwice() {
        assertEquals(List.of(), linkRulesOf(List.of(candidateLink(".agents/skills/x/up", "../../../../.."),
                candidateLink(".agents/skills/x/abs", "/etc"), candidateLink(".agents/skills/x/blank", " "))));
    }

    @Test
    void validate_pathsFromTwoSetsThatDifferOnlyInCase_isPathCaseConflict() {
        PathCandidateInternal fromOtherSet = new PathCandidateInternal(".agents/skills/x/pre-commit", false, null, 10, false, UUID.randomUUID());
        List<PathCandidateInternal> files = List.of(file(".agents/skills/s/SKILL.md", 10, false),
                link(".agents/skills/X", "s"), fromOtherSet);
        CompositionCandidateInternal composition = composition(files, List.of());
        List<Violation> violations = rules.validate(composition);
        assertEquals(List.of(ViolationRule.PATH_CASE_CONFLICT, ViolationRule.PATH_THROUGH_SYMLINK),
                violations.stream().map(Violation::rule).toList());
        assertEquals(".agents/skills/x/pre-commit", violations.getFirst().path());
        assertEquals(REPOSITORY, violations.getFirst().repositoryId());
    }

    @Test
    void validateLinks_pathsThatDifferOnlyInCase_isPathCaseConflict() {
        List<Violation> violations = rules.validateLinks(List.of(candidate(".agents/rules/java.md"),
                candidate(".agents/rules/Java.md")));
        assertEquals(List.of(ViolationRule.PATH_CASE_CONFLICT), violations.stream().map(Violation::rule).toList());
        assertEquals(".agents/rules/Java.md", violations.getFirst().path());
    }

    @Test
    void validate_projectFiles_mustKeepTheNamespaceOfTheirMount() {
        UUID projectSet = UUID.randomUUID();
        List<PathCandidateInternal> files = List.of(file("AGENTS.md", 600, true),
                new PathCandidateInternal("projects/kagi/AGENTS.md", false, null, 500, false, projectSet),
                new PathCandidateInternal(".agents/rules/core-kagi.md", false, null, 10, false, projectSet));
        CompositionCandidateInternal composition = new CompositionCandidateInternal(REPOSITORY, files, List.of(), List.of(),
                List.of(new MountCandidateInternal(projectSet, "kagi", "projects/kagi")), List.of());

        List<Violation> violations = rules.validate(composition);

        assertEquals(List.of(ViolationRule.MOUNT_PATH_OUTSIDE_NAMESPACE), violations.stream().map(Violation::rule).toList());
        assertEquals(".agents/rules/core-kagi.md", violations.getFirst().path());
        assertEquals(REPOSITORY, violations.getFirst().repositoryId());
    }

    @Test
    void validate_guardrailOfAFolderProject_isGuardrailScopeAndOfThePackIsFine() {
        UUID kagiSet = UUID.randomUUID();
        UUID guardrailsSet = UUID.randomUUID();
        List<PathCandidateInternal> files = List.of(
                file(".agents/rules/guardrails/protect-secrets.md", 100, true),
                new PathCandidateInternal(".agents/rules/guardrails/kagi-only.md", false, null, 100, true, kagiSet),
                new PathCandidateInternal(".agents/rules/guardrails/english.md", false, null, 100, true, guardrailsSet));
        CompositionCandidateInternal composition = new CompositionCandidateInternal(REPOSITORY, files, List.of(), List.of(),
                List.of(new MountCandidateInternal(kagiSet, "kagi", "projects/kagi"),
                        new MountCandidateInternal(guardrailsSet, "guardrails", "projects/guardrails")),
                List.of());

        List<Violation> violations = rules.validate(composition);

        assertEquals(List.of(ViolationRule.GUARDRAIL_SCOPE, ViolationRule.GUARDRAIL_SCOPE),
                violations.stream().map(Violation::rule).toList());
        assertEquals(List.of(".agents/rules/guardrails/kagi-only.md", ".agents/rules/guardrails/english.md"),
                violations.stream().map(Violation::path).toList());
    }
}
