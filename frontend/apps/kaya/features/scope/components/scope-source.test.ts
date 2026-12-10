import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import { newerRelease, scopeSourceLabel, scopeSourceText, type SourceScope } from "./scope-source";

// The real English messages, typed as the app's provider types them, so each
// source line is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "scope" });
const tTime = createTranslator({ locale: "en", messages, namespace: "time" });

const PACK: SourceScope = {
  scope: { kind: "PACK", packId: "k-1" },
  release: null,
  newestReleaseNumber: null,
  version: { number: 1, status: "APPROVED", files: [] },
};

const REPOSITORY: SourceScope = {
  scope: { kind: "REPOSITORY", repositoryId: "r-1" },
  release: { number: 3, createdAt: "2026-10-23T09:00:00Z", fileCount: 12 },
  newestReleaseNumber: 4,
  version: null,
};

describe("scopeSourceText", () => {
  /** A pack's source line names its version, the version's status and its file count. */
  test("names a pack's version, its status and its file count", () => {
    expect(scopeSourceText(t, tTime, PACK, "village")).toBe(
      "Pack village: version 1 (approved), 0 files."
    );
  });

  /** A pack with no approved version says its first change starts from an empty draft. */
  test("a pack without a version starts its first draft empty", () => {
    expect(scopeSourceText(t, tTime, { ...PACK, version: null }, "village")).toBe(
      "Pack village: no approved version yet. Its first change starts empty."
    );
  });

  /** A repository's source line names its release and says its files are edited in their packs. */
  test("a repository shows its release, read only", () => {
    const text = scopeSourceText(t, tTime, REPOSITORY, "kagi");
    expect(text).toStartWith("kagi: config release 3 of ");
    expect(text).toEndWith("12 delivered paths. Read only: each file is edited in its pack.");
  });
});

describe("scopeSourceLabel", () => {
  /** Only a pack's name gets the word Pack in front of it. */
  test("puts the word Pack before a pack's name and none before a repository's", () => {
    expect(scopeSourceLabel(t, PACK, "village")).toBe("Pack village");
    expect(scopeSourceLabel(t, REPOSITORY, "kagi")).toBe("kagi");
  });
});

describe("newerRelease", () => {
  test("names the newest release only while an older one is shown", () => {
    expect(newerRelease(REPOSITORY)).toBe(4);
    expect(newerRelease({ ...REPOSITORY, newestReleaseNumber: 3 })).toBeNull();
    expect(newerRelease(PACK)).toBeNull();
  });
});
