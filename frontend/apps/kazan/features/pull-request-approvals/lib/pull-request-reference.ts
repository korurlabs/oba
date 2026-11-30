/**
 * Which pull request the approval screen shows, and the links to and from it.
 *
 * Not marked "use client": the approval page reads its search parameters on
 * the server with these, and the share card builds its link with them. Inside
 * a "use client" module the functions would become client-reference proxies
 * and could not be called on the server.
 */

import { PULL_REQUESTS_PATH } from "@/features/chat/lib/chat-route";

/** A pull request as the approval endpoints name it. */
export interface PullRequestReference {
  /** `owner/name`. */
  repository: string;
  number: number;
}

/** The approval screen, under the pull requests channel it is reached from. */
export const PULL_REQUEST_APPROVAL_PATH = `${PULL_REQUESTS_PATH}/approval` as const;

/** The search parameters of the approval screen, named as the API's query parameters. */
export const PULL_REQUEST_APPROVAL_PARAMS = {
  repository: "repository",
  number: "number",
} as const;

/** The web origin of the GitHub the server reads; it reads github.com only. */
const GITHUB_WEB_ORIGIN = "https://github.com";

// The parts are bounded so `owner/name` stays far below the server's limit of
// 200 characters, and the number has at most nine digits so it always fits
// the server's 32-bit integer. A name of only `.` or `..` is refused: GitHub
// allows neither, and in the GitHub link it would lead to another page.
const OWNER = "[A-Za-z0-9][A-Za-z0-9-]{0,38}";
const NAME = "(?!\\.{1,2}(?![A-Za-z0-9._-]))[A-Za-z0-9._-]{1,100}";
const NUMBER = "[1-9][0-9]{0,8}";

const REPOSITORY_PATTERN = new RegExp(`^${OWNER}/${NAME}$`);
const NUMBER_PATTERN = new RegExp(`^${NUMBER}$`);
/** `https://github.com/owner/name/pull/42`, with any tab of the pull request, query or fragment after it. */
const PULL_REQUEST_URL_PATTERN = new RegExp(
  `^https?://(?:www\\.)?github\\.com/(${OWNER})/(${NAME})/pull/(${NUMBER})(?:[/?#].*)?$`,
  "i",
);
/** `owner/name#42`, the short form GitHub writes in comments. */
const PULL_REQUEST_SHORT_PATTERN = new RegExp(`^(${OWNER})/(${NAME})#(${NUMBER})$`);

/**
 * The pull request a pasted GitHub URL or `owner/name#42` names; null for any
 * other text.
 */
export function parsePullRequestReference(text: string): PullRequestReference | null {
  const trimmed = text.trim();
  const match = PULL_REQUEST_URL_PATTERN.exec(trimmed) ?? PULL_REQUEST_SHORT_PATTERN.exec(trimmed);
  if (!match) return null;
  const [, owner, name, number] = match;
  return { repository: `${owner}/${name}`, number: Number(number) };
}

/**
 * The pull request the screen's search parameters name; null when one is
 * missing, repeated or malformed, so the screen asks for a URL instead of
 * sending a request the server would refuse.
 */
export function pullRequestReferenceFromSearchParams(
  query: Record<string, string | string[] | undefined>,
): PullRequestReference | null {
  const repository = query[PULL_REQUEST_APPROVAL_PARAMS.repository];
  const number = query[PULL_REQUEST_APPROVAL_PARAMS.number];
  if (typeof repository !== "string" || typeof number !== "string") return null;
  if (!REPOSITORY_PATTERN.test(repository) || !NUMBER_PATTERN.test(number)) return null;
  return { repository, number: Number(number) };
}

/** The approval screen of one pull request. */
export function pullRequestApprovalPath(reference: PullRequestReference): string {
  const query = new URLSearchParams({
    [PULL_REQUEST_APPROVAL_PARAMS.repository]: reference.repository,
    [PULL_REQUEST_APPROVAL_PARAMS.number]: String(reference.number),
  });
  return `${PULL_REQUEST_APPROVAL_PATH}?${query.toString()}`;
}

/** The pull request's page on GitHub, where its diff is read. */
export function githubPullRequestUrl(reference: PullRequestReference): string {
  const repository = reference.repository.split("/").map(encodeURIComponent).join("/");
  return `${GITHUB_WEB_ORIGIN}/${repository}/pull/${reference.number}`;
}
