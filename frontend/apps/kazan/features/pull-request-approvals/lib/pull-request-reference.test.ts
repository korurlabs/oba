import { describe, expect, test } from "bun:test";
import {
  githubPullRequestUrl,
  parsePullRequestReference,
  pullRequestApprovalPath,
  pullRequestReferenceFromSearchParams,
} from "./pull-request-reference";

describe("parsePullRequestReference", () => {
  test.each([
    ["https://github.com/acme/api/pull/42", "acme/api", 42],
    ["  https://github.com/acme/api/pull/42  ", "acme/api", 42],
    ["https://github.com/acme/api/pull/42/files", "acme/api", 42],
    ["https://github.com/acme/api/pull/42#discussion_r1", "acme/api", 42],
    ["https://github.com/acme/api/pull/42?w=1", "acme/api", 42],
    ["http://www.GitHub.com/acme/api.web_v2/pull/7", "acme/api.web_v2", 7],
    ["acme/api#42", "acme/api", 42],
    ["acme/..hidden#3", "acme/..hidden", 3],
  ])("reads %s", (text, repository, number) => {
    expect(parsePullRequestReference(text)).toEqual({ repository, number });
  });

  test.each([
    "",
    "acme/api",
    "42",
    "https://gitlab.com/acme/api/pull/42",
    "https://github.com/acme/api/issues/42",
    "https://github.com/acme/api/pull/0",
    "https://github.com/acme/api/pull/1234567890",
    "https://github.com.evil.example/acme/api/pull/42",
    "https://github.com/acme/../pull/42",
    "acme/.#42",
    "-acme/api#42",
    "acme/api#42 and more",
  ])("refuses %p", (text) => {
    expect(parsePullRequestReference(text)).toBeNull();
  });
});

describe("pullRequestReferenceFromSearchParams", () => {
  test("reads the repository and the number", () => {
    expect(pullRequestReferenceFromSearchParams({ repository: "acme/api", number: "42" })).toEqual({
      repository: "acme/api",
      number: 42,
    });
  });

  test.each<Record<string, string | string[] | undefined>>([
    {},
    { repository: "acme/api" },
    { number: "42" },
    { repository: ["acme/api", "acme/web"], number: "42" },
    { repository: "acme/api", number: "4x" },
    { repository: "acme/api", number: "0" },
    { repository: "acme", number: "42" },
    { repository: "acme/..", number: "42" },
  ])("is null for %p", (query) => {
    expect(pullRequestReferenceFromSearchParams(query)).toBeNull();
  });
});

describe("links", () => {
  const reference = { repository: "acme/api", number: 42 };

  test("the approval path names the pull request in its query, and reads back to it", () => {
    const path = pullRequestApprovalPath(reference);
    expect(path).toBe("/pull-requests/approval?repository=acme%2Fapi&number=42");
    const query = Object.fromEntries(new URLSearchParams(path.split("?")[1]));
    expect(pullRequestReferenceFromSearchParams(query)).toEqual(reference);
  });

  test("the GitHub link is the pull request's page on github.com", () => {
    expect(githubPullRequestUrl(reference)).toBe("https://github.com/acme/api/pull/42");
    expect(parsePullRequestReference(githubPullRequestUrl(reference))).toEqual(reference);
  });
});
