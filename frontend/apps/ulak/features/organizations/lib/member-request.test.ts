import { describe, expect, test } from "bun:test";
import { toMemberGithubLoginRequest, toOrganizationMemberUpdateRequest } from "./member-request";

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

describe("toOrganizationMemberUpdateRequest", () => {
  test("sends each picked position once, in enum order", () => {
    expect(
      toOrganizationMemberUpdateRequest({ positions: ["SECURITY_ENGINEER", "CISO", "CTO", "CISO"] })
    ).toEqual({ positions: ["CTO", "CISO", "SECURITY_ENGINEER"] });
  });

  test("sends an empty list when none is picked, which removes them all", () => {
    expect(toOrganizationMemberUpdateRequest({ positions: [] })).toEqual({ positions: [] });
  });
});
