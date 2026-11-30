import { describe, expect, test } from "bun:test";
import { toMemberGithubLoginRequest } from "./member-request";

describe("toMemberGithubLoginRequest", () => {
  test("sends the login trimmed", () => {
    expect(toMemberGithubLoginRequest({ githubLogin: "  octocat " })).toEqual({
      githubLogin: "octocat",
    });
  });

  test("sends null for an empty login, which removes it", () => {
    expect(toMemberGithubLoginRequest({ githubLogin: "" })).toEqual({ githubLogin: null });
    expect(toMemberGithubLoginRequest({ githubLogin: "   " })).toEqual({ githubLogin: null });
  });
});
