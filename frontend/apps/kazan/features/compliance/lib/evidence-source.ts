/*
 * Reading and naming the source an evidence item points at. Kept free of the
 * schemas, which use these helpers, so the two never import each other.
 */

/** A UUID anywhere in a pasted value, such as a Kazan pull request link. */
const UUID_PATTERN = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i;

/** A scheme at the start of a value, such as `https:` or `javascript:`. */
const SCHEME_PATTERN = /^([a-z][a-z0-9+.-]*):/i;

/**
 * The Kazan pull request share id in a pasted link or id, or null when there
 * is none. A pasted link must be an http(s) link; any other scheme is
 * refused, so a `javascript:` value never counts as a source.
 */
export function pullRequestIdFromInput(input: string): string | null {
  const value = input.trim();
  const scheme = SCHEME_PATTERN.exec(value)?.[1]?.toLowerCase();
  if (scheme !== undefined && scheme !== "http" && scheme !== "https") return null;
  const match = UUID_PATTERN.exec(value);
  return match ? match[0].toLowerCase() : null;
}

/** A GitHub `owner/name`: letters, digits, dots, dashes and underscores only. */
const GITHUB_REPOSITORY_PATTERN = /^[A-Za-z0-9_.-]+\/[A-Za-z0-9_.-]+$/;

/**
 * The pull request on GitHub, or null when the repository or the number is
 * missing or not well formed. The repository is checked, so the link always
 * stays on github.com.
 */
export function githubPullRequestUrl(
  repository: string | null,
  number: number | null
): string | null {
  if (repository === null || number === null) return null;
  if (!GITHUB_REPOSITORY_PATTERN.test(repository)) return null;
  if (!Number.isInteger(number) || number < 1) return null;
  return `https://github.com/${repository}/pull/${number}`;
}

/** The parts that are set, joined by spaces; empty when none is set. */
export function joinSourceParts(parts: readonly (string | null)[]): string {
  const present: string[] = [];
  for (const part of parts) {
    if (part) present.push(part);
  }
  return present.join(" ");
}

/** "owner/name #123 Title", from the parts of a pull request that are set. */
export function pullRequestLabel(
  repository: string | null,
  number: number | null,
  title: string | null
): string {
  const numberPart = number === null ? null : `#${number}`;
  return joinSourceParts([repository, numberPart, title]);
}
