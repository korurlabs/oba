import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import {
  commitUrlOf,
  failureReasonText,
  pullRequestConflict,
  pullRequestLabel,
  repositoryUrlOf,
  runStateLabel,
} from "./agent-run-data";

const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "agentRuns" });

describe("runStateLabel", () => {
  test("a succeeded plan or build run says what it produced", () => {
    expect(runStateLabel(t, { kind: "PLAN", state: "SUCCEEDED" })).toBe("Plan submitted");
    expect(runStateLabel(t, { kind: "BUILD", state: "SUCCEEDED" })).toBe("Pull request opened");
  });

  test("every other run reads as its state", () => {
    expect(runStateLabel(t, { kind: "FIX", state: "SUCCEEDED" })).toBe("Succeeded");
    expect(runStateLabel(t, { kind: "PLAN", state: "TIMED_OUT" })).toBe("Timed out");
  });
});

describe("failureReasonText", () => {
  test("a server code reads as its sentence", () => {
    expect(failureReasonText(t, "CANCELLED_BY_USER")).toBe(
      "A person cancelled the run in the Agents app."
    );
    expect(failureReasonText(t, "FIRE_LOST")).toBe(
      "The Agents app started the agent's routine twice, but no session picked up the run."
    );
  });

  test("an agent's own code reads as words, and other text as written", () => {
    expect(failureReasonText(t, "VERIFICATION_FAILED")).toBe("Verification failed.");
    expect(failureReasonText(t, "Tests failed on main")).toBe("Tests failed on main");
  });
});

describe("pull request links", () => {
  test("pullRequestLabel names the repository and the number", () => {
    expect(pullRequestLabel("https://github.com/acme/api/pull/7")).toBe("api #7");
    expect(pullRequestLabel("https://example.test/7")).toBe("#7");
    expect(pullRequestLabel("https://example.test/none")).toBeNull();
  });

  test("repositoryUrlOf keeps the repository part of a pull request URL", () => {
    expect(repositoryUrlOf("https://github.com/acme/api/pull/7")).toBe(
      "https://github.com/acme/api"
    );
    expect(repositoryUrlOf("https://github.com/acme/api")).toBeNull();
    expect(repositoryUrlOf(null)).toBeNull();
  });
});

describe("merge conflicts", () => {
  const HEAD = "89abcdef0123456789abcdef0123456789abcdef";

  test("commitUrlOf links a hexadecimal SHA in the pull request's repository", () => {
    expect(commitUrlOf("https://github.com/acme/api/pull/7", HEAD)).toBe(
      `https://github.com/acme/api/commit/${HEAD}`
    );
    expect(commitUrlOf(null, HEAD)).toBeNull();
    expect(commitUrlOf("https://github.com/acme/api/pull/7", "../../evil")).toBeNull();
  });

  test("pullRequestConflict tells a conflict on the head from one on an earlier head", () => {
    expect(pullRequestConflict({ headSha: HEAD, conflictHeadSha: HEAD.toUpperCase() })).toBe(
      "head"
    );
    expect(pullRequestConflict({ headSha: "0".repeat(40), conflictHeadSha: HEAD })).toBe("earlier");
    expect(pullRequestConflict({ headSha: null, conflictHeadSha: HEAD })).toBe("earlier");
    expect(pullRequestConflict({ headSha: HEAD, conflictHeadSha: null })).toBeNull();
    expect(pullRequestConflict({ headSha: HEAD })).toBeNull();
  });
});
