/**
 * Query-key factory for the pull request approval view.
 *
 * Not marked "use client": the approval page imports these on the server to
 * prefetch under the exact key the client hook uses.
 *
 * Every key holds the organization ID right after the prefix, as the pull
 * request share keys do: the Axios client sends the session's default
 * organization as `X-Organization-ID`, and only the organization that owns
 * the GitHub integration gets an answer, so a switch of organization must
 * read other keys.
 */
export const PULL_REQUEST_APPROVAL_KEYS = {
  all: (orgId: string) => ["pull-request-approvals", orgId] as const,
  /** The approval view of one pull request at whatever its head is now. */
  view: (orgId: string, repository: string, number: number) =>
    [...PULL_REQUEST_APPROVAL_KEYS.all(orgId), "view", repository, number] as const,
};
