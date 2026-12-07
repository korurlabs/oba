/**
 * The addresses of the Permissions and Hooks lists and of one guardrail's
 * detail page below its type, and each type's list as a section of the Rules
 * tab. A guardrail is addressed by its repository path, one URL segment, like
 * a Rules file. The type in the address picks the back link, the arrows and
 * the menu item only, so a guardrail whose type changed still opens.
 */

import { ruleDetailHref, withKept, type RuleSection } from "@/features/rules/components/rule-links";
import type { MountRef } from "@/features/scope/components/mount-paths";
import { ruleTabOf } from "@/features/scope/components/scope-files";

import type { GuardrailType } from "../schemas";
import { guardrailFiles, isGuardrailPath, newGuardrailStart } from "./guardrail-files";

/** The URL segment of each guardrail type, below `/guardrails/`. */
export const GUARDRAIL_TYPE_SEGMENTS: Readonly<Record<GuardrailType, string>> = {
  PERMISSION: "permissions",
  HOOK: "hooks",
};

/** The guardrail type a route segment names, or null for any other segment. */
export function guardrailTypeOfSegment(segment: string): GuardrailType | null {
  if (segment === GUARDRAIL_TYPE_SEGMENTS.PERMISSION) return "PERMISSION";
  if (segment === GUARDRAIL_TYPE_SEGMENTS.HOOK) return "HOOK";
  return null;
}

function listPage(type: GuardrailType): string {
  return `/guardrails/${GUARDRAIL_TYPE_SEGMENTS[type]}`;
}

export function guardrailsListHref(type: GuardrailType, current: URLSearchParams): string {
  return withKept(listPage(type), current);
}

export function guardrailDetailHref(
  type: GuardrailType,
  path: string,
  current: URLSearchParams
): string {
  return withKept(`${listPage(type)}/${encodeURIComponent(path)}`, current);
}

export function guardrailNewHref(type: GuardrailType, current: URLSearchParams): string {
  return withKept(`${listPage(type)}/new`, current);
}

/**
 * Where a file shows after a save: its guardrail page below the same type, or
 * its Rules page when the save moved it out of the guardrails folder.
 */
export function guardrailSavedHref(
  type: GuardrailType,
  path: string,
  current: URLSearchParams
): string {
  return isGuardrailPath(path)
    ? guardrailDetailHref(type, path, current)
    : ruleDetailHref(ruleTabOf(path) ?? "rules", path, current);
}

const SECTION_TEXT: Readonly<Record<GuardrailType, { title: string; description: string }>> = {
  PERMISSION: {
    title: "Permissions",
    description:
      "The commands, files and web domains an agent may use, must ask about or may not touch.",
  },
  HOOK: {
    title: "Hooks",
    description: "The scripts Kaya runs when something happens in an agent's session.",
  },
};

/** The guardrails of one type: the rules under the guardrails folder, described by the rule list. */
export function guardrailsSection(type: GuardrailType): RuleSection {
  const { title, description } = SECTION_TEXT[type];
  return {
    tab: "rules",
    title,
    description,
    back: `Back to ${title}`,
    newTitle: "New guardrail",
    files: guardrailFiles,
    listHref: (current: URLSearchParams) => guardrailsListHref(type, current),
    detailHref: (path: string, current: URLSearchParams) =>
      guardrailDetailHref(type, path, current),
    savedHref: (path: string, current: URLSearchParams) => guardrailSavedHref(type, path, current),
    newStart: (mount: MountRef | null) => {
      const path = newGuardrailStart(mount);
      return path === null ? null : { path, executable: false };
    },
    mountedRefusal:
      "A pack mounted in a folder cannot add guardrails: they steer the whole repository, so they stay with the packs at the repository root.",
  };
}
