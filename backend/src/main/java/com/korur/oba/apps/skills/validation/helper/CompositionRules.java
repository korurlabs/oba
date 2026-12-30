package com.korur.oba.apps.skills.validation.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.skills.render.helper.DeliveryPaths;
import com.korur.oba.apps.skills.validation.constant.ValidationConstant;
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.validation.dto.internal.CompositionCandidateInternal;
import com.korur.oba.apps.skills.validation.dto.internal.FileCandidateInternal;
import com.korur.oba.apps.skills.validation.dto.internal.HookRegistrationInternal;
import com.korur.oba.apps.skills.validation.dto.internal.MountCandidateInternal;
import com.korur.oba.apps.skills.validation.dto.internal.PathCandidateInternal;
import com.korur.oba.apps.skills.validation.dto.internal.SymlinkResolutionInternal;
import com.korur.oba.apps.skills.validation.enums.ViolationRule;

/**
 * The rules a repository's whole composition must keep, which no single file can be checked for:
 * each path from one pack, no two paths that differ only in letter case, the symlink
 * rule (no path below a link, every link ending at a delivered path inside the repository and the
 * allow-list, an always-on link ending at a delivered regular file), the script of every HOOK guardrail
 * delivered as an executable file, the namespaces of the mounted packs,
 * no guardrail in a mounted pack, and the mount, override and mount rule violations the composer found. The part of the symlink rule a version can keep with its own links is also
 * checked on the version alone, so a pack that no repository uses yet is refused when it is
 * submitted.
 *
 * Used by {@link com.korur.oba.apps.skills.validation.service.ValidationQueryService}.
 */
@Component
public class CompositionRules {

    /**
     * Checks a composition.
     *
     * @param composition the composition
     * @return its violations, each naming the repository; empty when it keeps every rule
     */
    public List<Violation> validate(CompositionCandidateInternal composition) {
        List<Violation> violations = new ArrayList<>(composition.conflicts());
        violations.addAll(composition.mountViolations());
        violations.addAll(namespaceViolations(composition));
        for (Violation violation : caseViolations(composition.files().stream().map(PathCandidateInternal::path).toList())) {
            violations.add(Violation.ofRepository(composition.repositoryId(), violation.path(), violation.rule(),
                    violation.message()));
        }
        Map<String, PathCandidateInternal> byPath = composition.byPath();
        Map<String, String> links = composition.files().stream()
                .filter(file -> file.symlink() && file.symlinkTarget() != null)
                .collect(Collectors.toMap(PathCandidateInternal::path, PathCandidateInternal::symlinkTarget));
        for (PathCandidateInternal file : composition.files()) {
            for (Violation violation : symlinkViolations(file.path(), file.symlink(), file.symlinkTarget(), links,
                    resolved -> isDelivered(resolved, byPath), resolved -> isDeliveredFile(resolved, byPath))) {
                violations.add(Violation.ofRepository(composition.repositoryId(), violation.path(), violation.rule(),
                        violation.message()));
            }
        }

        // Both providers run a HOOK guardrail's script directly, so a script the release does not deliver, or
        // delivers without the executable bit, fails on every matching call.
        for (HookRegistrationInternal hook : composition.hookGuardrails()) {
            // A script delivered as an executable file runs; only a missing or plain one is reported.
            if (!hook.scriptExecutable()) {
                violations.add(Violation.ofRepository(composition.repositoryId(), hook.guardrailPath(),
                        ViolationRule.HOOK_SCRIPT_MISSING,
                        String.format(ValidationConstant.HOOK_SCRIPT_MISSING_MESSAGE, hook.scriptPath())));
            }
        }
        return violations;
    }

    /**
     * The symlink rules a version must keep with its own links alone, before any repository composes
     * it: no two paths that differ only in letter case, no path below one of its links, and each of its links, followed through its other links,
     * ends inside the repository and on the allow-list. Whether a target is delivered depends on
     * the other packs, so a dangling link is left to the composition. A link whose target is
     * invalid or leaves the repository on its own is already refused by the file rules and is not
     * reported twice.
     *
     * @param files the version's files
     * @return their violations, by path; empty when its links keep the rules
     */
    public List<Violation> validateLinks(List<FileCandidateInternal> files) {
        Map<String, String> links = files.stream()
                .filter(file -> file.symlink() && file.symlinkTarget() != null)
                .collect(Collectors.toMap(FileCandidateInternal::path, FileCandidateInternal::symlinkTarget, (first, second) -> first));
        List<Violation> violations = new ArrayList<>(caseViolations(files.stream().map(FileCandidateInternal::path).toList()));
        for (FileCandidateInternal file : files) {
            boolean refusedAlone = file.symlink()
                    && (!FileRules.isValidTarget(file.symlinkTarget())
                    || PathRules.resolveSymlink(file.path(), file.symlinkTarget()).isEmpty());
            if (refusedAlone) {
                PathRules.linkAbove(file.path(), links).ifPresent(link -> violations.add(throughLink(file.path(), link)));
                continue;
            }
            violations.addAll(symlinkViolations(file.path(), file.symlink(), file.symlinkTarget(), links, resolved -> true,
                    resolved -> true));
        }
        return violations;
    }

