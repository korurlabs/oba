/*
 * Reading and showing where an evidence item's proof comes from. Kept free
 * of the schemas, which use these helpers, so the two never import each
 * other.
 */

/** A UUID anywhere in a pasted value, such as a Kazan pull request link. */
const UUID_PATTERN = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i;

/** A scheme at the start of a value, such as `https:` or `javascript:`. */
const SCHEME_PATTERN = /^([a-z][a-z0-9+.-]*):/i;

/** True for an absolute `http:` or `https:` URL, the only links the app opens. */
export function isSafeHttpUrl(value: string | null | undefined): value is string {
  if (!value) return false;
  try {
    const url = new URL(value);
    return url.protocol === "http:" || url.protocol === "https:";
  } catch {
    return false;
  }
}

/**
 * The Kazan pull request id in a pasted link or id, or null when there is
 * none. A pasted link must be an http(s) link; any other scheme is refused,
 * so a `javascript:` value never counts as a source.
 */
export function pullRequestIdFromInput(input: string): string | null {
  const value = input.trim();
  const scheme = SCHEME_PATTERN.exec(value)?.[1]?.toLowerCase();
  if (scheme !== undefined && scheme !== "http" && scheme !== "https") return null;
  const match = UUID_PATTERN.exec(value);
  return match ? match[0].toLowerCase() : null;
}