    /**
     * The symlink rule for one path, checked over the whole composition because the link and the
     * path it affects may come from different packs: no delivered path lies below a delivered link,
     * and every link, followed through the other delivered links as the file system follows them,
     * ends inside the repository, at a path on the allow-list or a directory a delivered path can lie
     * below (the provider shortcut .claude/rules to .agents/rules), at a path the composition delivers as a file
     * or as a directory with files below it. The first part keeps the CLI from writing a file
     * through a link (.agents/skills/x -> ../../.git/hooks with .agents/skills/x/pre-commit); the
     * second keeps a link from leaving the repository through a chain or pointing anywhere Skills
     * does not own. A chain longer than SYMLINK_MAX_HOPS is a loop and dangles. An always-on link
     * must end at a delivered regular file, never a directory, because Claude Code must load that
     * file at every start; the CLI refuses the same link when it delivers.
     */
    private static List<Violation> symlinkViolations(String path, boolean symlink, String target,
                                                           Map<String, String> links, Predicate<String> delivered,
                                                           Predicate<String> deliveredFile) {
        List<Violation> violations = new ArrayList<>();
        PathRules.linkAbove(path, links).ifPresent(link -> violations.add(throughLink(path, link)));
        if (!symlink || target == null) {
            return violations;
        }
        SymlinkResolutionInternal resolution = PathRules.resolveSymlink(path, target, links);
        if (resolution.outside()) {
            violations.add(Violation.ofPath(path, ViolationRule.SYMLINK_OUTSIDE_REPOSITORY,
                    ValidationConstant.SYMLINK_OUTSIDE_REPOSITORY_MESSAGE));
        } else if (resolution.loop()) {
            violations.add(danglingViolation(path, target));
        } else if (!PathRules.isAllowedPath(resolution.path()) && !PathRules.isAllowedDirectory(resolution.path())) {
            violations.add(Violation.ofPath(path, ViolationRule.SYMLINK_TARGET_NOT_ALLOWED,
                    String.format(ValidationConstant.SYMLINK_TARGET_NOT_ALLOWED_MESSAGE, resolution.path())));
        } else if (!delivered.test(resolution.path())) {
            violations.add(danglingViolation(path, target));
        } else if (PathRules.isAlwaysOnPath(path) && !deliveredFile.test(resolution.path())) {
            violations.add(Violation.ofPath(path, ViolationRule.SYMLINK_CONTENT_REQUIRED,
                    String.format(ValidationConstant.ALWAYS_ON_LINK_TARGET_MESSAGE, resolution.path())));
        }
        return violations;
    }

    /**
     * Every file of a mounted pack lies in that pack's namespace, so a mounted pack can neither
     * replace a path of the packs at the root nor reach settings, hooks, the provider shortcuts or another
     * mounted pack's files. A file below .agents/rules/guardrails/ is a guardrail and reported as
     * GUARDRAIL_SCOPE instead, even for a pack named guardrails, whose rule namespace is that folder:
     * a guardrail limits every session of the repository, which a pack mounted in one folder may not
     * decide. A provider shortcut of {@link DeliveryPaths#providerShortcutOf} is skipped: no pack stores it, the
     * release derives it and names the pack of its source as owner, which is a mounted pack when only
     * mounted packs deliver that source.
     */
    private static List<Violation> namespaceViolations(CompositionCandidateInternal composition) {
        Map<UUID, MountCandidateInternal> mounts = composition.mounts().stream()
                .collect(Collectors.toMap(MountCandidateInternal::packId, Function.identity()));
        List<Violation> violations = new ArrayList<>();
        for (PathCandidateInternal file : composition.files()) {
            MountCandidateInternal mount = mounts.get(file.ownerId());
            if (mount == null) {
                continue;
            }
            // A derived provider shortcut lies outside every namespace by design and no pack stored it, so the
            // mounted pack that owns its source is not reaching outside its own files.
            if (file.symlink() && DeliveryPaths.providerShortcutOf(file.path()).isPresent()) {
                continue;
            }
            String name = mount.name();
            if (file.path().startsWith(ValidationConstant.GUARDRAILS_PREFIX)) {
                violations.add(Violation.ofRepository(composition.repositoryId(), file.path(), ViolationRule.GUARDRAIL_SCOPE,
                        String.format(ValidationConstant.GUARDRAIL_SCOPE_MESSAGE, name)));
                continue;
            }
            if (MountPaths.isInNamespace(file.path(), name, mount.rootPath())) {
                continue;
            }
            violations.add(Violation.ofRepository(composition.repositoryId(), file.path(),
                    ViolationRule.MOUNT_PATH_OUTSIDE_NAMESPACE,
                    String.format(ValidationConstant.MOUNT_PATH_OUTSIDE_NAMESPACE_MESSAGE, name, name, name, name,
                            MountPaths.agentsFile(mount.rootPath()))));
        }
        return violations;
    }

    private static List<Violation> caseViolations(List<String> paths) {
        return PathRules.caseConflicts(paths).entrySet().stream()
                .map(conflict -> Violation.ofPath(conflict.getKey(), ViolationRule.PATH_CASE_CONFLICT,
                        String.format(ValidationConstant.PATH_CASE_CONFLICT_MESSAGE, conflict.getValue())))
                .toList();
    }

    private static Violation throughLink(String path, String link) {
        return Violation.ofPath(path, ViolationRule.PATH_THROUGH_SYMLINK,
                String.format(ValidationConstant.PATH_THROUGH_SYMLINK_MESSAGE, link));
    }

    /** A resolved path is never a link itself, so a delivered file or a file below it is enough. */
    private static boolean isDelivered(String path, Map<String, PathCandidateInternal> byPath) {
        if (byPath.containsKey(path)) {
            return true;
        }
        String directory = path + ValidationConstant.PATH_SEPARATOR;
        return byPath.keySet().stream().anyMatch(delivered -> delivered.startsWith(directory));
    }

    private static boolean isDeliveredFile(String path, Map<String, PathCandidateInternal> byPath) {
        PathCandidateInternal file = byPath.get(path);
        return file != null && !file.symlink();
    }

    private static Violation danglingViolation(String path, String target) {
        return Violation.ofPath(path, ViolationRule.SYMLINK_DANGLING,
                String.format(ValidationConstant.SYMLINK_DANGLING_MESSAGE, target));
    }
}
